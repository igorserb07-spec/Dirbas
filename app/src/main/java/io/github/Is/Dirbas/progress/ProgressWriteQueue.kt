package io.github.Is.Dirbas.progress

import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteException
import android.util.Log
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** FIFO, single writer; a request is acknowledged only after its transaction commits. */
internal class ProgressWriteQueue(
    worker: CoroutineDispatcher,
    private val transaction: ((SQLiteDatabase) -> Unit) -> Unit
) {
    private class Request(val write: ((SQLiteDatabase) -> Unit)?, val result: CompletableDeferred<Boolean>)

    private val requests = Channel<Request>(64)
    private val changes = MutableStateFlow(0L)
    val version = changes.asStateFlow()
    private val error = MutableStateFlow(false)
    val hasWriteError = error.asStateFlow()
    private val lost = AtomicBoolean(false)

    init {
        CoroutineScope(SupervisorJob() + worker).launch {
            for (request in requests) {
                val write = request.write
                if (write == null) {
                    request.result.complete(!lost.get())
                    continue
                }
                var committed = false
                for (attempt in 0..4) {
                    try {
                        transaction(write)
                        committed = true
                        break
                    } catch (failure: SQLiteException) {
                        error.value = true
                        if (attempt == 4) Log.w("Dirbas", "Progress transaction failed", failure)
                        else delay(50L shl attempt)
                    } catch (failure: IllegalStateException) {
                        Log.w("Dirbas", "Progress database unavailable", failure)
                        break
                    }
                }
                if (committed) {
                    changes.value++
                    error.value = lost.get()
                    // Re-check in case a producer encountered a full queue concurrently.
                    if (lost.get()) error.value = true
                } else markLost()
                request.result.complete(committed)
            }
        }
    }

    fun enqueue(write: (SQLiteDatabase) -> Unit): Deferred<Boolean> {
        val request = Request(write, CompletableDeferred())
        if (requests.trySend(request).isFailure) {
            markLost()
            request.result.complete(false)
        }
        return request.result
    }

    suspend fun flush(): Boolean {
        val barrier = Request(null, CompletableDeferred())
        requests.send(barrier)
        return barrier.result.await()
    }

    private fun markLost() {
        lost.set(true)
        error.value = true
    }
}

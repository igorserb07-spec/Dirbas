package io.github.Is.Dirbas

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Called on a single UI dispatcher. Only the delay can be cancelled, never a write. */
internal class SnapshotWriter(
    private val scope: CoroutineScope,
    private val onFailure: (Exception) -> Unit,
    private val persist: suspend () -> Unit
) {
    private var debounce: Job? = null
    private var writer: Job? = null
    private var dirty = false
    private var failed = false

    fun changed(delayed: Boolean = false) {
        dirty = true
        debounce?.cancel()
        if (delayed) debounce = scope.launch { delay(350); flush() }
        else flush()
    }

    fun flush() {
        debounce?.cancel()
        debounce = null
        if (!dirty || failed || writer?.isActive == true) return
        writer = scope.launch {
            while (dirty && debounce == null) {
                dirty = false
                try {
                    persist()
                } catch (e: CancellationException) {
                    dirty = true
                    throw e
                } catch (e: Exception) {
                    debounce?.cancel()
                    debounce = null
                    dirty = true
                    failed = true
                    onFailure(e)
                    break
                }
            }
        }
    }

    suspend fun retry(): Boolean {
        failed = false
        drain()
        return !dirty && !failed
    }

    /** Called only after an explicit recovery has committed the in-memory edits. */
    fun markRecovered() {
        check(writer?.isActive != true)
        failed = false
        dirty = false
    }

    suspend fun drain() {
        flush()
        writer?.join()
    }
}

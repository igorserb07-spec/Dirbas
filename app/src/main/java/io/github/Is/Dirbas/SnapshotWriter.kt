package io.github.Is.Dirbas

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

    fun changed(delayed: Boolean = false) {
        dirty = true
        debounce?.cancel()
        if (delayed) debounce = scope.launch { delay(350); flush() }
        else flush()
    }

    fun flush() {
        debounce?.cancel()
        debounce = null
        if (!dirty || writer?.isActive == true) return
        writer = scope.launch {
            while (dirty && debounce == null) {
                dirty = false
                try {
                    persist()
                } catch (e: Exception) {
                    debounce?.cancel()
                    debounce = null
                    dirty = false
                    onFailure(e)
                    break
                }
            }
        }
    }

    suspend fun drain() {
        flush()
        writer?.join()
    }
}

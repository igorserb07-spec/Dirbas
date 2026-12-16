package io.github.Is.Dirbas

import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.io.IOException

class SnapshotWriterTest {
    @Test fun flushOnExitCoalescesTypingAndWritesLatestAfterSlowSave() = runBlocking {
        val file = File.createTempFile("dirbas", ".json").also { it.delete() }
        try {
            val storage = WordListStorage(file)
            assertNull(storage.load())
            val started = CompletableDeferred<Unit>()
            val resume = CompletableDeferred<Unit>()
            val writes = mutableListOf<String>()
            var name = "first"
            val writer = SnapshotWriter(this, { throw it }) {
                val snapshot = StoredList(1, name, emptyList())
                started.complete(Unit)
                resume.await()
                storage.save(listOf(snapshot))
                writes.add(snapshot.name)
            }
            writer.changed()
            started.await()
            for (edit in listOf("a", "ab", "abc")) {
                name = edit
                writer.changed(delayed = true)
            }
            writer.flush()
            yield()
            assertTrue(writes.isEmpty())
            resume.complete(Unit)
            writer.drain()
            assertEquals(listOf("first", "abc"), writes)
            assertEquals("abc", WordListStorage(file).load()!!.single().name)
        } finally {
            file.delete()
            file.resolveSibling(file.name + ".previous.bak").delete()
        }
    }

    @Test fun failedSaveDoesNotLoop() = runBlocking {
        var errors = 0
        val writer = SnapshotWriter(this, { errors++ }) { throw IOException() }
        writer.changed(delayed = true)
        writer.drain()
        writer.drain()
        assertEquals(1, errors)
    }
}

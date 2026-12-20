package io.github.Is.Dirbas

import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteException
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.Is.Dirbas.progress.ProgressWriteQueue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ProgressWriteQueueTest {
    @Test fun transientFailureRetriesBeforeTheNextWriteAndClearsError() = runBlocking {
        val db = SQLiteDatabase.create(null)
        try {
            var failsOnce = true
            val order = mutableListOf<Int>()
            val queue = ProgressWriteQueue(Dispatchers.IO) { write ->
                if (failsOnce) {
                    failsOnce = false
                    throw SQLiteException("test temporary write failure")
                }
                write(db)
            }
            val first = queue.enqueue { order.add(1) }
            val second = queue.enqueue { order.add(2) }
            withTimeout(5_000) {
                assertTrue(first.await())
                assertTrue(second.await())
                assertTrue(queue.flush())
            }
            assertEquals(listOf(1, 2), order)
            assertEquals(2L, queue.version.value)
            assertFalse(queue.hasWriteError.value)
        } finally { db.close() }
    }

    @Test fun aFullQueueReportsRejectedWorkAndDrainsAcceptedWork() = runBlocking {
        val db = SQLiteDatabase.create(null)
        val release = CountDownLatch(1)
        try {
            val begin = CompletableDeferred<Unit>()
            val queue = ProgressWriteQueue(Dispatchers.IO) { write ->
                begin.complete(Unit)
                check(release.await(10, TimeUnit.SECONDS))
                write(db)
            }
            val first = queue.enqueue {}
            withTimeout(5_000) { begin.await() }
            val buffered = List(64) { queue.enqueue {} }
            assertFalse(queue.enqueue {}.await())
            assertTrue(queue.hasWriteError.value)
            release.countDown()
            withTimeout(5_000) {
                assertTrue(first.await())
                buffered.forEach { assertTrue(it.await()) }
                assertFalse(queue.flush())
            }
            assertEquals(65L, queue.version.value)
            assertTrue(queue.hasWriteError.value)
        } finally {
            release.countDown()
            db.close()
        }
    }
}

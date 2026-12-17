package io.github.Is.Dirbas

import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.IOException

class StabilizationRecoveryTest {
    @get:Rule val folder = TemporaryFolder()
    private val original = StoredList(1, "Список", listOf(StoredWord("Haus", "дом", "haʊs", 2.0)))

    @Test fun retryAfterDiskFullPersistsPendingEditsExactlyOnce() = runBlocking {
        val file = folder.root.resolve("lists.json")
        var diskFull = false
        val storage = WordListStorage(file) { tmp, dest ->
            if (diskFull && dest == file) throw IOException("disk full")
            tmp.renameTo(dest)
        }
        storage.load()
        storage.save(listOf(original))
        diskFull = true
        val changed = original.copy(name = "Несохранённые правки")
        var attempts = 0
        var errors = 0
        val queue = SnapshotWriter(this, { errors++ }) {
            attempts++
            storage.save(listOf(changed))
        }
        queue.changed()
        queue.drain()
        queue.flush() // onStop must not silently discard or repeatedly retry.
        queue.drain()
        assertEquals(1, errors)
        assertEquals(1, attempts)
        assertEquals(listOf(original), WordListStorage(file).load())
        diskFull = false
        assertTrue(queue.retry())
        assertEquals(listOf(changed), WordListStorage(file).load())
        assertTrue(queue.retry())
        assertEquals(2, attempts)
    }

    @Test fun failedThirdSaveKeepsTwoDistinctGoodVersionsEvenAfterAnotherFailure() {
        val file = folder.root.resolve("lists.json")
        var reject = false
        val storage = WordListStorage(file) { tmp, dest -> !(reject && dest == file) && tmp.renameTo(dest) }
        storage.load()
        storage.save(listOf(original))
        val newer = original.copy(name = "B")
        storage.save(listOf(newer))
        reject = true
        repeat(2) { assertThrows(IOException::class.java) { storage.save(listOf(original.copy(name = "C"))) } }
        assertEquals(listOf(newer), WordListStorage(file).load())
        assertEquals(listOf(newer), storage.latestBackup())
        val older = file.resolveSibling(file.name + ".older.bak")
        assertEquals(listOf(original), WordListCodec.decode(older.readText()).lists)
        file.resolveSibling(file.name + ".previous.bak").writeText("{broken")
        assertEquals(listOf(original), storage.latestBackup())
    }

    @Test fun recoveryMergesUsingLiveEditsWithoutResurrectingStalePrimary() {
        val file = folder.root.resolve("lists.json")
        val storage = WordListStorage(file)
        storage.load()
        storage.save(listOf(original))
        val unsaved = original.copy(words = listOf(StoredWord("Hund", "собака")))
        val incoming = original.copy(name = "Копия из файла")
        val merged = storage.restore(listOf(incoming), current = listOf(unsaved))
        assertEquals(unsaved, merged.first())
        assertEquals(2, merged.size)
        assertEquals(incoming.words, merged.last().words)
        assertNotEquals(merged.first().id, merged.last().id)
        assertEquals(merged, WordListStorage(file).load())
    }

    @Test fun backupWithOversizedListIsFlaggedWithoutDiscardingLegacyCards() {
        val big = original.copy(words = List(MAX_WORDS_PER_LIST + 1) { original.words.single() })
        val inspection = inspectBackup(listOf(big))
        assertTrue(inspection.needsCompatibilityConfirmation)
        assertEquals(1, inspection.oversizedLists)
        assertEquals(big, inspection.lists.single())
        assertFalse(inspectBackup(listOf(original)).needsCompatibilityConfirmation)
    }

    @Test fun backupWithBlankTranslationRequiresConfirmationAndKeepsText() {
        val legacy = original.copy(words = listOf(StoredWord("Haus", " ")))
        val result = readFullBackup(WordListCodec.encode(listOf(legacy)).byteInputStream())
        assertTrue(result.needsCompatibilityConfirmation)
        assertEquals(1, result.incompleteWords)
        assertEquals(legacy, result.lists.single())
    }

    @Test fun backupNormalizesOutOfRangeWeightsButDoesNotLoseCards() {
        val list = original.copy(words = listOf(StoredWord("Haus", "дом", weight = 1e200),
            StoredWord("Hund", "собака", weight = 1e-100)))
        val inspection = readFullBackup(WordListCodec.encode(listOf(list)).byteInputStream())
        assertEquals(2, inspection.adjustedWeights)
        assertEquals(list.words.map { it.english }, inspection.lists.single().words.map { it.english })
        assertEquals(listOf(WEIGHT_MAX, WEIGHT_MIN), inspection.lists.single().words.map { it.weight })
    }

    @Test fun emergencyFullBackupRoundTripsAtExactByteLimit() {
        val out = ByteArrayOutputStream()
        val data = listOf(original, StoredList(2, "Пустой", emptyList()))
        val length = WordListCodec.encode(data).toByteArray().size
        writeFullBackup(data, { out }, { out.toByteArray().inputStream() }, limit = length)
        assertEquals(data, readFullBackup(out.toByteArray().inputStream(), limit = length).lists)
    }

    @Test fun oversizedBackupDoesNotOpenDestinationAndOversizedInputIsRejected() {
        val bytes = WordListCodec.encode(listOf(original)).toByteArray()
        assertThrows(BackupSizeException::class.java) {
            writeFullBackup(listOf(original), { error("Opening the destination is too early") }, { null },
                limit = bytes.size - 1)
        }
        assertThrows(BackupSizeException::class.java) {
            readFullBackup(bytes.inputStream(), limit = bytes.size - 1)
        }
    }

    @Test fun backupProviderThatChangesAFewBytesFailsVerification() {
        val out = ByteArrayOutputStream()
        assertThrows(IOException::class.java) {
            writeFullBackup(listOf(original), { out }, {
                out.toByteArray().apply { this[lastIndex] = 32 }.inputStream()
            })
        }
    }

    @Test fun streamingStorageAndBackupRoundTripTwentyThousandCards() {
        val list = original.copy(words = List(MAX_WORDS_PER_LIST) { i ->
            StoredWord("Wort $i", "перевод $i", "təst", 0.5)
        })
        val file = folder.root.resolve("large.json")
        WordListStorage(file).apply { load(); save(listOf(list)) }
        val outcome = file.inputStream().use { readFullBackup(it) }
        assertEquals(MAX_WORDS_PER_LIST.toLong(), outcome.totalWords)
        assertFalse(outcome.needsCompatibilityConfirmation)
        assertEquals(list, outcome.lists.single())
    }

    @Test fun unsuccessfulRetryLeavesNextRetryAvailable() = runBlocking {
        var fails = true
        var writes = 0
        val queue = SnapshotWriter(this, {}) {
            if (fails) throw IOException("not enough disk space")
            writes++
        }
        queue.changed()
        queue.drain()
        assertFalse(queue.retry())
        fails = false
        assertTrue(queue.retry())
        assertEquals(1, writes)
    }

    @Test fun streamingSnapshotRejectsTrailingDataAndNestedDuplicates() {
        val text = WordListCodec.encode(listOf(original))
        assertThrows(Exception::class.java) { WordListCodec.decode("$text {}") }
        assertThrows(Exception::class.java) {
            WordListCodec.decode(text.replace("\"weight\":2.0", "\"weight\":2.0,\"weight\":3.0"))
        }
    }
}

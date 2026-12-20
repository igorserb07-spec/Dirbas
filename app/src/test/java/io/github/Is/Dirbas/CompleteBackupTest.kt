package io.github.Is.Dirbas

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class CompleteBackupTest {
    @Test fun completeCopyKeepsWeightedDictionariesHistoryAndGoal() {
        val lists = listOf(StoredList(1, "Слова", listOf(StoredWord("apple", "яблоко", "[æpəl]", 2.0))))
        val history = """{"schema":1,"label":"яблоко"}"""
        val output = ByteArrayOutputStream()
        writeCompleteBackup(lists, 15, history, { output }, { ByteArrayInputStream(output.toByteArray()) })
        val decoded = readCompleteBackup(ByteArrayInputStream(output.toByteArray()))
        assertEquals(lists, decoded.dictionaries.lists)
        assertEquals(15, decoded.dailyGoal)
        assertEquals(history, decoded.history)
    }

    @Test fun oldCopyRemainsDictionaryOnly() {
        val output = ByteArrayOutputStream()
        writeFullBackup(emptyList(), { output }, { ByteArrayInputStream(output.toByteArray()) })
        assertFalse(output.toString("UTF-8").contains("dirbasCompleteBackup"))
        assertEquals(emptyList<StoredList>(), readFullBackup(ByteArrayInputStream(output.toByteArray())).lists)
    }

    @Test(expected = BackupSizeException::class)
    fun oversizedCompleteCopyDoesNotOpenTheDestination() {
        writeCompleteBackup(emptyList(), 10, "a".repeat(128),
            { error("destination opened too early") }, { error("destination read too early") }, limit = 100)
    }
}
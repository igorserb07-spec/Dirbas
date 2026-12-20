package io.github.Is.Dirbas

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException

class BackupRecoveryTest {
    @get:Rule val folder = TemporaryFolder()

    private val original = StoredList(4, "5.30", listOf(StoredWord("test", "тест", "тэст", 0.37)),
        "ADAPTIVE", "en", "ru")
    private val other = StoredList(4, "Deutsch", listOf(StoredWord("Haus", "house", "", 3.5)),
        "ONE_TIME", "de", "en")

    @Test fun portableFullSnapshotSurvivesDeletionOfAppStorage() {
        val oldFile = folder.root.resolve("old.json")
        val old = WordListStorage(oldFile)
        assertNull(old.load())
        old.save(listOf(original, other.copy(id = 5)))
        val outside = folder.root.resolve("full-backup.json")
        outside.writeText(oldFile.readText())
        assertTrue(oldFile.delete())
        val fresh = WordListStorage(folder.root.resolve("fresh.json"))
        assertNull(fresh.load())
        val read = WordListCodec.decode(outside.readText()).lists
        assertEquals(read, fresh.restore(read))
        assertEquals(listOf(original, other.copy(id = 5)), fresh.load())
    }

    @Test fun restoreKeepsCurrentAndReassignsCollidingIdsWithoutDuplicates() {
        val merged = mergeRestoredLists(listOf(original), listOf(other, original.copy(id = 7)))
        assertEquals(2, merged.size)
        assertEquals(original, merged[0])
        assertEquals(other.copy(id = merged[1].id), merged[1].copy(progressId = null))
        val newIdentity = requireNotNull(merged[1].progressId)
        assertEquals(newIdentity, java.util.UUID.fromString(newIdentity).toString())
        assertEquals(merged, WordListCodec.decode(WordListCodec.encode(merged)).lists)
        assertNotEquals(merged[0].id, merged[1].id)
        assertEquals(merged, mergeRestoredLists(merged, listOf(other, original)))
    }

    @Test fun previousSnapshotSurvivesCorruptionAndRecoveryKeepsOriginalBytes() {
        val file = folder.root.resolve("word_lists.json")
        val store = WordListStorage(file)
        assertNull(store.load())
        store.save(listOf(original))
        store.save(listOf(original.copy(name = "renamed")))
        file.writeText("{broken data")
        val recovery = WordListStorage(file)
        assertThrows(Exception::class.java) { recovery.load() }
        assertEquals("{broken data", file.readText())
        val backup = requireNotNull(recovery.latestBackup())
        assertEquals(listOf(original), backup)
        recovery.restore(backup)
        assertEquals(listOf(original), recovery.load())
        assertEquals("{broken data", folder.root.listFiles()!!.single {
            it.name.startsWith("word_lists.json.unreadable-")
        }.readText())
    }

    @Test fun failedReplaceLeavesBothPrimaryAndPreviousReadable() {
        val file = folder.root.resolve("word_lists.json")
        val store = WordListStorage(file)
        store.load()
        store.save(listOf(original))
        val failing = WordListStorage(file) { tmp, dest -> dest != file && tmp.renameTo(dest) }
        failing.load()
        assertThrows(IOException::class.java) { failing.save(listOf(other)) }
        assertEquals(listOf(original), WordListStorage(file).load())
        assertEquals(listOf(original), failing.latestBackup())
    }

    @Test fun legacyAlternateFieldNamesAndMissingOptionalFieldsMigrateWithoutLoss() {
        val legacy = """[{"id":1,"name":"Deutsch","words":[{"source":"Haus","translation":"дом"}]}]"""
        val decoded = WordListCodec.decode(legacy)
        assertEquals(0, decoded.schemaVersion)
        val word = decoded.lists.single().words.single()
        assertEquals(StoredWord("Haus","дом"), word)
        assertEquals(decoded.lists, WordListCodec.decode(WordListCodec.encode(decoded.lists)).lists)
        assertEquals("Haus", WordListCodec.decodePortable(
            """{"name":"Test","words":[{"source":"Haus","translation":"дом"}]}"""
        ).words.single().source)
        assertThrows(IllegalArgumentException::class.java) {
            WordListCodec.decode(legacy.replace("\"source\":\"Haus\"", "\"source\":\"Haus\",\"english\":\"not Haus\""))
        }
    }

    @Test fun unknownSchemaRemainsUntouchedUntilExplicitRecovery() {
        val file = folder.newFile("word_lists.json")
        val future = """{"schemaVersion":88,"lists":[{"futureData":"keep verbatim"}]}"""
        file.writeText(future)
        val store = WordListStorage(file)
        assertThrows(IllegalArgumentException::class.java) { store.load() }
        assertThrows(IllegalStateException::class.java) { store.save(emptyList()) }
        assertEquals(future, file.readText())
    }
}

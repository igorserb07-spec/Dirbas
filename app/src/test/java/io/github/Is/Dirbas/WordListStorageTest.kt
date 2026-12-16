package io.github.Is.Dirbas

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class WordListStorageTest {
    @get:Rule val folder = TemporaryFolder()

    private val legacy = """[
       {"id":7,"name":"Список","words":[
           {"english":"apple","russian":"яблоко"},
           {"english":"house","russian":"дом","transcription":null,"weight":1.8}
       ]},
       {"id":9,"name":"Тренировка","distributionMode":"ADAPTIVE","words":[
           {"english":"cat","russian":"кот","transcription":"kæt","weight":0.2}
       ]}
    ]"""

    @Test fun legacyRoundTripAndVerbatimBackup() {
        val file = folder.newFile("word_lists.json")
        file.writeText(legacy)
        val store = WordListStorage(file)
        val lists = requireNotNull(store.load())
        assertEquals(legacy, file.readText()) // startup doesn't rewrite
        assertEquals(listOf(7, 9), lists.map { it.id })
        assertEquals(listOf("Список", "Тренировка"), lists.map { it.name })
        assertEquals("PILE", lists[0].distributionMode)
        assertEquals("ADAPTIVE", lists[1].distributionMode)
        assertEquals(StoredWord("apple", "яблоко"), lists[0].words[0])
        assertEquals(1.8, lists[0].words[1].weight, 0.0)
        assertEquals("", lists[0].words[1].transcription)
        assertEquals(StoredWord("cat", "кот", "kæt", 0.2), lists[1].words[0])
        val updated = listOf(lists[0].copy(name = "Новое имя"), lists[1])
        store.save(updated)
        assertEquals(1, WordListCodec.decode(file.readText()).schemaVersion)
        assertEquals(updated, WordListStorage(file).load())
        assertEquals(legacy, file.resolveSibling("word_lists.json.legacy.bak").readText())
        store.save(lists)
        assertEquals(legacy, file.resolveSibling("word_lists.json.legacy.bak").readText())
    }

    @Test fun emptyFileIsDifferentFromEmptyCollectionAndFirstRun() {
        val file = folder.root.resolve("word_lists.json")
        val store = WordListStorage(file)
        assertNull(store.load())
        file.writeText("[]")
        assertEquals(emptyList<StoredList>(), store.load())
        store.save(emptyList())
        assertEquals(emptyList<StoredList>(), WordListStorage(file).load())
        file.writeText("")
        assertThrows(IllegalArgumentException::class.java) { store.load() }
        assertThrows(IllegalStateException::class.java) { store.save(emptyList()) }
        assertEquals("", file.readText())
    }

    @Test fun corruptUnknownOrPartiallyValidDataIsNeverReplaced() {
        val unsupported = listOf(
            "[", "null", """{"schemaVersion":2,"lists":[]}""",
            """{"schemaVersion":1,"lists":[{"id":7,"name":"Новое","words":[{"english":"a","russian":"а","example":"future"}]}]}""",
            """[{"id":7,"name":"Нормальный","words":[]},{"id":9,"name":"Оборванный"}]""",
            """[{"id":7,"name":"A","words":[]},{"id":7,"name":"B","words":[]}]""",
            """[{"id":7,"name":"A","words":[],"distributionMode":"FUTURE"}]"""
        )
        val file = folder.newFile("word_lists.json")
        for (text in unsupported) {
            file.writeText(text)
            val store = WordListStorage(file)
            assertThrows(Exception::class.java) { store.load() }
            assertThrows(IllegalStateException::class.java) { store.save(emptyList()) }
            assertEquals(text, file.readText())
        }
        assertFalse(file.resolveSibling("word_lists.json.legacy.bak").exists())
    }

    @Test fun failedAtomicReplacementKeepsOriginalAndBackup() {
        val file = folder.newFile("word_lists.json")
        file.writeText(legacy)
        val store = WordListStorage(file) { temp, target -> target != file && temp.renameTo(target) }
        val original = store.load()
        assertThrows(java.io.IOException::class.java) { store.save(emptyList()) }
        assertEquals(legacy, file.readText())
        assertEquals(legacy, file.resolveSibling("word_lists.json.legacy.bak").readText())
        assertEquals(original, WordListStorage(file).load())
        assertFalse(folder.root.listFiles()!!.any { it.name.endsWith(".tmp") })
    }

    @Test fun portableImportValidatesRequiredFieldsButAllowsMissingTranscription() {
        val result = WordListCodec.decodePortable(
            """{"name":"Список","words":[{"english":"a","russian":"а"}]}"""
        )
        assertEquals(PortableWord("a", "а", ""), result.words.single())
        assertThrows(IllegalArgumentException::class.java) {
            WordListCodec.decodePortable("""{"name":"Список","words":[{"english":"a","russian":null}]}""")
        }
    }

    @Test fun legacyLanguagePairAndOneTimeModeSurviveMigration() {
        val file = folder.newFile("word_lists.json")
        val raw = """[{"id":3,"name":"Test","words":[{"english":"Haus","russian":"house","weight":2.5}],"distributionMode":"ONE_TIME","sourceLang":"de","targetLang":"en-GB"}]"""
        file.writeText(raw)
        val store = WordListStorage(file)
        val loaded = requireNotNull(store.load())
        val list = loaded.single()
        assertEquals("ONE_TIME", list.distributionMode)
        assertEquals("de", list.sourceLang)
        assertEquals("en-GB", list.targetLang)
        assertEquals(2.5, list.words.single().weight, 0.0)
        store.save(loaded)
        assertEquals(loaded, WordListStorage(file).load())
        assertEquals(raw, file.resolveSibling("word_lists.json.legacy.bak").readText())
        val imported = WordListCodec.decodePortable(
            """{"name":"Test","words":[{"english":"Haus","russian":"house"}],"sourceLang":"de","targetLang":"en-GB"}"""
        )
        assertEquals("de", imported.sourceLang)
        assertEquals("en-GB", imported.targetLang)
    }

    @Test fun backupWithoutPrimaryDoesNotSeedDemoLists() {
        val file = folder.root.resolve("word_lists.json")
        val backup = folder.newFile("word_lists.json.legacy.bak")
        backup.writeText(legacy)
        val store = WordListStorage(file)
        assertThrows(java.io.IOException::class.java) { store.load() }
        assertThrows(IllegalStateException::class.java) { store.save(emptyList()) }
        assertFalse(file.exists())
        assertEquals(legacy, backup.readText())
    }

    @Test fun invalidUtf8AndDuplicateVersionCannotBeSilentlyRewritten() {
        val file = folder.newFile()
        val invalid = legacy.toByteArray().apply { this[indexOf('a'.code.toByte())] = 0xff.toByte() }
        val duplicate = """{"schemaVersion":2,"schemaVersion":1,"lists":[]}""".toByteArray()
        for (original in listOf(invalid, duplicate)) {
            file.writeBytes(original)
            val storage = WordListStorage(file)
            assertThrows(Exception::class.java) { storage.load() }
            assertThrows(IllegalStateException::class.java) { storage.save(emptyList()) }
            assertArrayEquals(original, file.readBytes())
        }
    }
}

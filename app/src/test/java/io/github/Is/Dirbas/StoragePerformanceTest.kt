package io.github.Is.Dirbas

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import kotlin.system.measureNanoTime

class StoragePerformanceTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun twentyThousandCardsSaveRotateAndRestoreUnderLoad() {
        val words = List(20_000) { n ->
            StoredWord("Wort $n", "Перевод $n " + "фраза ".repeat(68), "test", 0.5)
        }
        val data = listOf(StoredList(1, "Нагрузка", words, "ADAPTIVE", "de", "ru"))
        val updated = listOf(data.single().copy(name = "Новое имя"))
        val file = temp.root.resolve("word_lists.json")
        val saf = temp.root.resolve("external.json")
        val storage = WordListStorage(file)
        assertNull(storage.load())
        val initial = measureNanoTime { storage.save(data) }
        val rotation = measureNanoTime { storage.save(updated) }
        assertTrue("Fixture must exercise a multi-MiB file", file.length() > 12 * 1024 * 1024)
        val export = measureNanoTime { writeFullBackup(updated, { saf.outputStream() }, { saf.inputStream() }) }
        // Same canonical stream; external backup still gets read-back verification.
        assertEquals(file.length(), saf.length())
        val previous = file.resolveSibling("word_lists.json.previous.bak")
        val load = measureNanoTime {
            val recovered = readFullBackup(saf.inputStream())
            assertEquals(20_000L, recovered.totalWords)
            assertEquals(updated, recovered.lists)
        }
        assertTrue(previous.isFile)
        assertEquals(data, WordListStorage(previous).load())
        println("20k cards / ${saf.length()} B, JVM max heap ${Runtime.getRuntime().maxMemory() / (1024 * 1024)} MiB: " +
            "save=${initial / 1e6}ms rotate=${rotation / 1e6}ms export=${export / 1e6}ms read+compare=${load / 1e6}ms")
    }

    @Test fun streamingWriterPreservesCanonicalFormatAndUnicodeEscaping() {
        val data = listOf(StoredList(7, "имя <1>", listOf(StoredWord("Ann's", "кот\nЛуна", "", 1.0))))
        val oldWriter = com.google.gson.GsonBuilder().setStrictness(com.google.gson.Strictness.STRICT).create()
        val baseline = oldWriter.toJson(StoredLists(1, data))
        assertEquals(baseline, WordListCodec.encode(data))
        assertEquals(data, WordListCodec.decode(baseline).lists)
    }

    @Test fun shortAnswerCheckReportsP95WithoutATimingAssertion() {
        repeat(5_000) { gradeAnswer("самалёт", "самолёт") }
        val samples = LongArray(8_192) { i ->
            val actual = if (i % 2 == 0) "самалёт" else "самолёт"
            val start = System.nanoTime()
            val grade = gradeAnswer(actual, "самолёт")
            val elapsed = System.nanoTime() - start
            assertEquals(if (i % 2 == 0) AnswerStatus.TYPO else AnswerStatus.CORRECT, grade)
            elapsed
        }.sortedArray()
        println("Short answer JVM p95: ${samples[samples.size * 95 / 100] / 1e6} ms")
    }
}

package io.github.Is.Dirbas

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.FilterInputStream

class PortableExportTest {
    private val word = PortableWord("Grüße", "Приветствие", "[ˈɡʁyːsə]")
    private val list = PortableWordList("Немецкий", listOf(word), "de", "ru")

    private fun encodePortable(value: PortableWordList, limit: Int = PORTABLE_LIMIT): ByteArray {
        val prepared = PreparedPortable.from(value, limit)
        val sink = ByteArrayOutputStream()
        assertTrue(prepared.writeVerified({ sink }, { sink.toByteArray().inputStream() }))
        return sink.toByteArray().also { assertEquals(it.size, prepared.byteCount) }
    }

    @Test fun exportImportRoundTripKeepsLanguagesAndTranscription() {
        assertEquals(list, encodePortable(list).inputStream().readPortable())
    }

    @Test fun emptyListRoundTripKeepsMetadata() {
        val empty = list.copy(words = emptyList())
        assertEquals(empty, encodePortable(empty).inputStream().readPortable())
    }

    @Test fun byteLimitCountsUtf8IncludingNonAscii() {
        val bytes = encodePortable(list)
        assertArrayEquals(bytes, encodePortable(list, bytes.size))
        assertThrows(IllegalArgumentException::class.java) { encodePortable(list, bytes.size - 1) }
        assertEquals(list, bytes.inputStream().readPortable(bytes.size))
    }

    @Test fun productionByteLimitRejectsLargeDictionary() {
        val large = list.copy(words = List(100) { word.copy(translation = "é".repeat(45_000)) })
        assertThrows(IllegalArgumentException::class.java) { encodePortable(large) }
    }

    @Test fun exportAndImportAcceptMaximumWordCountButNotMore() {
        val atLimit = list.copy(words = List(MAX_WORDS_PER_LIST) { word })
        val encoded = encodePortable(atLimit)
        assertEquals(MAX_WORDS_PER_LIST, encoded.inputStream().readPortable().words.size)
        assertThrows(IllegalArgumentException::class.java) {
            encodePortable(atLimit.copy(words = atLimit.words + word))
        }
    }

    @Test fun exporterValidatesWordsAndLanguageBeforeWriting() {
        assertThrows(IllegalArgumentException::class.java) {
            encodePortable(list.copy(words = listOf(word.copy(translation = "  "))))
        }
        assertThrows(IllegalArgumentException::class.java) {
            encodePortable(list.copy(sourceLang = ""))
        }
    }

    @Test fun filenamesKeepUnicodeAndReplaceIllegalCharacters() {
        assertEquals("Русский язык.json", portableFileName("Русский язык"))
        assertEquals("Дом_сад_.json", portableFileName("Дом/сад?"))
        assertEquals("word_list.json", portableFileName(".."))
        assertEquals("_CON.txt.json", portableFileName("CON.txt"))
    }

    @Test fun longUnicodeFilenamesDoNotSplitSurrogatePairs() {
        val emoji = "🦌"
        val filename = portableFileName(emoji.repeat(100))
        assertEquals(emoji.repeat(60) + ".json", filename)
        assertTrue(filename.toByteArray().size <= 255)
    }

    @Test fun preparedSnapshotIsStableAndRejectsCorruptReadback() {
        val originalWords = mutableListOf(word)
        val prepared = PreparedPortable.from(list.copy(words = originalWords))
        originalWords[0] = word.copy(translation = "Замена")
        val sink = ByteArrayOutputStream()
        val oneByteAtATime = {
            object : FilterInputStream(sink.toByteArray().inputStream()) {
                override fun read(b: ByteArray, off: Int, len: Int): Int = super.read(b, off, minOf(1, len))
            }
        }
        assertTrue(prepared.writeVerified({ sink }, oneByteAtATime))
        val expected = sink.toByteArray()
        assertEquals(list, expected.inputStream().readPortable())

        for (mismatch in listOf(
            expected.copyOf().also { it[0] = '['.code.toByte() },
            expected.copyOf(expected.size - 1),
            expected + byteArrayOf(32)
        )) {
            assertFalse(prepared.writeVerified({ ByteArrayOutputStream() }, { mismatch.inputStream() }))
        }
    }
}

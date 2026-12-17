package io.github.Is.Dirbas

import org.junit.Assert.*
import org.junit.Test

class PortableExportTest {
    private val word = PortableWord("Grüße", "Приветствие", "[ˈɡʁyːsə]")
    private val list = PortableWordList("Немецкий", listOf(word), "de", "ru")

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
}

package io.github.Is.Dirbas

import org.junit.Assert.*
import org.junit.Test
import java.io.FilterInputStream
import java.io.InputStream
import java.io.SequenceInputStream

class PortableReaderTest {
    private val item = """{"source":"一","translation":"one"}"""
    private fun document(n: Int) = """{"name":"字","words":[${List(n) { item }.joinToString()}]}"""

    @Test fun wordBoundary() {
        assertEquals(20000, document(20000).byteInputStream().readPortable().words.size)
        assertThrows(IllegalArgumentException::class.java) { document(20001).byteInputStream().readPortable() }
    }

    @Test fun byteBoundaryAndInvalidEncoding() {
        val bytes = document(1).toByteArray()
        assertEquals("字", bytes.inputStream().readPortable(bytes.size).name)
        val large = (bytes + ByteArray(999)).inputStream()
        assertThrows(IllegalArgumentException::class.java) { large.readPortable(bytes.size) }
        assertEquals(998, large.available())
        assertThrows(java.nio.charset.CharacterCodingException::class.java) {
            (bytes + 0xff.toByte()).inputStream().readPortable()
        }
    }

    @Test fun invalidDocuments() {
        val text = document(1)
        for (bad in listOf("""{"name":"missing words"}""", text.dropLast(1), text + "{}", text.replace(item, "null"),
            text.replace("one", " "), text.replace(item, """{"english":"a","source":"b","russian":"c"}"""),
            text.replace(item, """{"english":"a","english":"b","russian":"c"}"""))) {
            assertThrows(Exception::class.java) { bad.byteInputStream().readPortable() }
        }
    }

    @Test fun strictUtf8ImportWorksAcrossSingleByteChunks() {
        val text = """{"name":"🦌","sourceLang":"ja","targetLang":"ru","words":[{"source":"鹿","translation":"олень","transcription":"ɕika"}]}"""
        val stream = object : FilterInputStream(text.byteInputStream()) {
            override fun read(buffer: ByteArray, offset: Int, count: Int): Int =
                super.read(buffer, offset, minOf(count, 1))
        }
        val decoded = stream.readPortable()
        assertEquals("🦌", decoded.name)
        assertEquals(PortableWord("鹿", "олень", "ɕika"), decoded.words.single())
    }

    @Test fun productionByteBoundaryCanBeReadWithoutAllocatingWholeFixture() {
        val compact = document(1).toByteArray()
        // Strict JSON allows trailing whitespace, which must count towards the real byte limit.
        fun input(total: Int): InputStream = SequenceInputStream(compact.inputStream(), object : InputStream() {
            var remaining = total - compact.size
            override fun read(): Int = if (remaining-- > 0) 32 else -1
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                if (len == 0) return 0
                if (remaining == 0) return -1
                val n = minOf(remaining, len)
                b.fill(32, off, off + n)
                remaining -= n
                return n
            }
        })
        assertEquals("字", input(PORTABLE_LIMIT).readPortable().name)
        assertThrows(IllegalArgumentException::class.java) { input(PORTABLE_LIMIT + 1).readPortable() }
    }
}

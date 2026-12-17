package io.github.Is.Dirbas

import org.junit.Assert.*
import org.junit.Test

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
}

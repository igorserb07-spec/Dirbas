package io.github.Is.Dirbas

import com.google.gson.Gson
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.io.OutputStreamWriter

private val portableGson = Gson()

/** Limit the UTF-8 document, not the number of characters in the list. */
internal fun encodePortable(list: PortableWordList, limit: Int = PORTABLE_LIMIT): ByteArray {
    requireDictionarySize(list.words.size)
    requireDictionaryLanguages(list.sourceLang, list.targetLang)
    list.words.forEach { requireDictionaryWord(it.source, it.translation) }

    val bytes = ByteArrayOutputStream()
    val bounded = object : OutputStream() {
        private fun checkSize(count: Int) {
            require(count <= limit - bytes.size()) { "Список занимает больше 8 МиБ. Разделите его на несколько списков." }
        }

        override fun write(value: Int) {
            checkSize(1)
            bytes.write(value)
        }

        override fun write(buffer: ByteArray, offset: Int, length: Int) {
            checkSize(length)
            bytes.write(buffer, offset, length)
        }
    }
    OutputStreamWriter(bounded, Charsets.UTF_8.newEncoder()).use { writer ->
        portableGson.toJson(list, writer)
    }
    return bytes.toByteArray()
}

private val reservedFileStem = Regex("""(?i)^(?:CON|PRN|AUX|NUL|COM[1-9¹²³]|LPT[1-9¹²³])$""")

/** Keep Unicode while avoiding invalid characters, reserved Windows names and long UTF-8 names. */
internal fun portableFileName(name: String): String {
    val safe = name.map { c ->
        if (c.isISOControl() || c in """<>:"/\|?*""") '_' else c
    }.joinToString("").trim { it.isWhitespace() || it == '.' }
        .takeUnless { it.isBlank() || it.all { c -> c == '_' || c.isWhitespace() } }
        ?: "word_list"
    val stem = safe.substring(0, safe.offsetByCodePoints(0, minOf(60, safe.codePointCount(0, safe.length))))
        .trimEnd { it.isWhitespace() || it == '.' }
    val prefix = if (reservedFileStem.matches(stem.substringBefore('.').trimEnd())) "_" else ""
    return "$prefix$stem.json"
}

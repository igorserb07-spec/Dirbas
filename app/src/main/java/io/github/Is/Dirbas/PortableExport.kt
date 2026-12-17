package io.github.Is.Dirbas

import com.google.gson.Gson
import java.io.InputStream
import java.io.OutputStream
import java.io.OutputStreamWriter
import java.security.DigestOutputStream
import java.security.MessageDigest

private val portableGson = Gson()

private fun PortableWordList.validateForExport() {
    requireDictionarySize(words.size)
    requireDictionaryLanguages(sourceLang, targetLang)
    words.forEach { requireDictionaryWord(it.source, it.translation) }
}

private fun PortableWordList.encodeTo(output: OutputStream) {
    OutputStreamWriter(output, Charsets.UTF_8.newEncoder()).use { writer ->
        portableGson.toJson(this, writer)
    }
}

private const val TOO_LARGE = "Список занимает больше 8 МиБ. Разделите его на несколько списков."

private class CountedOutput(private val limit: Int) : OutputStream() {
    var size = 0
        private set

    private fun add(count: Int) {
        require(count <= limit - size) { TOO_LARGE }
        size += count
    }

    override fun write(value: Int) {
        add(1)
    }

    override fun write(buffer: ByteArray, offset: Int, length: Int) {
        add(length)
    }
}

/**
 * Capture immutable data and verify its byte size before the system can create a document.
 * The actual export replays serialization of this snapshot directly to the provider.
 */
internal class PreparedPortable private constructor(
    private val list: PortableWordList,
    val byteCount: Int,
    private val expectedDigest: ByteArray
) {
    companion object {
        fun from(list: PortableWordList, limit: Int = PORTABLE_LIMIT): PreparedPortable {
            list.validateForExport()
            val snapshot = list.copy(words = list.words.toList())
            val hash = MessageDigest.getInstance("SHA-256")
            val output = CountedOutput(limit)
            snapshot.encodeTo(DigestOutputStream(output, hash))
            return PreparedPortable(snapshot, output.size, hash.digest())
        }
    }

    fun writeVerified(openOutput: () -> OutputStream?, openInput: () -> InputStream?): Boolean {
        list.encodeTo(openOutput() ?: return false)
        val hash = MessageDigest.getInstance("SHA-256")
        return openInput()?.use { input ->
            val buffer = ByteArray(8192)
            var remaining = byteCount
            while (remaining > 0) {
                val n = input.read(buffer, 0, minOf(buffer.size, remaining))
                if (n <= 0) return false
                hash.update(buffer, 0, n)
                remaining -= n
            }
            input.read() == -1 && expectedDigest.contentEquals(hash.digest())
        } ?: false
    }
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

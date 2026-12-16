package io.github.Is.Dirbas

import com.google.gson.Strictness
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import java.io.ByteArrayOutputStream
import java.io.InputStream

internal const val PORTABLE_LIMIT = 8 * 1024 * 1024

internal fun InputStream.readPortable(limit: Int = PORTABLE_LIMIT): PortableWordList {
    val bytes = ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    while (true) {
        val n = read(buffer, 0, minOf(buffer.size, limit - bytes.size() + 1))
        if (n < 0) break
        require(n > 0 && n <= limit - bytes.size()) { "Файл больше 8 МиБ" }
        bytes.write(buffer, 0, n)
    }
    return WordListCodec.decodePortable(bytes.toByteArray().decodeToString(throwOnInvalidSequence = true))
}

// Read one record at a time so tiny invalid records cannot inflate a huge JSON tree.
internal fun parsePortable(text: String): PortableWordList {
    val input = JsonReader(text.reader()).apply { strictness = Strictness.STRICT }
    fun fields(onField: (String) -> Unit) {
        input.beginObject()
        val seen = hashSetOf<String>()
        while (input.hasNext()) {
            val key = input.nextName()
            require(seen.add(key))
            onField(key)
        }
        input.endObject()
    }
    fun string(): String {
        require(input.peek() == JsonToken.STRING)
        return input.nextString()
    }
    fun alias(old: String?): String = string().also {
        require(it.isNotBlank() && (old == null || old == it))
    }
    var name: String? = null
    var source = "en"
    var target = "ru"
    val words = mutableListOf<PortableWord>()
    fields { key ->
        when (key) {
            "name" -> name = string()
            "sourceLang" -> source = string()
            "targetLang" -> target = string()
            "words" -> {
                input.beginArray()
                while (input.hasNext()) {
                    require(words.size < MAX_WORDS_PER_LIST)
                    var a: String? = null
                    var b: String? = null
                    var transcription = ""
                    fields {
                        when (it) {
                            "english", "source" -> a = alias(a)
                            "russian", "translation" -> b = alias(b)
                            "transcription" -> if (input.peek() == JsonToken.NULL) input.nextNull()
                                else transcription = string()
                            else -> input.skipValue()
                        }
                    }
                    words.add(PortableWord(requireNotNull(a), requireNotNull(b), transcription))
                }
                input.endArray()
            }
            else -> input.skipValue()
        }
    }
    require(input.peek() == JsonToken.END_DOCUMENT && words.isNotEmpty())
    require(source.isNotBlank() && target.isNotBlank())
    return PortableWordList(requireNotNull(name), words, source, target)
}

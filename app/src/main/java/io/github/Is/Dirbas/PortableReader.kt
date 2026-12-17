package io.github.Is.Dirbas

import com.google.gson.Strictness
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import java.io.ByteArrayOutputStream
import java.io.InputStream

internal const val PORTABLE_LIMIT = 8 * 1024 * 1024

internal fun dictionarySizeAllowed(count: Int): Boolean = count in 0..MAX_WORDS_PER_LIST

internal fun dictionaryWordAllowed(source: String, translation: String): Boolean =
    source.isNotBlank() && translation.isNotBlank()

internal fun requireDictionarySize(count: Int) {
    require(dictionarySizeAllowed(count)) { "В списке не может быть больше $MAX_WORDS_PER_LIST слов." }
}

internal fun requireDictionaryWord(source: String, translation: String) {
    require(dictionaryWordAllowed(source, translation)) { "Слово и перевод не должны быть пустыми." }
}

internal fun requireDictionaryLanguages(source: String, target: String) {
    require(source.isNotBlank() && target.isNotBlank()) { "У списка должны быть указаны оба языка." }
}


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
        require(old == null || old == it)
    }
    var name: String? = null
    var source = "en"
    var target = "ru"
    var words: MutableList<PortableWord>? = null
    fields { key ->
        when (key) {
            "name" -> name = string()
            "sourceLang" -> source = string()
            "targetLang" -> target = string()
            "words" -> {
                val parsed = mutableListOf<PortableWord>()
                input.beginArray()
                while (input.hasNext()) {
                    requireDictionarySize(parsed.size + 1)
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
                    val original = requireNotNull(a)
                    val translation = requireNotNull(b)
                    requireDictionaryWord(original, translation)
                    parsed.add(PortableWord(original, translation, transcription))
                }
                input.endArray()
                words = parsed
            }
            else -> input.skipValue()
        }
    }
    require(input.peek() == JsonToken.END_DOCUMENT)
    requireDictionaryLanguages(source, target)
    return PortableWordList(requireNotNull(name), requireNotNull(words), source, target)
}

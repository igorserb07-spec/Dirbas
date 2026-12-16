package io.github.Is.Dirbas

import com.google.gson.GsonBuilder
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.Strictness
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import java.io.File
import java.io.IOException

// The on-disk contract is separate from the Compose and training models.
internal data class StoredWord(
    val english: String,
    val russian: String,
    val transcription: String = "",
    val weight: Double = 1.0
)

internal data class StoredList(
    val id: Int,
    val name: String,
    val words: List<StoredWord>,
    val distributionMode: String = "PILE",
    val sourceLang: String = "en",
    val targetLang: String = "ru"
)

internal data class StoredLists(val schemaVersion: Int, val lists: List<StoredList>)

internal object WordListCodec {
    const val VERSION = 1
    private val gson = GsonBuilder().setStrictness(Strictness.STRICT).create()
    private val modes = setOf("PILE", "PROGRESSIVE", "ADAPTIVE", "ONE_TIME")

    // Gson's tree adapter silently keeps only the last occurrence of a key.
    private fun validateKeys(reader: JsonReader, depth: Int = 0) {
        require(depth <= 8)
        when (reader.peek()) {
            JsonToken.BEGIN_ARRAY -> {
                reader.beginArray()
                while (reader.hasNext()) validateKeys(reader, depth + 1)
                reader.endArray()
            }
            JsonToken.BEGIN_OBJECT -> {
                reader.beginObject()
                val keys = hashSetOf<String>()
                while (reader.hasNext()) {
                    require(keys.add(reader.nextName())) { "Duplicate JSON field" }
                    validateKeys(reader, depth + 1)
                }
                reader.endObject()
            }
            else -> reader.skipValue()
        }
    }

    fun decode(text: String): StoredLists {
        require(text.isNotBlank()) { "Empty snapshot" }
        validateKeys(gson.newJsonReader(text.reader()))
        val root = requireNotNull(gson.fromJson(text, JsonElement::class.java))
        val version: Int
        val rows: JsonElement
        if (root.isJsonArray) {
            version = 0 // The original releases stored a bare array.
            rows = root
        } else {
            val obj = root.asJsonObject
            version = obj.required("schemaVersion").integer()
            require(version == VERSION) { "Unsupported word-list schema: $version" }
            obj.only("schemaVersion", "lists")
            rows = obj.required("lists")
        }

        val ids = mutableSetOf<Int>()
        val lists = rows.asJsonArray.map { row ->
            val list = row.asJsonObject
            list.only("id", "name", "words", "distributionMode", "sourceLang", "targetLang")
            val id = list.required("id").integer()
            require(id > 0 && id < Int.MAX_VALUE && ids.add(id)) { "Invalid or duplicate list ID" }
            val mode = list.optional("distributionMode")?.string() ?: "PILE"
            require(mode in modes) { "Unknown distribution mode" }

            StoredList(
                id = id,
                name = list.required("name").string(),
                words = list.required("words").asJsonArray.map { value ->
                    val word = value.asJsonObject
                    word.only("english", "russian", "source", "translation", "transcription", "weight")
                    val weight = word.optional("weight")?.let {
                        require(it.isJsonPrimitive && it.asJsonPrimitive.isNumber)
                        it.asDouble.also { w -> require(w.isFinite()) }
                    } ?: 1.0
                    StoredWord(
                        english = word.alias("english", "source"),
                        russian = word.alias("russian", "translation"),
                        transcription = word.optional("transcription")?.string().orEmpty(),
                        weight = if (weight > 0.0) weight else 1.0
                    )
                },
                distributionMode = mode,
                sourceLang = list.optional("sourceLang")?.string() ?: "en",
                targetLang = list.optional("targetLang")?.string() ?: "ru"
            )
        }
        return StoredLists(version, lists)
    }

    fun decodePortable(text: String): PortableWordList = parsePortable(text)

    fun encode(lists: List<StoredList>): String = gson.toJson(StoredLists(VERSION, lists))

    private fun JsonObject.alias(canonical: String, alternative: String): String {
        val first = optional(canonical)?.string()
        val second = optional(alternative)?.string()
        require(first == null || second == null || first == second) {
            "Conflicting fields: $canonical and $alternative"
        }
        return requireNotNull(first ?: second) { "Missing required field: $canonical" }
    }

    private fun JsonObject.required(name: String): JsonElement =
        requireNotNull(optional(name)) { "Missing required field: $name" }

    private fun JsonObject.optional(name: String): JsonElement? = get(name)?.takeUnless { it.isJsonNull }

    private fun JsonObject.only(vararg names: String) {
        require(keySet().all { it in names }) { "Unrecognized fields; refusing to discard data" }
    }

    private fun JsonElement.string(): String {
        require(isJsonPrimitive && asJsonPrimitive.isString)
        return asString
    }

    private fun JsonElement.integer(): Int {
        require(isJsonPrimitive && asJsonPrimitive.isNumber)
        return requireNotNull(asString.toIntOrNull())
    }
}

/**
 * Reads and validates the whole snapshot before making it available to the UI.
 * Never writes a replacement for a file that failed to load.
 */
internal class WordListStorage(
    private val file: File,
    private val replace: (File, File) -> Boolean = { from, to -> from.renameTo(to) }
) {
    private var loaded = false
    private var legacySource: ByteArray? = null
    private var lastValid: ByteArray? = null

    /** null means first run; an empty list in an existing file is intentional. */
    fun load(): List<StoredList>? {
        loaded = false
        legacySource = null
        lastValid = null
        val result = if (file.exists() || legacyBackup.exists() || previousBackup.exists()) {
            // A backup without a primary is not a first launch.
            val bytes = file.readBytes()
            val snapshot = WordListCodec.decode(bytes.decodeToString(throwOnInvalidSequence = true))
            lastValid = bytes
            if (snapshot.schemaVersion == 0) legacySource = bytes
            snapshot.lists
        } else null
        loaded = true
        return result
    }

    private val legacyBackup get() = File(file.parentFile, "${file.name}.legacy.bak")

    private val previousBackup get() = File(file.parentFile, "${file.name}.previous.bak")

    fun latestBackup(): List<StoredList>? =
        sequenceOf(previousBackup, legacyBackup).filter { it.isFile }
            .firstNotNullOfOrNull { backup ->
                runCatching { WordListCodec.decode(backup.readBytes().decodeToString(throwOnInvalidSequence = true)).lists }.getOrNull()
            }

    fun save(lists: List<StoredList>) {
        check(loaded) { "The lists were not loaded safely" }
        saveValidated(lists)
    }

    /** Explicit recovery only. Preserve unreadable data before replacing it. */
    fun restore(incoming: List<StoredList>): List<StoredList> {
        val merged = mergeRestoredLists(if (loaded) lastValid?.let {
            WordListCodec.decode(it.decodeToString(throwOnInvalidSequence = true)).lists
        }.orEmpty() else emptyList(), incoming)
        if (!loaded && file.exists()) {
            val original = file.readBytes()
            val archive = File(file.parentFile, "${file.name}.unreadable-${java.util.UUID.randomUUID()}.bak")
            writeAtomically(archive, original)
        }
        saveValidated(merged)
        loaded = true
        return merged
    }

    private fun saveValidated(lists: List<StoredList>) {
        val text = WordListCodec.encode(lists)
        WordListCodec.decode(text)
        val bytes = text.encodeToByteArray(throwOnInvalidSequence = true)
        if (lastValid?.contentEquals(bytes) == true && file.isFile) return
        legacySource?.let { source ->
            if (!legacyBackup.exists()) writeAtomically(legacyBackup, source)
        }
        lastValid?.let { writeAtomically(previousBackup, it) }
        writeAtomically(file, bytes)
        lastValid = bytes
        legacySource = null
    }

    private fun writeAtomically(destination: File, bytes: ByteArray) {
        // Same directory is necessary for atomic rename on Android's filesDir.
        val temp = File.createTempFile(destination.name, ".tmp", destination.parentFile)
        try {
            temp.outputStream().use { out ->
                out.write(bytes)
                out.fd.sync()
            }
            if (!replace(temp, destination)) throw IOException("Could not replace ${destination.name}")
        } finally {
            temp.delete()
        }
    }
}

// Лимит из O(n) в pickNextWord и O(n)-сериализации на каждое save().
// 20000 покрывает реальные сценарии с запасом и защищает от импорта гигантов.
const val MAX_WORDS_PER_LIST = 20000

package io.github.Is.Dirbas

import com.google.gson.GsonBuilder
import com.google.gson.Strictness
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.Reader
import java.io.Writer
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets
import java.io.InputStreamReader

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
    val targetLang: String = "ru",
    val progressId: String? = null
)

internal data class StoredLists(val schemaVersion: Int, val lists: List<StoredList>)

internal fun InputStream.strictUtf8Reader(): Reader = InputStreamReader(this,
    StandardCharsets.UTF_8.newDecoder()
        .onMalformedInput(CodingErrorAction.REPORT)
        .onUnmappableCharacter(CodingErrorAction.REPORT)
).buffered()

internal object WordListCodec {
    const val VERSION = 1
    private val gson = GsonBuilder().setStrictness(Strictness.STRICT).create()
    private val modes = setOf("PILE", "PROGRESSIVE", "ADAPTIVE", "ONE_TIME")

    fun decode(text: String): StoredLists = decode(text.reader())

    fun decode(reader: Reader): StoredLists {
        val input = gson.newJsonReader(reader)
        val first = try { input.peek() }
        catch (e: java.io.EOFException) { throw IllegalArgumentException("Empty snapshot", e) }
        require(first != JsonToken.END_DOCUMENT) { "Empty snapshot" }
        val result = if (first == JsonToken.BEGIN_ARRAY) {
            StoredLists(0, input.lists()) // Original releases stored a bare array.
        } else {
            var version: Int? = null
            var lists: List<StoredList>? = null
            input.fields {
                when (it) {
                    "schemaVersion" -> {
                        version = input.integer()
                        require(version == VERSION) { "Unsupported word-list schema: $version" }
                    }
                    "lists" -> lists = input.lists()
                    else -> unknown()
                }
            }
            StoredLists(requireNotNull(version), requireNotNull(lists))
        }
        require(input.peek() == JsonToken.END_DOCUMENT)
        return result
    }

    private fun JsonReader.fields(field: (String) -> Unit) {
        beginObject()
        val seen = hashSetOf<String>()
        while (hasNext()) {
            val key = nextName()
            require(seen.add(key)) { "Duplicate JSON field: $key" }
            field(key)
        }
        endObject()
    }

    private fun JsonReader.lists(): List<StoredList> {
        val ids = hashSetOf<Int>()
        val progressIds = hashSetOf<String>()
        val result = mutableListOf<StoredList>()
        beginArray()
        while (hasNext()) {
            var id: Int? = null
            var name: String? = null
            var words: List<StoredWord>? = null
            var mode = "PILE"
            var sourceLang = "en"
            var targetLang = "ru"
            var progressId: String? = null
            fields {
                when (it) {
                    "id" -> id = integer()
                    "name" -> name = string()
                    "words" -> {
                        val cards = mutableListOf<StoredWord>()
                        beginArray()
                        while (hasNext()) cards.add(word())
                        endArray()
                        words = cards
                    }
                    "distributionMode" -> mode = optionalString() ?: "PILE"
                    "sourceLang" -> sourceLang = optionalString() ?: "en"
                    "targetLang" -> targetLang = optionalString() ?: "ru"
                    "progressId" -> progressId = string().also { require(validProgressId(it)) }
                    else -> unknown()
                }
            }
            val key = requireNotNull(id)
            require(key > 0 && key < Int.MAX_VALUE && ids.add(key)) { "Invalid or duplicate list ID" }
            require(mode in modes) { "Unknown distribution mode" }
            require(progressIds.add(progressId ?: key.toString())) { "Duplicate list progress ID" }
            result.add(StoredList(key, requireNotNull(name), requireNotNull(words), mode, sourceLang, targetLang, progressId))
        }
        endArray()
        return result
    }

    private fun JsonReader.word(): StoredWord {
        var english: String? = null
        var russian: String? = null
        var source: String? = null
        var translation: String? = null
        var transcription = ""
        var weight = WEIGHT_START
        // Fixed field set: track duplicates without allocating a HashSet per card.
        var seen = 0
        beginObject()
        while (hasNext()) {
            val key = nextName()
            val bit = when (key) {
                "english" -> 1
                "source" -> 2
                "russian" -> 4
                "translation" -> 8
                "transcription" -> 16
                "weight" -> 32
                else -> unknown()
            }
            require(seen and bit == 0) { "Duplicate JSON field: $key" }
            seen = seen or bit
            when (bit) {
                1 -> english = optionalString()
                2 -> source = optionalString()
                4 -> russian = optionalString()
                8 -> translation = optionalString()
                16 -> transcription = optionalString().orEmpty()
                32 -> if (peek() == JsonToken.NULL) nextNull() else {
                    require(peek() == JsonToken.NUMBER)
                    weight = nextDouble()
                    require(weight.isFinite())
                }
            }
        }
        endObject()
        fun alias(a: String?, b: String?): String {
            require(a == null || b == null || a == b) { "Conflicting word fields" }
            return requireNotNull(a ?: b)
        }
        // Keep legacy positive weights at load time; validate separately on external recovery.
        return StoredWord(alias(english, source), alias(russian, translation), transcription,
            if (weight > 0.0) weight else WEIGHT_START)
    }

    fun decodePortable(text: String): PortableWordList = parsePortable(text)

    fun encode(lists: List<StoredList>): String = java.io.StringWriter().let { out ->
        encode(lists, out)
        out.toString()
    }

    fun encode(lists: List<StoredList>, out: Writer) {
        val ids = hashSetOf<Int>()
        val progressIds = hashSetOf<String>()
        val json = gson.newJsonWriter(out)
        json.beginObject().name("schemaVersion").value(VERSION.toLong()).name("lists").beginArray()
        for (list in lists) {
            require(list.id > 0 && list.id < Int.MAX_VALUE && ids.add(list.id))
            require(list.distributionMode in modes)
            require(progressIds.add(list.progressId ?: list.id.toString()))
            require(list.progressId?.let(::validProgressId) != false)
            json.beginObject().name("id").value(list.id.toLong()).name("name").value(list.name)
                .name("words").beginArray()
            for (word in list.words) {
                require(word.weight.isFinite() && word.weight > 0.0)
                json.beginObject().name("english").value(word.english).name("russian").value(word.russian)
                    .name("transcription").value(word.transcription).name("weight").value(word.weight).endObject()
            }
            json.endArray().name("distributionMode").value(list.distributionMode)
                .name("sourceLang").value(list.sourceLang).name("targetLang").value(list.targetLang)
            list.progressId?.let { json.name("progressId").value(it) }
            json.endObject()
        }
        json.endArray().endObject()
    }

    private fun validProgressId(value: String): Boolean =
        (value.toIntOrNull()?.let { it > 0 && it < Int.MAX_VALUE && it.toString() == value } == true) ||
            runCatching { java.util.UUID.fromString(value).toString() == value }.getOrDefault(false)

    private fun JsonReader.optionalString(): String? =
        if (peek() == JsonToken.NULL) { nextNull(); null } else string()

    private fun JsonReader.string(): String {
        require(peek() == JsonToken.STRING)
        return nextString()
    }

    private fun JsonReader.integer(): Int {
        require(peek() == JsonToken.NUMBER)
        return requireNotNull(nextString().toIntOrNull())
    }

    private fun unknown(): Nothing = throw IllegalArgumentException("Unrecognized field; refusing to discard data")
}

/** Never writes a replacement for a file that failed to load, except on explicit recovery. */
internal class WordListStorage(
    private val file: File,
    private val replace: (File, File) -> Boolean = { from, to -> from.renameTo(to) }
) {
    private var loaded = false
    private var legacySource = false

    private fun read(file: File): StoredLists = file.inputStream().strictUtf8Reader().use { WordListCodec.decode(it) }

    /** null means first run; an empty list in an existing file is intentional. */
    fun load(): List<StoredList>? {
        loaded = false
        legacySource = false
        val snapshot = if (file.exists() || recoveryFiles().any { it.exists() }) read(file) else null
        loaded = true
        legacySource = snapshot?.schemaVersion == 0
        return snapshot?.lists
    }

    private val legacyBackup get() = File(file.parentFile, "${file.name}.legacy.bak")
    private val previousBackup get() = File(file.parentFile, "${file.name}.previous.bak")
    private val olderBackup get() = File(file.parentFile, "${file.name}.older.bak")
    private fun recoveryFiles() = sequenceOf(previousBackup, olderBackup, legacyBackup)

    fun latestBackup(olderOnly: Boolean = false): List<StoredList>? =
        (if (olderOnly) sequenceOf(olderBackup, legacyBackup) else recoveryFiles())
            .filter { it.isFile }.firstNotNullOfOrNull { backup ->
            runCatching { read(backup).lists }.getOrNull()
        }

    fun save(lists: List<StoredList>) {
        check(loaded) { "The lists were not loaded safely" }
        saveValidated(lists)
    }

    /** Live edits take precedence over the stale file; conflicting incoming lists remain separate. */
    fun restore(incoming: List<StoredList>, current: List<StoredList>? = null): List<StoredList> {
        val merged = mergeRestoredLists(
            current ?: if (loaded && file.isFile) read(file).lists else emptyList(), incoming
        )
        if (!loaded && file.exists()) {
            val archive = File(file.parentFile, "${file.name}.unreadable-${java.util.UUID.randomUUID()}.bak")
            copyAtomically(file, archive)
        }
        saveValidated(merged)
        loaded = true
        return merged
    }

    private fun saveValidated(lists: List<StoredList>) {
        stage(file) { output ->
            val writer = java.io.OutputStreamWriter(output, StandardCharsets.UTF_8.newEncoder()
                .onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)).buffered()
            WordListCodec.encode(lists, writer)
            // Finalize the encoder before syncing; keep the file handle open for fd.sync().
            writer.close()
        }.useStage { next ->
            if (loaded && file.isFile) {
                if (sameBytes(file, next)) return@useStage
                if (legacySource && !legacyBackup.exists()) copyAtomically(file, legacyBackup)
                if (!previousBackup.isFile || !sameBytes(previousBackup, file)) {
                    if (previousBackup.isFile) copyAtomically(previousBackup, olderBackup)
                    copyAtomically(file, previousBackup)
                }
            }
            commit(next, file)
            legacySource = false
        }
    }

    private fun copyAtomically(source: File, destination: File) {
        stage(destination) { output -> source.inputStream().use { it.copyTo(output) } }
            .useStage { commit(it, destination) }
    }

    private fun stage(destination: File, write: (java.io.OutputStream) -> Unit): File {
        val temp = File.createTempFile(destination.name, ".tmp", destination.parentFile)
        try {
            temp.outputStream().use { out ->
                write(object : java.io.FilterOutputStream(out) {
                    override fun write(b: ByteArray, off: Int, len: Int) = out.write(b, off, len)
                    override fun close() = flush()
                })
                out.fd.sync()
            }
            return temp
        } catch (e: Throwable) {
            temp.delete()
            throw e
        }
    }

    private inline fun File.useStage(action: (File) -> Unit) {
        try { action(this) } finally { delete() }
    }

    private fun commit(staged: File, destination: File) {
        if (!replace(staged, destination)) throw IOException("Could not replace ${destination.name}")
    }

    private fun sameBytes(a: File, b: File): Boolean {
        if (a.length() != b.length()) return false
        return a.inputStream().buffered().use { first ->
            b.inputStream().buffered().use { second ->
                val x = ByteArray(8192)
                val y = ByteArray(x.size)
                fun readChunk(input: InputStream, bytes: ByteArray): Int {
                    var count = 0
                    while (count < bytes.size) {
                        val n = input.read(bytes, count, bytes.size - count)
                        if (n < 0) break
                        count += n
                    }
                    return count
                }
                while (true) {
                    val count = readChunk(first, x)
                    if (count != readChunk(second, y) || (0 until count).any { x[it] != y[it] }) return false
                    if (count < x.size) break
                }
                true
            }
        }
    }
}

const val MAX_WORDS_PER_LIST = 20000

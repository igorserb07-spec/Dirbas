package io.github.Is.Dirbas

import com.google.gson.Strictness
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import com.google.gson.stream.JsonWriter
import io.github.Is.Dirbas.progress.DAILY_GOALS
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.io.OutputStreamWriter
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets
import java.security.DigestOutputStream
import java.security.MessageDigest

internal const val FULL_BACKUP_LIMIT = 32 * 1024 * 1024
internal class BackupSizeException : IOException("Backup exceeds size limit")

internal data class BackupInspection(
    val lists: List<StoredList>,
    val totalWords: Long,
    val oversizedLists: Int,
    val incompleteWords: Int,
    val missingLanguagePairs: Int,
    val adjustedWeights: Int
) {
    val needsCompatibilityConfirmation: Boolean
        get() = oversizedLists + incompleteWords + missingLanguagePairs + adjustedWeights != 0
}

/** Out-of-policy legacy cards are shown before importing, never silently removed. */
internal fun inspectBackup(lists: List<StoredList>): BackupInspection {
    var words = 0L
    var oversized = 0
    var incomplete = 0
    var languages = 0
    var weights = 0
    val prepared = lists.map { list ->
        words += list.words.size
        if (!dictionarySizeAllowed(list.words.size)) oversized++
        if (list.sourceLang.isBlank() || list.targetLang.isBlank()) languages++
        var needsWeightFix = false
        for (word in list.words) {
            if (!dictionaryWordAllowed(word.english, word.russian)) incomplete++
            if (word.weight !in WEIGHT_MIN..WEIGHT_MAX) {
                weights++
                needsWeightFix = true
            }
        }
        if (!needsWeightFix) list else list.copy(words = list.words.map {
            when {
                it.weight in WEIGHT_MIN..WEIGHT_MAX -> it
                it.weight.isFinite() -> it.copy(weight = it.weight.coerceIn(WEIGHT_MIN, WEIGHT_MAX))
                else -> it.copy(weight = WEIGHT_START)
            }
        })
    }
    return BackupInspection(prepared, words, oversized, incomplete, languages, weights)
}

internal fun readFullBackup(input: InputStream, limit: Int = FULL_BACKUP_LIMIT): BackupInspection =
    BoundedBackupInput(input, limit).strictUtf8Reader().use { inspectBackup(WordListCodec.decode(it).lists) }

/** Reject oversize snapshots before opening the destination; verify the provider's final bytes. */
internal fun writeFullBackup(
    snapshot: List<StoredList>,
    openOutput: () -> OutputStream?,
    openInput: () -> InputStream?,
    limit: Int = FULL_BACKUP_LIMIT
) = writeVerifiedBackup(openOutput, openInput, limit) { WordListCodec.encode(snapshot, it) }

internal data class CompleteBackup(val dictionaries: BackupInspection, val dailyGoal: Int, val history: String)

internal fun readCompleteBackup(input: InputStream, limit: Int = FULL_BACKUP_LIMIT): CompleteBackup =
    JsonReader(BoundedBackupInput(input, limit).strictUtf8Reader()).use { json ->
        json.strictness = Strictness.STRICT
        var schema: Int? = null
        var dictionaries: String? = null
        var goal: Int? = null
        var history: String? = null
        val seen = hashSetOf<String>()
        json.beginObject()
        while (json.hasNext()) {
            val field = json.nextName()
            require(seen.add(field))
            when (field) {
                "dirbasCompleteBackup" -> { require(json.peek() == JsonToken.NUMBER); schema = json.nextInt() }
                "dictionaries" -> { require(json.peek() == JsonToken.STRING); dictionaries = json.nextString() }
                "dailyGoal" -> { require(json.peek() == JsonToken.NUMBER); goal = json.nextInt() }
                "history" -> { require(json.peek() == JsonToken.STRING); history = json.nextString() }
                else -> throw IllegalArgumentException("Unknown complete backup field")
            }
        }
        json.endObject()
        require(json.peek() == JsonToken.END_DOCUMENT && schema == 1)
        val parsedGoal = requireNotNull(goal)
        require(parsedGoal in DAILY_GOALS)
        CompleteBackup(inspectBackup(WordListCodec.decode(requireNotNull(dictionaries)).lists),
            parsedGoal, requireNotNull(history))
    }

internal fun writeCompleteBackup(
    snapshot: List<StoredList>, dailyGoal: Int, history: String,
    openOutput: () -> OutputStream?, openInput: () -> InputStream?,
    limit: Int = FULL_BACKUP_LIMIT
) {
    require(dailyGoal in DAILY_GOALS)
    val dictionaries = StringBuilder()
    WordListCodec.encode(snapshot, object : java.io.Writer() {
        override fun write(chars: CharArray, offset: Int, count: Int) {
            if (count > limit - dictionaries.length) throw BackupSizeException()
            dictionaries.append(chars, offset, count)
        }
        override fun flush() = Unit
        override fun close() = Unit
    })
    val encodedDictionaries = dictionaries.toString()
    writeVerifiedBackup(openOutput, openInput, limit) { writer ->
        JsonWriter(writer).apply {
            strictness = Strictness.STRICT
            beginObject()
            name("dirbasCompleteBackup").value(1)
            name("dictionaries").value(encodedDictionaries)
            name("dailyGoal").value(dailyGoal)
            name("history").value(history)
            endObject()
            flush()
        }
    }
}

private fun writeVerifiedBackup(
    openOutput: () -> OutputStream?,
    openInput: () -> InputStream?,
    limit: Int,
    write: (java.io.Writer) -> Unit
) {
    var length = 0
    fun encode(out: OutputStream) {
        OutputStreamWriter(out, StandardCharsets.UTF_8.newEncoder()
            .onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT))
            .buffered().use(write)
    }
    encode(object : OutputStream() {
        override fun write(b: Int) { if (length >= limit) throw BackupSizeException(); length++ }
        override fun write(b: ByteArray, off: Int, len: Int) {
            if (len > limit - length) throw BackupSizeException()
            length += len
        }
    })
    val expected = MessageDigest.getInstance("SHA-256")
    encode(DigestOutputStream(openOutput() ?: throw IOException("Cannot write backup"), expected))
    val actual = MessageDigest.getInstance("SHA-256")
    val written = BoundedBackupInput(openInput() ?: throw IOException("Cannot read backup"), limit).use { input ->
        val buffer = ByteArray(8192)
        var size = 0
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            actual.update(buffer, 0, n)
            size += n
        }
        size
    }
    if (written != length || !expected.digest().contentEquals(actual.digest())) throw IOException("Backup verification failed")
}

private class BoundedBackupInput(input: InputStream, private val limit: Int) : FilterInputStream(input) {
    private var count = 0

    override fun read(): Int {
        val value = `in`.read()
        if (value >= 0 && count++ >= limit) throw BackupSizeException()
        return value
    }

    override fun read(b: ByteArray, off: Int, len: Int): Int {
        if (len == 0) return 0
        val n = `in`.read(b, off, minOf(len, limit - count + 1))
        if (n == 0) throw IOException("Backup stream made no progress")
        if (n > limit - count) throw BackupSizeException()
        if (n > 0) count += n
        return n
    }
}

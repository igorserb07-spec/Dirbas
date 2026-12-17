package io.github.Is.Dirbas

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
) {
    var length = 0
    fun encode(out: OutputStream) {
        OutputStreamWriter(out, StandardCharsets.UTF_8.newEncoder()
            .onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT))
            .buffered().use { WordListCodec.encode(snapshot, it) }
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

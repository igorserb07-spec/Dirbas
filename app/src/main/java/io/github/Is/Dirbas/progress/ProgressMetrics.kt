package io.github.Is.Dirbas.progress

import io.github.Is.Dirbas.Word
import io.github.Is.Dirbas.WordList
import java.security.MessageDigest
import java.util.TimeZone

internal const val DEFAULT_GOAL = 10
internal val DAILY_GOALS = listOf(5, 10, 15, 20, 30, 50)
internal enum class ProgressPeriod(val days: Int) { DAY(1), WEEK(7), MONTH(30) }

internal fun localDay(time: Long, zone: TimeZone = TimeZone.getDefault()): Long =
    Math.floorDiv(time + zone.getOffset(time), 86_400_000L)

internal fun goalStreak(days: Set<Long>, today: Long): Int {
    var day = if (today in days) today else today - 1
    while (day in days) day--
    return ((if (today in days) today else today - 1) - day).toInt()
}

internal fun accuracy(correct: Int, attempts: Int): Int? =
    if (attempts == 0) null else ((correct * 100L + attempts / 2) / attempts).toInt()

/** A transcription edit or reorder does not reset progress. Identical pairs in one list share it. */
internal fun cardKey(list: WordList, word: Word): String {
    val digest = MessageDigest.getInstance("SHA-256")
    for (field in listOf(list.progressId, list.sourceLang, list.targetLang, word.source, word.translation)) {
        digest.update((field.length.toString() + ":" + field).toByteArray(Charsets.UTF_8))
    }
    val hex = "0123456789abcdef"
    val bytes = digest.digest()
    return buildString(bytes.size * 2) {
        for (byte in bytes) {
            val value = byte.toInt() and 255
            append(hex[value ushr 4]); append(hex[value and 15])
        }
    }
}

internal data class Mastery(val consecutive: Int = 0, val session: String = "", val learnedDay: Long? = null) {
    fun record(exact: Boolean, sessionId: String, day: Long): Mastery {
        if (learnedDay != null) return this
        if (!exact) return Mastery()
        if (sessionId == session) return this
        val count = consecutive + 1
        return Mastery(count, sessionId, day.takeIf { count >= 3 })
    }
}

internal data class SessionLine(
    val started: Long, val dictation: Boolean, val planned: Int, val state: Int,
    val answered: Int, val exact: Int, val skipped: Int
)
internal data class Difficult(val label: String, val attempts: Int, val wrong: Int)
internal data class ProgressSnapshot(
    val attempts: Int, val exact: Int, val typos: Int, val wrong: Int,
    val cards: Int, val learned: Int, val todayCards: Int, val streak: Int,
    val dictations: Int, val spelling: Int, val translations: Int,
    val difficult: List<Difficult>, val history: List<SessionLine>,
    val sessionsStarted: Int, val sessionsFinished: Int, val dictationsStarted: Int,
    val importErrors: Int
)

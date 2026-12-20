package io.github.Is.Dirbas

import androidx.compose.runtime.*
import java.util.UUID

/** Keep only indices in saved state, including for duplicate cards. */
internal class TrainingRound private constructor(
    private val order: IntArray,
    index: Int,
    turn: Int,
    reverse: Boolean,
    english: String,
    translation: String,
    result: AnswerStatus?,
    grade: DictationGrade?,
    deadline: Long,
    val id: String = UUID.randomUUID().toString(),
    private val counts: IntArray = IntArray(4),
    val startedAt: Long = System.currentTimeMillis(),
    private val review: MutableList<Int> = mutableListOf()
) {
    val planned get() = order.size
    val reviewIndices get() = review.toList()
    private fun markReview() { if (planned > 0 && review.size < 10) review.add(index) }
    val exact get() = counts[0]
    val typos get() = counts[1]
    val wrong get() = counts[2]
    val skipped get() = counts[3]
    val unvisited get() = (planned - exact - typos - wrong - skipped).coerceAtLeast(0)

    fun endEarly() { index = -1; clear() }

    var index by mutableIntStateOf(index)
        private set
    var turn by mutableIntStateOf(turn)
        private set
    var reverse by mutableStateOf(reverse)
        private set
    var english by mutableStateOf(english)
    var translation by mutableStateOf(translation)
    var result by mutableStateOf(result)
        private set
    var grade by mutableStateOf(grade)
        private set
    var deadline by mutableLongStateOf(deadline)
        private set

    fun submit(token: Int, status: AnswerStatus, dictation: DictationGrade?, now: Long): Boolean {
        if (token != turn || result != null || index < 0) return false
        counts[when (status) { AnswerStatus.CORRECT -> 0; AnswerStatus.TYPO -> 1; AnswerStatus.WRONG -> 2 }]++
        if (status != AnswerStatus.CORRECT) markReview()
        grade = dictation
        result = status
        deadline = status.autoAdvancePause()?.let { now + it } ?: 0L
        return true
    }

    fun remainingAutoAdvanceMillis(now: Long): Long? =
        result?.autoAdvancePause()?.let { pause -> (deadline - now).coerceIn(0L, pause) }

    private fun AnswerStatus.autoAdvancePause(): Long? = when (this) {
        AnswerStatus.CORRECT -> 400L
        AnswerStatus.TYPO -> 1_000L
        AnswerStatus.WRONG -> null
    }

    private fun clear() {
        english = ""
        translation = ""
        result = null
        grade = null
        deadline = 0L
    }

    fun swap(token: Int): Boolean {
        if (turn != token || result != null) return false
        reverse = !reverse
        clear()
        return true
    }

    fun advance(token: Int, list: WordList) {
        if (turn != token || index < 0) return
        if (result == null) { counts[3]++; markReview() }
        val previous = index
        turn++
        index = if (order.isEmpty()) pickNextIndex(list.words, list.distributionMode, previous)
            else order.getOrNull(turn) ?: -1
        clear()
    }

    fun save(): List<Any> = listOf(order, index, turn, reverse, english, translation,
        result?.name.orEmpty(), grade?.spelling?.name.orEmpty(), grade?.translation?.name.orEmpty(), deadline, id, counts.copyOf(), startedAt, review.toIntArray())

    companion object {

        fun start(list: WordList, reverse: Boolean): TrainingRound {
            val order = if (list.distributionMode == DistributionMode.ONE_TIME)
                list.words.indices.shuffled().toIntArray() else intArrayOf()
            val first = order.firstOrNull() ?: pickNextIndex(list.words, list.distributionMode)
            return TrainingRound(order, first, 0, reverse,
                "", "", null, null, 0)
        }

        fun restore(data: List<Any>): TrainingRound {
            fun status(i: Int) = (data[i] as String).takeIf { it.isNotEmpty() }?.let(AnswerStatus::valueOf)
            return TrainingRound(data[0] as IntArray, data[1] as Int, data[2] as Int,
                data[3] as Boolean, data[4] as String, data[5] as String, status(6),
                status(7)?.let { DictationGrade(it, requireNotNull(status(8))) }, data[9] as Long,
                (data.getOrNull(10) as? String) ?: UUID.randomUUID().toString(),
                (data.getOrNull(11) as? IntArray) ?: IntArray(4),
                (data.getOrNull(12) as? Long) ?: System.currentTimeMillis(),
                (data.getOrNull(13) as? IntArray)?.toMutableList() ?: mutableListOf())
        }


    }
}

// A queue is meaningful only for the same ordered set of prompts. Weight updates are safe.
internal fun WordList.trainingKey(dictation: Boolean): String {
    var hash = 17L
    for (word in words) {
        hash = hash * 31 + word.source.hashCode()
        hash = hash * 31 + word.translation.hashCode()
        hash = hash * 31 + word.transcription.orEmpty().hashCode()
    }
    return "$progressId/$sourceLang/$targetLang/$distributionMode/$dictation/${words.size}/$hash"
}

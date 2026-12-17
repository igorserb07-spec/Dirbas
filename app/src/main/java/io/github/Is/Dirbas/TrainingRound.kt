package io.github.Is.Dirbas

import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable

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
    deadline: Long
) {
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
        val previous = list.words[index]
        turn++
        index = if (order.isEmpty()) pick(list, previous) else order.getOrNull(turn) ?: -1
        clear()
    }

    fun save(): List<Any> = listOf(order, index, turn, reverse, english, translation,
        result?.name.orEmpty(), grade?.spelling?.name.orEmpty(), grade?.translation?.name.orEmpty(), deadline)

    companion object {
        private fun pick(list: WordList, previous: Word?): Int {
            val word = pickNextWord(list, previous)
            return list.words.indexOfFirst { it === word }
        }

        fun start(list: WordList, reverse: Boolean): TrainingRound {
            val order = if (list.distributionMode == DistributionMode.ONE_TIME)
                list.words.indices.shuffled().toIntArray() else intArrayOf()
            return TrainingRound(order, order.firstOrNull() ?: pick(list, null), 0, reverse,
                "", "", null, null, 0)
        }

        fun restore(data: List<Any>): TrainingRound {
            fun status(i: Int) = (data[i] as String).takeIf { it.isNotEmpty() }?.let(AnswerStatus::valueOf)
            return TrainingRound(data[0] as IntArray, data[1] as Int, data[2] as Int,
                data[3] as Boolean, data[4] as String, data[5] as String, status(6),
                status(7)?.let { DictationGrade(it, requireNotNull(status(8))) }, data[9] as Long)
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
    return "$id/$sourceLang/$targetLang/$distributionMode/$dictation/${words.size}/$hash"
}

@Composable
internal fun rememberTraining(list: WordList?, dictation: Boolean): MutableState<TrainingRound?> {
    val key = remember(list, list?.words?.toList(), list?.distributionMode, dictation) {
        list?.trainingKey(dictation)
    }
    // Inputs invalidate a live session. Check the saved key separately after process recreation.
    val saver = listSaver<MutableState<TrainingRound?>, Any>(
        save = { state -> state.value?.let { listOf(key.orEmpty()) + it.save() }.orEmpty() },
        restore = { data ->
            if (key == null || data.firstOrNull() != key) null
            else mutableStateOf<TrainingRound?>(TrainingRound.restore(data.drop(1)))
        }
    )
    return rememberSaveable(key, saver = saver) { mutableStateOf<TrainingRound?>(null) }
}

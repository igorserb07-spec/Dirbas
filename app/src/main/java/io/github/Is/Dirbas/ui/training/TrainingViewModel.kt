package io.github.Is.Dirbas.ui.training

import io.github.Is.Dirbas.*

import android.os.Bundle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel

internal class TrainingViewModel(
    private val repository: ListRepository,
    state: SavedStateHandle
) : ViewModel() {
    private var boundKey by mutableStateOf<String?>(null)
    private var round by mutableStateOf<TrainingRound?>(null)
    private var restored = state.remove<Bundle>(STATE)

    init {
        state.setSavedStateProvider(STATE) {
            Bundle().apply {
                putString("key", boundKey)
                round?.let { putSerializable("round", ArrayList(it.save())) }
            }
        }
    }

    fun current(key: String?): TrainingRound? = if (key == boundKey) round else null

    fun bind(key: String?) {
        if (key == boundKey) return
        val old = restored
        restored = null
        boundKey = key
        @Suppress("DEPRECATION", "UNCHECKED_CAST")
        round = if (key != null && old?.getString("key") == key) {
            runCatching { TrainingRound.restore(old.getSerializable("round") as List<Any>) }.getOrNull()
        } else null
    }

    fun start(key: String, list: WordList, reverse: Boolean) {
        bind(key)
        round = TrainingRound.start(list, reverse)
    }

    fun finish() { round = null }

    private companion object { const val STATE = "training_round" }

    fun submit(
        session: TrainingRound,
        turn: Int,
        reverse: Boolean,
        word: Word,
        expected: String,
        dictation: Pair<String, String>?,
        now: Long
    ): Boolean {
        if (session.result != null || session.turn != turn || session.reverse != reverse) return false
        val grade = dictation?.let {
            gradeDictation(session.english, session.translation, it.first, it.second)
        }
        val result = grade?.overall ?: gradeAnswer(session.translation, expected)
        if (!session.submit(turn, result, grade, now)) return false
        repository.answer(word, result != AnswerStatus.WRONG)
        return true
    }
}
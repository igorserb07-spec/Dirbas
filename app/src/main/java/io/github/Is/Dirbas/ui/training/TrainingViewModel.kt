package io.github.Is.Dirbas.ui.training

import io.github.Is.Dirbas.*
import io.github.Is.Dirbas.progress.ProgressStore
import io.github.Is.Dirbas.progress.cardKey

import android.os.Bundle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel

internal class TrainingViewModel(
    private val repository: ListRepository,
    state: SavedStateHandle,
    private val progress: ProgressStore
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
        round?.let { progress.stop(it.id, completed = false) }
        val old = restored
        restored = null
        boundKey = key
        @Suppress("DEPRECATION", "UNCHECKED_CAST")
        round = if (key != null && old?.getString("key") == key) {
            runCatching { TrainingRound.restore(old.getSerializable("round") as List<Any>) }.getOrNull()
        } else null
    }

    fun start(key: String, list: WordList, reverse: Boolean, dictation: Boolean) {
        bind(key)
        round = TrainingRound.start(list, reverse).also { register(it, dictation) }
    }

    private fun register(session: TrainingRound, dictation: Boolean) =
        progress.start(session.id, dictation, session.planned, session.startedAt)

    fun finish() {
        val session = round ?: return
        if (session.index < 0) { round = null; return }
        progress.stop(session.id, completed = session.planned == 0 || session.unvisited == 0)
        if (session.planned == 0) round = null else session.endEarly()
    }

    fun advance(session: TrainingRound, turn: Int, list: WordList, dictation: Boolean) {
        if (round !== session || session.turn != turn) return
        val word = list.words.getOrNull(session.index) ?: return
        if (session.result == null) {
            register(session, dictation)
            progress.record(session.id, turn, cardKey(list, word), word.source.take(140), null, null, System.currentTimeMillis())
        }
        session.advance(turn, list)
        if (session.index < 0) progress.stop(session.id, completed = true)
    }

    private companion object { const val STATE = "training_round" }

    fun submit(
        session: TrainingRound,
        turn: Int,
        reverse: Boolean,
        list: WordList,
        word: Word,
        expected: String,
        dictation: Pair<String, String>?,
        now: Long
    ): Boolean {
        if (round !== session || session.result != null || session.turn != turn || session.reverse != reverse) return false
        val grade = dictation?.let {
            gradeDictation(session.english, session.translation, it.first, it.second)
        }
        val result = grade?.overall ?: gradeAnswer(session.translation, expected)
        if (!session.submit(turn, result, grade, now)) return false
        repository.answer(word, result != AnswerStatus.WRONG)
        register(session, dictation != null)
        progress.record(session.id, turn, cardKey(list, word), word.source.take(140), result, grade, System.currentTimeMillis())
        return true
    }
}
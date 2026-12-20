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
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.launch

internal class TrainingViewModel(
    private val repository: ListRepository,
    state: SavedStateHandle,
    private val progress: ProgressStore
) : ViewModel() {
    var savingProgress by mutableStateOf(false)
        private set
    val progressWriteError = progress.hasWriteError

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
        if (savingProgress) return
        val session = round ?: return
        if (session.index < 0) { round = null; return }
        savingProgress = true
        viewModelScope.launch {
            try {
                progress.stop(session.id, completed = session.planned == 0 || session.unvisited == 0).await()
                if (round === session) {
                    if (session.planned == 0) round = null else session.endEarly()
                }
            } finally { savingProgress = false }
        }
    }

    fun advance(session: TrainingRound, turn: Int, list: WordList, dictation: Boolean) {
        if (savingProgress || round !== session || session.turn != turn) return
        val word = list.words.getOrNull(session.index) ?: return
        val isLast = session.planned > 0 && turn == session.planned - 1
        if (session.result != null && !isLast) {
            session.advance(turn, list)
            return
        }
        val time = System.currentTimeMillis()
        savingProgress = true
        viewModelScope.launch {
            try {
                if (session.result == null && register(session, dictation).await() && round === session) {
                    progress.record(session.id, turn, cardKey(list, word), word.source.take(140), null, null, time, list.progressId).await()
                }
                if (isLast && round === session) progress.stop(session.id, completed = true).await()
                if (round === session && session.turn == turn) session.advance(turn, list)
            } finally { savingProgress = false }
        }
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
        if (savingProgress || round !== session || session.result != null || session.turn != turn || session.reverse != reverse) return false
        val grade = dictation?.let {
            gradeDictation(session.english, session.translation, it.first, it.second)
        }
        val result = grade?.overall ?: gradeAnswer(session.translation, expected)
        val time = System.currentTimeMillis()
        savingProgress = true
        viewModelScope.launch {
            try {
                if (register(session, dictation != null).await() && round === session) {
                    progress.record(session.id, turn, cardKey(list, word), word.source.take(140), result, grade, time, list.progressId).await()
                }
                if (round === session && session.reverse == reverse &&
                    list.words.getOrNull(session.index) === word &&
                    session.submit(turn, result, grade, maxOf(now, System.currentTimeMillis()))
                ) {
                    repository.answer(word, result != AnswerStatus.WRONG)
                }
            } finally { savingProgress = false }
        }
        return true
    }
}
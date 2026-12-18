package io.github.Is.Dirbas

import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.lifecycle.ViewModel

internal class ListsViewModel(private val repository: ListRepository) : ViewModel(), ListRepository by repository {
    private var selectionList: WordList? = null
    private var selectionState = WordSelection()
    var pendingUndo by mutableStateOf<DeletedWords?>(null)
        private set

    fun selectionFor(list: WordList): WordSelection {
        if (selectionList !== list) {
            selectionList = list
            selectionState = WordSelection()
        }
        return selectionState
    }

    fun deleteWithUndo(list: WordList, selection: Set<Word>): Boolean {
        val deleted = repository.deleteWords(list, selection) ?: return false
        pendingUndo = deleted
        return true
    }

    fun finishUndo(deleted: DeletedWords, restore: Boolean): Boolean {
        if (pendingUndo !== deleted) return true
        pendingUndo = null
        return !restore || repository.restoreWords(deleted)
    }

    fun create(name: String, source: String, target: String) {
        repository.add(WordList(repository.nextId(), name.trim(), sourceLang = source, targetLang = target))
    }

    fun importList(imported: PortableWordList, fallbackName: String): WordList {
        val list = WordList(
            id = repository.nextId(),
            name = imported.name.ifBlank { fallbackName },
            words = mutableStateListOf<Word>().apply {
                addAll(imported.words.map { Word(it.source, it.translation, it.transcription.orEmpty(), WEIGHT_START) })
            },
            sourceLang = imported.sourceLang,
            targetLang = imported.targetLang
        )
        repository.add(list)
        return list
    }
}

internal class WordSelection {
    private val picked = mutableStateMapOf<Word, Unit>()
    var active by mutableStateOf(false)
        private set
    val count get() = picked.size
    fun selected(word: Word) = word in picked
    fun snapshot(): Set<Word> = picked.keys.toSet()

    fun begin(word: Word? = null) {
        active = true
        if (word != null) picked[word] = Unit
    }

    fun toggle(word: Word) {
        if (word in picked) picked.remove(word) else picked[word] = Unit
    }

    fun selectAll(visible: List<Word>) {
        Snapshot.withMutableSnapshot { visible.forEach { picked[it] = Unit } }
    }

    fun clear() {
        picked.clear()
        active = false
    }
}

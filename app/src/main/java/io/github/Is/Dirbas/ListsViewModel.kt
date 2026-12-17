package io.github.Is.Dirbas

import androidx.compose.runtime.mutableStateListOf
import androidx.lifecycle.ViewModel

internal class ListsViewModel(private val repository: ListRepository) : ViewModel(), ListRepository by repository {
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

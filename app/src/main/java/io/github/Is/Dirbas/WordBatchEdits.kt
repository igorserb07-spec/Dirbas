package io.github.Is.Dirbas

internal fun matchingWordIndices(words: List<Word>, query: String): List<Int> {
    val term = query.trim()
    return if (term.isEmpty()) words.indices.toList() else words.indices.filter { index ->
        val word = words[index]
        word.source.contains(term, ignoreCase = true) || word.translation.contains(term, ignoreCase = true)
    }
}

internal fun sameLanguages(source: WordList, target: WordList): Boolean =
    source.sourceLang.equals(target.sourceLang, ignoreCase = true) &&
        source.targetLang.equals(target.targetLang, ignoreCase = true)

internal enum class TransferFailure { EMPTY, STALE, LANGUAGE, CAPACITY, NAME }
internal data class WordTransfer(val count: Int = 0, val destination: WordList? = null, val failure: TransferFailure? = null)

internal data class DeletedWords(val list: WordList, val before: List<Word>, val removed: Set<Word>) {
    fun recover(current: List<Word>): List<Word>? {
        val present = current.toHashSet()
        val missing = removed - present
        if (missing.isEmpty() || missing.size > MAX_WORDS_PER_LIST - current.size) return null
        // Find surviving anchors even if the user inserted or edited other cards after deleting.
        val beforeAnchor = HashMap<Word?, MutableList<Word>>()
        var anchor: Word? = null
        for (i in before.indices.reversed()) {
            val word = before[i]
            if (word in present) anchor = word
            else if (word in missing) beforeAnchor.getOrPut(anchor) { mutableListOf() }.add(word)
        }
        return buildList(current.size + missing.size) {
            for (word in current) {
                beforeAnchor[word]?.let { addAll(it.asReversed()) }
                add(word)
            }
            beforeAnchor[null]?.let { addAll(it.asReversed()) }
        }
    }
}

internal fun deleteWordBatch(list: WordList, selection: Set<Word>): DeletedWords? {
    if (selection.isEmpty()) return null
    val before = list.words.toList()
    val removed = before.filterTo(linkedSetOf()) { it in selection }
    if (removed.size != selection.size) return null
    val remaining = before.filterNot { it in removed }
    list.words.clear()
    list.words.addAll(remaining)
    return DeletedWords(list, before, removed)
}

internal fun transferWordBatch(source: WordList, target: WordList, selection: Set<Word>, copy: Boolean): WordTransfer {
    if (source === target || source.id == target.id) return WordTransfer(failure = TransferFailure.STALE)
    if (!sameLanguages(source, target)) return WordTransfer(failure = TransferFailure.LANGUAGE)
    if (selection.isEmpty()) return WordTransfer(failure = TransferFailure.EMPTY)
    if (selection.size > MAX_WORDS_PER_LIST - target.words.size) return WordTransfer(failure = TransferFailure.CAPACITY)
    val existing = source.words.toList()
    val picked = existing.filter { it in selection }
    if (picked.size != selection.size) return WordTransfer(failure = TransferFailure.STALE)
    if (copy) {
        target.words.addAll(picked.map { it.copy(weight = WEIGHT_START) })
    } else {
        val remaining = existing.filterNot { it in selection }
        target.words.addAll(picked)
        source.words.clear()
        source.words.addAll(remaining)
    }
    return WordTransfer(picked.size, target)
}

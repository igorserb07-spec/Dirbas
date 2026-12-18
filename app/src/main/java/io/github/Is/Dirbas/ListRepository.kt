package io.github.Is.Dirbas

internal interface ListRepository {
    val lists: List<WordList>
    fun getById(id: Int): WordList?
    fun nextId(): Int
    fun add(list: WordList)
    fun remove(list: WordList)
    fun rename(list: WordList, name: String)
    fun mode(list: WordList, mode: DistributionMode)
    fun reset(list: WordList)
    fun answer(word: Word, correct: Boolean)
    fun insert(list: WordList, word: Word)
    fun edit(list: WordList, word: Word, replacement: Word?)
    fun deleteWords(list: WordList, selection: Set<Word>): DeletedWords?
    fun restoreWords(deleted: DeletedWords): Boolean
    fun transferWords(source: WordList, selection: Set<Word>, target: WordList? = null,
                      newListName: String? = null, copy: Boolean): WordTransfer
    fun flush()
}
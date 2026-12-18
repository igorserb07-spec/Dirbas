package io.github.Is.Dirbas

import androidx.compose.runtime.mutableStateListOf
import org.junit.Assert.*
import org.junit.Test

class WordBatchEditsTest {
    private fun list(id: Int, vararg words: Word, lang: String = "en") =
        WordList(id, "Test " + id, mutableStateListOf(*words), sourceLang = lang)

    @Test fun searchIsCaseInsensitiveInBothFieldsAndDoesNotMatchTranscription() {
        val words = listOf(Word("Apple", "Яблоко"), Word("house", "ДОМ", "ябло"), Word("home", "домой"))
        assertEquals(listOf(0), matchingWordIndices(words, "  APP  "))
        assertEquals(listOf(0), matchingWordIndices(words, "ябло"))
        assertEquals(listOf(1, 2), matchingWordIndices(words, "Дом"))
        assertEquals(listOf(0, 1, 2), matchingWordIndices(words, " "))
        assertTrue(matchingWordIndices(words, "missing").isEmpty())
    }

    @Test fun selectingFilteredDuplicatesKeepsEachCardSeparate() {
        val a = Word("apple", "яблоко")
        val b = a.copy()
        val c = Word("banana", "банан")
        val selection = WordSelection()
        selection.begin(c)
        selection.selectAll(listOf(a, b))
        selection.toggle(a)
        assertTrue(selection.active)
        assertEquals(setOf(b, c), selection.snapshot())
        selection.clear()
        assertFalse(selection.active)
        assertEquals(0, selection.count)
    }

    @Test fun moveKeepsOrderFieldsAndWeightsEvenWithIdenticalCards() {
        val a = Word("lead", "вести", "liːd", 3.4)
        val duplicate = a.copy()
        val b = Word("cat", "кот", "kæt", 2.2)
        val existing = Word("dog", "пёс")
        val origin = list(1, a, duplicate, b)
        val destination = list(2, existing)
        val result = transferWordBatch(origin, destination, setOf(b, duplicate), copy = false)
        assertNull(result.failure)
        assertEquals(2, result.count)
        assertEquals(listOf(a), origin.words.toList())
        assertEquals(listOf(existing, duplicate, b), destination.words.toList())
        assertEquals(3.4, destination.words[1].weight, 0.0)
    }

    @Test fun copyKeepsOriginalAndCreatesAnIndependentTrainingCard() {
        val a = Word("cat", "кот", "kæt", 3.6)
        val origin = list(1, a)
        val destination = list(2)
        assertNull(transferWordBatch(origin, destination, setOf(a), copy = true).failure)
        val copied = destination.words.single()
        assertNotSame(a, copied)
        assertEquals(a.source, copied.source)
        assertEquals(a.translation, copied.translation)
        assertEquals(a.transcription, copied.transcription)
        assertEquals(WEIGHT_START, copied.weight, 0.0)
        assertSame(a, origin.words.single())
        assertEquals(3.6, a.weight, 0.0)
    }

    @Test fun languageMismatchStaleSelectionAndCapacityCannotPartiallyMove() {
        val a = Word("a", "а")
        val b = Word("b", "б")
        val stale = Word("c", "в")
        val origin = list(1, a, b)
        val differentLanguage = list(2, lang = "de")
        val full = list(3).apply { words.addAll(List(MAX_WORDS_PER_LIST - 1) { Word("x", "y") }) }
        val empty = list(4)
        assertEquals(TransferFailure.LANGUAGE, transferWordBatch(origin, differentLanguage, setOf(a), copy = false).failure)
        assertEquals(TransferFailure.CAPACITY, transferWordBatch(origin, full, setOf(a, b), copy = false).failure)
        assertEquals(TransferFailure.STALE, transferWordBatch(origin, empty, setOf(a, stale), copy = false).failure)
        assertEquals(TransferFailure.STALE, transferWordBatch(origin, origin, setOf(a), copy = true).failure)
        assertEquals(listOf(a, b), origin.words.toList())
        assertEquals(MAX_WORDS_PER_LIST - 1, full.words.size)
        assertTrue(empty.words.isEmpty())
        assertTrue(differentLanguage.words.isEmpty())
    }

    @Test fun undoRestoresOriginalOrderAndWeightsWithoutDiscardingNewWords() {
        val a = Word("a", "а", weight = 3.2)
        val b = Word("b", "б")
        val c = Word("c", "в")
        val d = Word("d", "г")
        val new = Word("e", "д")
        val origin = list(1, a, b, c, d)
        val undo = deleteWordBatch(origin, setOf(a, c, d))!!
        assertEquals(listOf(b), origin.words.toList())
        origin.words.add(0, new)
        val restored = undo.recover(origin.words.toList())!!
        assertEquals(listOf(new, a, b, c, d), restored)
        assertSame(a, restored[1])
        assertEquals(3.2, restored[1].weight, 0.0)
    }

    @Test fun staleDeletionDoesNothingAndDoubleUndoDoesNotDuplicate() {
        val a = Word("a", "а")
        val b = a.copy()
        val origin = list(1, a)
        assertNull(deleteWordBatch(origin, setOf(a, b)))
        assertSame(a, origin.words.single())
        val undo = deleteWordBatch(origin, setOf(a))!!
        val recovered = undo.recover(origin.words.toList())!!
        assertEquals(listOf(a), recovered)
        assertNull(undo.recover(recovered))
        assertNull(undo.recover(List(MAX_WORDS_PER_LIST) { b }))
    }
}

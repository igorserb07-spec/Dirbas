package io.github.Is.Dirbas

import androidx.compose.runtime.mutableStateListOf
import org.junit.Assert.*
import org.junit.Test

class ListsViewModelTest {
    @Test fun creationUsesRepositoryIdAndKeepsLanguagePair() {
        val repository = MemoryLists()
        val model = ListsViewModel(repository)
        model.create("  Words  ", "de", "ru")
        val list = repository.lists.single()
        assertEquals(42, list.id)
        assertEquals("Words", list.name)
        assertEquals("de", list.sourceLang)
        assertEquals("ru", list.targetLang)
        assertTrue(list.words.isEmpty())
    }

    @Test fun importRetainsCardOrderAndFillsMissingTranscription() {
        val repository = MemoryLists()
        val model = ListsViewModel(repository)
        val list = model.importList(
            PortableWordList("", listOf(PortableWord("eau", "вода", null), PortableWord("vin", "вино", "vɛ̃")), "fr"),
            "Импорт"
        )
        assertSame(list, repository.lists.single())
        assertEquals("Импорт", list.name)
        assertEquals(listOf("eau", "vin"), list.words.map { it.source })
        assertEquals(listOf("", "vɛ̃"), list.words.map { it.transcription })
        assertTrue(list.words.all { it.weight == WEIGHT_START })
        assertEquals("fr", list.sourceLang)
    }

    private class MemoryLists : ListRepository by WordListRepository {
        override val lists = mutableStateListOf<WordList>()
        override fun nextId() = 42
        override fun add(list: WordList) { lists.add(list) }
    }
}

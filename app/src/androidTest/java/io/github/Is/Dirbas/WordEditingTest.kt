package io.github.Is.Dirbas

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import io.github.Is.Dirbas.ui.lists.ListsTabScreen
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class WordEditingTest {
    @get:Rule val compose = createComposeRule()

    @Test fun singleDeleteDoesNotPromptAndBulkDeleteConfirmsThenAllowsUndo() {
        val a = Word("apple", "яблоко")
        val b = Word("tree", "дерево")
        val c = Word("house", "дом")
        val list = WordList(1, "Тестовый словарь", mutableStateListOf(a, b, c))
        val repository = object : ListRepository by WordListRepository {
            override val lists = listOf(list)
            override fun getById(id: Int) = list.takeIf { it.id == id }
            override fun flush() {}
            override fun deleteWords(list: WordList, selection: Set<Word>) = deleteWordBatch(list, selection)
            override fun restoreWords(deleted: DeletedWords): Boolean {
                val restored = deleted.recover(list.words.toList()) ?: return false
                list.words.clear()
                list.words.addAll(restored)
                return true
            }
        }
        val model = ListsViewModel(repository)
        compose.setContent { MaterialTheme { ListsTabScreen(model, null, {}, {}) } }
        compose.onNodeWithText("Тестовый словарь").performClick()
        compose.onAllNodesWithContentDescription("Удалить").onFirst().performClick()
        compose.onNodeWithText("Удалить выбранные карточки", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Отменить").performClick()
        compose.runOnIdle { assertEquals(listOf(a, b, c), list.words.toList()) }

        compose.onNodeWithText("apple", substring = true).performTouchInput { longClick() }
        compose.onNodeWithText("tree", substring = true).performClick()
        compose.onNodeWithText("Выбрано: 2").assertExists()
        compose.onNodeWithText("Действия").performClick()
        compose.onNodeWithText("Удалить", substring = false).performClick()
        compose.onNodeWithText("Удалить выбранные карточки (2)?").assertExists()
        compose.runOnIdle { assertEquals(listOf(a, b, c), list.words.toList()) }
        compose.onNodeWithText("Удалить", substring = false).performClick()
        compose.runOnIdle { assertEquals(listOf(c), list.words.toList()) }
        compose.onNodeWithText("Отменить").performClick()
        compose.runOnIdle { assertEquals(listOf(a, b, c), list.words.toList()) }
    }
}

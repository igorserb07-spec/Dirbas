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

    @Test fun cardDialogsAndUnsavedDraftSurviveStateRestoration() {
        val list = WordList(1, "Test list", mutableStateListOf(Word("apple", "apple translation")))
        val repository = object : ListRepository by WordListRepository {
            override val lists = listOf(list)
            override fun flush() {}
        }
        val model = ListsViewModel(repository)
        val context = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
        val restoration = androidx.compose.ui.test.junit4.StateRestorationTester(compose)
        restoration.setContent {
            MaterialTheme { io.github.Is.Dirbas.ui.lists.WordDetailScreen(model, list, {}, {}) }
        }
        compose.onNodeWithText("apple translation", substring = true).performClick()
        compose.onNode(hasSetTextAction() and hasText("apple translation")).performTextReplacement("updated translation")
        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithText(context.getString(R.string.word_edit)).assertIsDisplayed()
        compose.onNode(hasSetTextAction() and hasText("updated translation")).assertExists()
        compose.onNodeWithText(context.getString(R.string.common_cancel)).performClick()

        compose.onNodeWithContentDescription(context.getString(R.string.word_add)).performClick()
        compose.onNode(hasSetTextAction() and hasText(context.getString(R.string.word_source_label))).performTextInput("pear")
        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithText(context.getString(R.string.word_new)).assertIsDisplayed()
        compose.onNode(hasSetTextAction() and hasText("pear")).assertExists()
    }

    @Test fun searchStartsCollapsedAndAddDoesNotCoverListActions() {
        val list = WordList(1, "Compact list", mutableStateListOf(Word("apple", "яблоко"), Word("tree", "дерево")))
        val repository = object : ListRepository by WordListRepository {
            override val lists = listOf(list)
            override fun flush() {}
        }
        val model = ListsViewModel(repository)
        val context = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
        compose.setContent { MaterialTheme { io.github.Is.Dirbas.ui.lists.WordDetailScreen(model, list, {}, {}) } }

        val searchBox = compose.onNodeWithText(context.getString(R.string.batch_search_hint))
        searchBox.assertDoesNotExist()
        val add = compose.onNodeWithContentDescription(context.getString(R.string.word_add)).assertIsDisplayed()
        val export = compose.onNodeWithText(context.getString(R.string.list_export)).assertIsDisplayed()
        val delete = compose.onNodeWithText(context.getString(R.string.list_delete)).assertIsDisplayed()
        val addBottom = add.fetchSemanticsNode().boundsInRoot.bottom
        org.junit.Assert.assertTrue(addBottom <= export.fetchSemanticsNode().boundsInRoot.top)
        org.junit.Assert.assertTrue(addBottom <= delete.fetchSemanticsNode().boundsInRoot.top)
        delete.performTouchInput { click() }
        compose.onNodeWithText(context.getString(R.string.list_delete_title)).assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.common_cancel)).performClick()
        add.performTouchInput { click() }
        compose.onNodeWithText(context.getString(R.string.word_new)).assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.common_cancel)).performClick()

        compose.onNodeWithContentDescription(context.getString(R.string.batch_search)).performClick()
        searchBox.assertIsDisplayed()
        compose.onNode(hasSetTextAction() and isFocused()).performTextInput("яблоко")
        val resultCount = context.getString(R.string.batch_matches, 1, 2)
        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onAllNodesWithText(resultCount).fetchSemanticsNodes().size == 1
        }
        compose.onNodeWithText("apple", substring = true).assertIsDisplayed()
        compose.onNodeWithText("tree", substring = true).assertDoesNotExist()
        compose.onNodeWithContentDescription(context.getString(R.string.batch_search_close)).performClick()
        searchBox.assertDoesNotExist()
        compose.onNodeWithText("tree", substring = true).assertIsDisplayed()
        compose.onNodeWithText("tree", substring = true).performTouchInput { longClick() }
        compose.onNodeWithText(context.getString(R.string.batch_selected, 1)).assertIsDisplayed()
    }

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

package io.github.Is.Dirbas

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import io.github.Is.Dirbas.ui.lists.ListsOverview
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class ListsOverviewTest {
    @get:Rule val compose = createComposeRule()

    @Test fun trainingCheckboxWrenchAndListBodyHaveSeparateActions() {
        val list = WordList(15, "Test dictionary", mutableStateListOf())
        val memory = object : ListRepository by WordListRepository {
            override val lists = listOf(list)
        }
        val model = ListsViewModel(memory)
        val selected = androidx.compose.runtime.mutableStateOf<Int?>(null)
        val opened = mutableListOf<Int>()
        val configured = mutableListOf<Int>()
        val context = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
        compose.setContent {
            MaterialTheme {
                ListsOverview(model, selected.value, { selected.value = it },
                    { opened.add(it) }, { configured.add(it) }, {})
            }
        }

        val checkbox = compose.onNodeWithContentDescription(context.getString(R.string.list_training_checkbox, list.name))
        val wrench = compose.onNodeWithContentDescription(context.getString(R.string.distribution_title))
        checkbox.assertIsOff().performClick()
        checkbox.assertIsOn()
        compose.runOnIdle {
            assertEquals(list.id, selected.value)
            assertTrue(opened.isEmpty())
            assertTrue(configured.isEmpty())
        }
        wrench.performClick()
        compose.onNodeWithText(list.name).performClick()
        checkbox.assertIsOn().performClick()
        checkbox.assertIsOff()
        compose.runOnIdle {
            assertEquals(null, selected.value)
            assertEquals(listOf(list.id), configured)
            assertEquals(listOf(list.id), opened)
        }
    }

    @Test fun createButtonStaysAtBottomRightAndCreatesEmptyList() {
        val memory = object : ListRepository by WordListRepository {
            override val lists = mutableStateListOf<WordList>()
            override fun nextId() = 15
            override fun add(list: WordList) { lists.add(list) }
        }
        val model = ListsViewModel(memory)
        compose.setContent {
            MaterialTheme { ListsOverview(model, null, {}, {}, {}, {}) }
        }
        val plus = compose.onNodeWithContentDescription("Создать список").assertIsDisplayed()
        val root = compose.onRoot().fetchSemanticsNode().boundsInRoot
        val button = plus.fetchSemanticsNode().boundsInRoot
        assertTrue(button.center.x > root.center.x)
        assertTrue(button.center.y > root.center.y)
        plus.performClick()
        compose.onNode(hasSetTextAction()).performTextInput("Новый словарь")
        compose.onNodeWithText("Создать", substring = false).performClick()
        compose.onNodeWithText("Новый словарь").assertIsDisplayed()
        compose.runOnIdle { assertEquals(0, memory.lists.single().words.size) }
    }
}

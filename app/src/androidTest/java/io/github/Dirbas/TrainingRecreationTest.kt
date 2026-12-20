package io.github.Is.Dirbas

import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class TrainingRecreationTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun restoreInputGradeAndCompletionThroughActivity() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        compose.waitUntil(10000) { !WordListRepository.busy }
        val list = WordList(WordListRepository.nextId(), "Synthetic",
            mutableStateListOf(Word("water", "вода")), DistributionMode.ONE_TIME)
        val before = runBlocking { AppSettings.observe(context).first() }
        try {
            compose.runOnIdle { WordListRepository.add(list) }
            runBlocking {
                AppSettings.set(context, AppSettings.selectedListId, list.id)
                AppSettings.set(context, AppSettings.reverseMode, false)
                AppSettings.set(context, AppSettings.audioDictation, false)
            }
            fun recreate() {
                compose.activityRule.scenario.recreate()
                compose.waitForIdle()
            }
            recreate()
            compose.waitUntil(10000) { compose.onAllNodesWithText("Начать тренировку").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText("Начать тренировку").performScrollTo().performClick()
            compose.onNode(hasSetTextAction()).performTextInput("wrong")
            recreate()
            compose.onNodeWithText("wrong").assertExists()
            compose.onNodeWithText("Проверить").performScrollTo().performClick()
            compose.waitUntil(10_000) { compose.onAllNodesWithText("Правильный ответ: вода").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText("Правильный ответ: вода").assertExists()
            recreate()
            compose.onNodeWithText("Правильный ответ: вода").assertExists()
            compose.onNodeWithText("Проверить").assertIsNotEnabled()
            compose.runOnIdle { assertEquals(1.4, list.words.single().weight, 0.001) }
            compose.onNodeWithText("Следующее слово").performScrollTo().performClick()
            compose.waitUntil(10_000) { compose.onAllNodesWithText("Тренировка завершена!").fetchSemanticsNodes().isNotEmpty() }
            recreate()
            compose.onNodeWithText("Тренировка завершена!").assertExists()
        } finally {
            runBlocking {
                AppSettings.set(context, AppSettings.selectedListId, before.selectedListId)
                AppSettings.set(context, AppSettings.reverseMode, before.reverseMode)
                AppSettings.set(context, AppSettings.audioDictation, before.audioDictation)
            }
            compose.runOnIdle { WordListRepository.remove(list) }
        }
    }
}

package io.github.Is.Dirbas

import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class TrainingRecreationTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun restoreInputGradeAndCompletionThroughActivity() {
        compose.waitUntil(10000) { !WordListRepository.busy }
        val list = WordList(WordListRepository.nextId(), "Synthetic",
            mutableStateListOf(Word("water", "вода")), DistributionMode.ONE_TIME)
        val oldId = AppSettings.selectedListId
        val oldReverse = AppSettings.reverseMode
        val oldAudio = AppSettings.audioDictation
        try {
            compose.runOnIdle {
                WordListRepository.add(list)
                AppSettings.selectedListId = list.id
                AppSettings.reverseMode = false
                AppSettings.audioDictation = false
            }
            fun recreate() {
                compose.activityRule.scenario.recreate()
                compose.waitForIdle()
            }
            recreate()
            compose.onNodeWithText("Начать тренировку").performScrollTo().performClick()
            compose.onNode(hasSetTextAction()).performTextInput("wrong")
            recreate()
            compose.onNodeWithText("wrong").assertExists()
            compose.onNodeWithText("Проверить").performScrollTo().performClick()
            compose.onNodeWithText("Правильный ответ: вода").assertExists()
            recreate()
            compose.onNodeWithText("Правильный ответ: вода").assertExists()
            compose.onNodeWithText("Проверить").assertIsNotEnabled()
            compose.runOnIdle { assertEquals(1.4, list.words.single().weight, 0.001) }
            compose.onNodeWithText("Следующее слово").performScrollTo().performClick()
            recreate()
            compose.onNodeWithText("Тренировка завершена!").assertExists()
        } finally {
            compose.runOnIdle {
                AppSettings.selectedListId = oldId
                AppSettings.reverseMode = oldReverse
                AppSettings.audioDictation = oldAudio
                WordListRepository.remove(list)
            }
        }
    }
}

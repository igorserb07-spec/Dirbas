package io.github.Is.Dirbas

import io.github.Is.Dirbas.ui.lists.ProbabilitySettingsScreen
import io.github.Is.Dirbas.ui.training.StartTrainingScreen
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class TrainingSettingsTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun distributionSettingsCanReachResetOnSmallScreen() {
        val word = Word("orange", "апельсин", weight = 3.0)
        val list = WordList(1, "Тест", mutableStateListOf(word), DistributionMode.ADAPTIVE)
        compose.setContent {
            MaterialTheme {
                Box(Modifier.size(280.dp, 200.dp)) {
                    ProbabilitySettingsScreen(list = list, onBack = {})
                }
            }
        }
        val reset = compose.onNodeWithText("Сбросить все веса")
        reset.assertIsNotDisplayed()
        reset.performScrollTo().assertIsDisplayed()
    }

    @Test
    fun enablingDictationDoesNotChangeDistribution() {
        val list = WordList(1, "Тест", mutableStateListOf(Word("orange", "апельсин")), DistributionMode.ADAPTIVE)
        compose.setContent {
            var dictation by remember { mutableStateOf(false) }
            MaterialTheme {
                StartTrainingScreen(list, "de-DE", if (dictation) remember { DeviceSpeech() } else null, { dictation = it }, {})
            }
        }
        compose.onNodeWithContentDescription("Аудиодиктант").assertIsOff().performClick().assertIsOn()
        compose.runOnIdle { assertEquals(DistributionMode.ADAPTIVE, list.distributionMode) }
    }
}

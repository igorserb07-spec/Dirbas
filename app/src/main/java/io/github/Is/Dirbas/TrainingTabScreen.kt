package io.github.Is.Dirbas

import androidx.activity.compose.BackHandler
import android.os.SystemClock
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

@Composable
internal fun TrainingTabScreen(
    training: MutableState<TrainingRound?>,
    selectedListId: Int?,
    autoAdvance: Boolean,
    audioDictation: Boolean,
    onAudioDictationChange: (Boolean) -> Unit,
    reverseMode: Boolean,
    onReverseModeChange: (Boolean) -> Unit
) {
    val list = selectedListId?.let(WordListRepository::getById)
    if (list == null) {
        Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            Text("Сначала выберите список во вкладке «Списки»", textAlign = TextAlign.Center)
        }
        return
    }

    val session = training.value
    val dictationSource = dictationUsesSource(list.sourceLang, list.targetLang)
    val dictationLanguage = if (dictationSource) list.sourceLang else list.targetLang
    val dictationSpeech = if (audioDictation) rememberDeviceSpeech(offlineOnly = true, languageTag = dictationLanguage) else null
    if (session != null) {
        TrainingProcess(list, autoAdvance, dictationSource, dictationSpeech, session, onReverseModeChange) {
            training.value = null
        }
    } else {
        StartTrainingScreen(
            list = list,
            dictationLanguage = dictationLanguage,
            dictationSpeech = dictationSpeech,
            onAudioDictationChange = onAudioDictationChange,
            onStart = { training.value = TrainingRound.start(list, reverseMode) }
        )
    }
}

@Composable
internal fun StartTrainingScreen(
    list: WordList,
    dictationLanguage: String,
    dictationSpeech: DeviceSpeech?,
    onAudioDictationChange: (Boolean) -> Unit,
    onStart: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically)
    ) {
        Text(list.name, style = MaterialTheme.typography.headlineLarge, textAlign = TextAlign.Center)
        Text("Слов в списке: ${list.words.size}")

        Card(Modifier.fillMaxWidth()) {
            Row(
                Modifier.fillMaxWidth().padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Аудиодиктант", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Прослушайте слово, запишите его и введите перевод. " +
                            "Язык озвучки: ${speechLanguageName(dictationLanguage)}.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                Switch(
                    checked = dictationSpeech != null,
                    onCheckedChange = onAudioDictationChange,
                    modifier = Modifier.semantics { contentDescription = "Аудиодиктант" }
                )
            }
        }

        if (dictationSpeech != null && !dictationSpeech.ready) {
            Text(dictationSpeech.error ?: "Проверяем, установлен ли офлайн-голос…",
                color = if (dictationSpeech.error != null) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Button(
            onClick = onStart,
            enabled = list.words.isNotEmpty() && (dictationSpeech == null || dictationSpeech.ready),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Начать тренировку")
        }

        if (list.words.isEmpty()) {
            Text("Список пуст. Добавьте слова во вкладке «Списки».", textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun TrainingProcess(
    list: WordList,
    autoAdvance: Boolean,
    dictationSource: Boolean,
    dictationSpeech: DeviceSpeech?,
    session: TrainingRound,
    onReverseModeChange: (Boolean) -> Unit,
    onStop: () -> Unit
) {
    BackHandler(onBack = onStop)

    val reverseMode = session.reverse
    val round = session.turn
    val englishInput = session.english
    val translationInput = session.translation
    val answerStatus = session.result
    fun goNext() = session.advance(round, list)

    val audioDictation = dictationSpeech != null
    val speech = dictationSpeech ?: rememberDeviceSpeech(
        offlineOnly = false,
        languageTag = if (reverseMode) list.targetLang else list.sourceLang
    )
    val word = list.words.getOrNull(session.index)
    if (word == null) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically)
        ) {
            Text("Тренировка завершена!", style = MaterialTheme.typography.headlineMedium)
            Text("Вы прошли все слова в этом списке.")
            Button(onClick = onStop, modifier = Modifier.fillMaxWidth()) { Text("Вернуться") }
        }
        return
    }
    val spokenWord = if (dictationSource) word.source else word.translation
    val translation = if (dictationSource) word.translation else word.source
    val graded = answerStatus != null

    LaunchedEffect(round, speech.ready) {
        if (audioDictation && speech.ready) speech.speak(spokenWord)
    }

    LaunchedEffect(round, answerStatus, autoAdvance) {
        if (!autoAdvance) return@LaunchedEffect
        val remaining = session.remainingAutoAdvanceMillis(SystemClock.elapsedRealtime()) ?: return@LaunchedEffect
        delay(remaining)
        goNext()
    }

    val expected = if (reverseMode && !audioDictation) word.source else word.translation
    val scroll = rememberScrollState()
    val keyboardVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    val focus = LocalFocusManager.current

    Column(
        modifier = Modifier.fillMaxSize().imePadding().verticalScroll(scroll).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp, if (keyboardVisible) Alignment.Top else Alignment.CenterVertically)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(list.name, modifier = Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
            if (!audioDictation) {
                IconButton(enabled = !graded, onClick = { if (session.swap(round)) onReverseModeChange(session.reverse) }) {
                    Icon(Icons.Default.SwapHoriz, contentDescription = "Сменить направление")
                }
            }
        }

        if (audioDictation) {
            Text("Аудиодиктант", style = MaterialTheme.typography.headlineMedium)
            if (speech.ready) {
                OutlinedButton(onClick = { speech.speak(spokenWord) }) {
                    Icon(Icons.Default.VolumeUp, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Прослушать слово")
                }
            } else if (speech.error == null) {
                Text("Подготовка озвучки…")
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = if (reverseMode) word.translation else word.source,
                    modifier = Modifier.weight(1f, fill = false),
                    style = MaterialTheme.typography.headlineLarge,
                    textAlign = TextAlign.Center
                )
                IconButton(enabled = speech.ready, onClick = { speech.speak(if (reverseMode) word.translation else word.source) }) {
                    Icon(Icons.Default.VolumeUp, contentDescription = "Озвучить")
                }
            }
            if (!reverseMode && !word.transcription.isNullOrBlank()) {
                Text("[${word.transcription}]", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        speech.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }

        val inputEnabled = !graded && (!audioDictation || (speech.ready && speech.error == null))
        if (audioDictation) {
            OutlinedTextField(
                value = englishInput,
                onValueChange = { if (session.result == null && session.turn == round) session.english = it },
                enabled = graded || inputEnabled,
                readOnly = graded,
                label = { Text("Слово на слух") },
                modifier = Modifier.fillMaxWidth(),
                keyboardOptions = dictationKeyboard,
                singleLine = true
            )
        }
        OutlinedTextField(
            value = translationInput,
            onValueChange = { if (session.result == null && session.turn == round && session.reverse == reverseMode) session.translation = it },
            enabled = graded || inputEnabled,
            readOnly = graded,
            label = { Text(if (reverseMode && !audioDictation) "Слово (оригинал)" else "Перевод") },
            modifier = Modifier.fillMaxWidth(),
            keyboardOptions = if (audioDictation) dictationKeyboard else KeyboardOptions.Default,
            singleLine = true
        )

        Button(
            onClick = {
                if (session.result == null && session.turn == round && session.reverse == reverseMode) {
                    val grade = if (audioDictation) {
                        gradeDictation(session.english, session.translation, spokenWord, translation)
                    } else null
                    val status = grade?.overall ?: gradeAnswer(session.translation, expected)
                    if (session.submit(round, status, grade, SystemClock.elapsedRealtime())) {
                        focus.clearFocus()
                        WordListRepository.answer(word, status != AnswerStatus.WRONG)
                    }
                }
            },
            enabled = inputEnabled && translationInput.isNotBlank() &&
                (!audioDictation || englishInput.isNotBlank()),
            modifier = Modifier.fillMaxWidth()
        ) { Text("Проверить") }

        val grade = session.grade
        if (audioDictation && grade != null) {
            DictationFeedback("Слово на слух", grade.spelling, spokenWord)
            DictationFeedback("Перевод", grade.translation, translation)
        } else {
            answerStatus?.let { AnswerFeedbackPanel(status = it, expected = expected) }
        }

        OutlinedButton(
            onClick = { goNext() },
            enabled = !audioDictation || speech.ready,
            modifier = Modifier.fillMaxWidth()
        ) { Text("Следующее слово") }

        TextButton(onClick = onStop) { Text("Завершить тренировку") }
    }
}

@Composable
private fun DictationFeedback(label: String, status: AnswerStatus, expected: String) {
    AnswerFeedbackPanel(status = status, expected = expected, label = label)
}

@Composable
private fun AnswerFeedbackPanel(status: AnswerStatus, expected: String, label: String? = null) {
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val (background, foreground) = when (status) {
        AnswerStatus.CORRECT -> if (dark) Color(0xFF173623) to Color(0xFF9DE6AB)
            else Color(0xFFDDF6E3) to Color(0xFF174B26)
        AnswerStatus.TYPO -> if (dark) Color(0xFF3B2F13) to Color(0xFFFFDA85)
            else Color(0xFFFFEBC0) to Color(0xFF5C3C00)
        AnswerStatus.WRONG -> MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
    }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = background,
        contentColor = foreground
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
            if (label != null) Text(label, style = MaterialTheme.typography.labelLarge)
            Text(answerFeedback(status, expected), style = MaterialTheme.typography.bodyLarge)
        }
    }
}

private val dictationKeyboard = KeyboardOptions(
    capitalization = KeyboardCapitalization.None,
    autoCorrectEnabled = false
)

private fun answerFeedback(status: AnswerStatus, expected: String): String = when (status) {
    AnswerStatus.CORRECT -> "Правильно!"
    AnswerStatus.TYPO -> "Опечатка, но засчитано ($expected)."
    AnswerStatus.WRONG -> "Правильный ответ: $expected"
}

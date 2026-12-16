package io.github.Is.Dirbas

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.saveable.rememberSaveable
import android.os.SystemClock
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

@Composable
fun TrainingTabScreen(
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

    var isTraining by rememberSaveable(list.id, audioDictation) { mutableStateOf(false) }
    val useDictation = audioDictation && englishIsSource(list.sourceLang, list.targetLang) != null
    if (isTraining) {
        TrainingProcess(list, autoAdvance, useDictation, reverseMode, onReverseModeChange) {
            isTraining = false
        }
    } else {
        StartTrainingScreen(
            list = list,
            audioDictation = audioDictation,
            onAudioDictationChange = onAudioDictationChange,
            onStart = { isTraining = true }
        )
    }
}

@Composable
internal fun StartTrainingScreen(
    list: WordList,
    audioDictation: Boolean,
    onAudioDictationChange: (Boolean) -> Unit,
    onStart: () -> Unit
) {
    val supportsDictation = englishIsSource(list.sourceLang, list.targetLang) != null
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
                        if (supportsDictation) {
                            "Прослушайте слово, напишите его по-английски и введите перевод. " +
                                "Распределение слов не меняется."
                        } else "Для аудиодиктанта в списке должен быть английский язык.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                Switch(
                    checked = audioDictation && supportsDictation,
                    enabled = supportsDictation,
                    onCheckedChange = onAudioDictationChange,
                    modifier = Modifier.semantics { contentDescription = "Аудиодиктант" }
                )
            }
        }

        Button(
            onClick = onStart,
            enabled = list.words.isNotEmpty(),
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
    audioDictation: Boolean,
    initialReverse: Boolean,
    onReverseModeChange: (Boolean) -> Unit,
    onStop: () -> Unit
) {
    BackHandler(onBack = onStop)

    val session = rememberSaveable(list.id, audioDictation, saver = TrainingRound.saver) {
        TrainingRound.start(list, initialReverse)
    }
    val reverseMode = session.reverse
    val round = session.turn
    val englishInput = session.english
    val translationInput = session.translation
    val answerStatus = session.result
    fun goNext() = session.advance(round, list)

    val englishOnSource = englishIsSource(list.sourceLang, list.targetLang) != false
    val speech = rememberEnglishSpeech(
        offlineOnly = audioDictation,
        languageTag = if (audioDictation) "en" else if (reverseMode) list.targetLang else list.sourceLang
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
    val english = if (englishOnSource) word.source else word.translation
    val translation = if (englishOnSource) word.translation else word.source
    val graded = answerStatus != null

    LaunchedEffect(round, speech.ready) {
        if (audioDictation && speech.ready) speech.speak(english)
    }

    LaunchedEffect(round, answerStatus, autoAdvance) {
        if (!autoAdvance) return@LaunchedEffect
        if (answerStatus != AnswerStatus.CORRECT && answerStatus != AnswerStatus.TYPO) return@LaunchedEffect
        delay((session.deadline - SystemClock.elapsedRealtime()).coerceIn(0L, 800L))
        goNext()
    }

    val expected = if (reverseMode && !audioDictation) word.source else word.translation
    val scroll = rememberScrollState()

    Column(
        modifier = Modifier.fillMaxSize().imePadding().verticalScroll(scroll).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically)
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
                OutlinedButton(onClick = { speech.speak(english) }) {
                    Icon(Icons.Default.VolumeUp, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Прослушать слово")
                }
            } else if (speech.error == null) {
                Text("Подготовка английской озвучки…")
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = if (reverseMode) word.translation else word.source,
                    modifier = Modifier.weight(1f, fill = false),
                    style = MaterialTheme.typography.headlineLarge,
                    textAlign = TextAlign.Center
                )
                if (!reverseMode) {
                    IconButton(enabled = speech.ready, onClick = { speech.speak(word.source) }) {
                        Icon(Icons.Default.VolumeUp, contentDescription = "Озвучить")
                    }
                }
            }
            if (!reverseMode && !word.transcription.isNullOrBlank()) {
                Text("[${word.transcription}]", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        if (audioDictation || !reverseMode) {
            speech.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }

        val inputEnabled = !graded && (!audioDictation || (speech.ready && speech.error == null))
        if (audioDictation) {
            OutlinedTextField(
                value = englishInput,
                onValueChange = { if (session.result == null && session.turn == round) session.english = it },
                enabled = inputEnabled,
                label = { Text("Английское слово") },
                modifier = Modifier.fillMaxWidth(),
                keyboardOptions = dictationKeyboard,
                singleLine = true
            )
        }
        OutlinedTextField(
            value = translationInput,
            onValueChange = { if (session.result == null && session.turn == round && session.reverse == reverseMode) session.translation = it },
            enabled = inputEnabled,
            label = { Text(if (reverseMode && !audioDictation) "Слово (оригинал)" else "Перевод") },
            modifier = Modifier.fillMaxWidth(),
            keyboardOptions = if (audioDictation) dictationKeyboard else KeyboardOptions.Default,
            singleLine = true
        )

        Button(
            onClick = {
                if (session.result == null && session.turn == round && session.reverse == reverseMode) {
                    val grade = if (audioDictation) {
                        gradeDictation(session.english, session.translation, english, translation)
                    } else null
                    val status = grade?.overall ?: gradeAnswer(session.translation, expected)
                    if (session.submit(round, status, grade, SystemClock.elapsedRealtime())) {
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
            Text("Английское слово: ${answerFeedback(grade.spelling, english)}")
            Text("Перевод: ${answerFeedback(grade.translation, translation)}")
        } else {
            answerStatus?.let { Text(answerFeedback(it, expected)) }
        }

        OutlinedButton(
            onClick = { goNext() },
            enabled = !audioDictation || speech.ready,
            modifier = Modifier.fillMaxWidth()
        ) { Text("Следующее слово") }

        TextButton(onClick = onStop) { Text("Завершить тренировку") }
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

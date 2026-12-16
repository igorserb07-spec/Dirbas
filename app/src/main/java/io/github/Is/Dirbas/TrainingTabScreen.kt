package io.github.Is.Dirbas

import androidx.activity.compose.BackHandler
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

    var isTraining by remember(list.id, audioDictation) { mutableStateOf(false) }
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
    reverseMode: Boolean,
    onReverseModeChange: (Boolean) -> Unit,
    onStop: () -> Unit
) {
    BackHandler(onBack = onStop)

    val englishOnSource = englishIsSource(list.sourceLang, list.targetLang) != false
    val speech = rememberEnglishSpeech(
        offlineOnly = audioDictation,
        languageTag = if (audioDictation) "en" else if (reverseMode) list.targetLang else list.sourceLang
    )
    val oneTime = list.distributionMode == DistributionMode.ONE_TIME
    val queue = remember {
        if (oneTime) ArrayDeque(list.words.shuffled()) else ArrayDeque<Word>()
    }
    var currentWord by remember {
        mutableStateOf(if (oneTime) queue.removeFirstOrNull() else pickNextWord(list, null))
    }
    // Даже в списке из одного слова новый раунд повторно запускает озвучку.
    var round by remember { mutableIntStateOf(0) }
    var englishInput by remember(round, reverseMode) { mutableStateOf("") }
    var translationInput by remember(round, reverseMode) { mutableStateOf("") }
    var answerStatus by remember(round, reverseMode) { mutableStateOf<AnswerStatus?>(null) }
    var dictationGrade by remember(round) { mutableStateOf<DictationGrade?>(null) }

    fun goNext() {
        currentWord = if (oneTime) queue.removeFirstOrNull() else pickNextWord(list, currentWord)
        round++
    }

    val word = currentWord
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
        val pause = when (answerStatus) {
            AnswerStatus.CORRECT -> 400L
            AnswerStatus.TYPO -> 800L
            else -> return@LaunchedEffect
        }
        delay(pause)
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
                IconButton(enabled = !graded, onClick = { onReverseModeChange(!reverseMode) }) {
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
                onValueChange = { englishInput = it },
                enabled = inputEnabled,
                label = { Text("Английское слово") },
                modifier = Modifier.fillMaxWidth(),
                keyboardOptions = dictationKeyboard,
                singleLine = true
            )
        }
        OutlinedTextField(
            value = translationInput,
            onValueChange = { translationInput = it },
            enabled = inputEnabled,
            label = { Text(if (reverseMode && !audioDictation) "Слово (оригинал)" else "Перевод") },
            modifier = Modifier.fillMaxWidth(),
            keyboardOptions = if (audioDictation) dictationKeyboard else KeyboardOptions.Default,
            singleLine = true
        )

        Button(
            onClick = {
                if (answerStatus == null) {
                    val status = if (audioDictation) {
                        val grade = gradeDictation(englishInput, translationInput, english, translation)
                        dictationGrade = grade
                        grade.overall
                    } else {
                        gradeAnswer(translationInput, expected)
                    }
                    adjustWeightOnAnswer(word, status != AnswerStatus.WRONG)
                    WordListRepository.save()
                    answerStatus = status
                }
            },
            enabled = inputEnabled && translationInput.isNotBlank() &&
                (!audioDictation || englishInput.isNotBlank()),
            modifier = Modifier.fillMaxWidth()
        ) { Text("Проверить") }

        val grade = dictationGrade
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

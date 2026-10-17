package io.github.Is.Dirbas

import android.speech.tts.TextToSpeech
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.activity.compose.BackHandler
import androidx.compose.ui.text.style.TextAlign
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.abs
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue

enum class AnswerStatus { CORRECT, TYPO, WRONG }
/**
 * Экран вкладки «Тренировка».
 *
 * Выступает в роли «диспетчера» между двумя состояниями:
 *  - приглашение начать тренировку ([StartTrainingScreen]);
 *  - сам процесс тренировки ([TrainingProcess]).
 *
 * Если список не выбран ([selectedListId] == null) или по id ничего не найдено -
 * показываем заглушку с подсказкой и выходим из composable.
 *
 * ## State hoisting
 * Флаг `isTraining` живёт здесь, а не внутри дочерних экранов. Это позволяет
 * `TrainingProcess` сообщить наверх о завершении через `onStop`, а `App` -
 * не хранить это временное состояние вовсе.
 *
 * `remember(list.id)` - ключ привязан к id списка: при смене списка флаг
 * сбрасывается, и пользователь снова видит экран приглашения, а не
 * «застрявший» процесс старого списка.
 *
 * @param selectedListId id активного списка; null - список не выбран.
 * @param autoAdvance    настройка автоперехода к следующему слову.
 */
@Composable
fun TrainingTabScreen(selectedListId: Int?, autoAdvance: Boolean,
                      reverseMode: Boolean, onReverseModeChange: (Boolean) -> Unit) {
    // Безопасный доступ к репозиторию: если id == null, `let` не выполнится,
    // и `list` останется null — попадём в ветку заглушки ниже.
    val list = selectedListId?.let { WordListRepository.getById(it) }

    // Ранний выход (early return) для «пустого» состояния.
    // В Compose это допустимо: composable-функция может просто не
    // породить UI в этой ветке.
    if (list == null) {
        Box(
            modifier = Modifier.fillMaxSize().padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "Сначала выберите список во вкладке «Списки»",
                textAlign = TextAlign.Center,
                fontSize = 18.sp
            )
        }
        return
    }

    // Локальный UI-флаг «идёт ли тренировка прямо сейчас».
    // Ключ remember(list.id) гарантирует сброс при переключении списка.
    var isTraining by remember(list.id) { mutableStateOf(false) }

    if (isTraining) {
        TrainingProcess(
            list = list,
            autoAdvance = autoAdvance,
            reverseMode = reverseMode,
            onReverseModeChange = onReverseModeChange,
            // onStop - событие, поднимающееся наверх (unidirectional data flow).
            onStop = { isTraining = false }
        )
    } else {
        StartTrainingScreen(list = list, onStart = { isTraining = true })
    }
}

@Composable
fun rememberTextToSpeech(): TextToSpeech? {
    val context = LocalContext.current
    var tts by remember { mutableStateOf<TextToSpeech?>(null) }

    // DisposableEffect нужен, чтобы освободить ресурсы движка,
    // когда экран закрывается
    DisposableEffect(Unit) {
        var newTts: TextToSpeech? = null
        newTts = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) {
                // 3. Используем безопасный вызов ?.
                // К моменту выполнения этого колбэка newTts уже будет создан
                newTts?.language = Locale.US
                tts = newTts
            }
        }
        onDispose {
            // 4. Безопасно освобождаем ресурсы
            newTts?.stop()
            newTts?.shutdown()
        }
    }
    return tts
}

/**
 * Стартовый экран тренировки: показывает имя списка, количество слов
 * и кнопку запуска.
 *
 * Полностью stateless: получает [list] и колбэк [onStart].
 * Не знает, кто и как запускает тренировку - это ответственность вызывающего.
 *
 * @param list    список, по которому будет идти тренировка.
 * @param onStart вызывается при нажатии «Начать тренировку».
 */
@Composable
fun StartTrainingScreen(list: WordList, onStart: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text("Готовы тренироваться?", fontSize = 16.sp)
        Spacer(Modifier.height(8.dp))
        Text(
            text = list.name,
            fontSize = 32.sp,
            style = MaterialTheme.typography.headlineLarge
        )
        Spacer(Modifier.height(8.dp))
        Text("Слов в списке: ${list.words.size}", fontSize = 14.sp)

        Spacer(Modifier.height(32.dp))

        // Кнопка блокируется, если тренировать нечего.
        // Это лучше, чем просто показать сообщение — пользователь сразу
        // видит, что действие недоступно.
        Button(
            onClick = onStart,
            enabled = list.words.isNotEmpty(),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Начать тренировку", fontSize = 18.sp)
        }

        // Пояснение, почему кнопка неактивна. Показываем только когда
        // действительно нечего тренировать — не засоряем UI.
        if (list.words.isEmpty()) {
            Spacer(Modifier.height(12.dp))
            Text(
                "Список пуст. Добавьте слова во вкладке «Списки».",
                fontSize = 13.sp,
                textAlign = TextAlign.Center
            )
        }
    }
}

/**
 * Основной экран тренировки: показывает слово, поле ввода и кнопку проверки.
 *
 * ## Управление состоянием
 *
 * Все игровые состояния - локальные `remember`-значения, потому что нужны
 * только на время сессии:
 *  - [currentWord  - текущее слово (или null, если список пуст);
 *  - [userInput    - то, что ввёл пользователь;
 *  - [resultText   - текст обратной связи («Правильно» / «Правильный ответ: …»);
 *  - [answerGiven  - защита от повторного начисления веса за один и тот же ответ;
 *  - [correctStreak - счётчик правильных подряд; используется как триггер
 *    для [LaunchedEffect] автоперехода.
 *
 * ## BackHandler
 * Перехватываем системную кнопку «Назад», чтобы она завершала тренировку,
 * а не выходила из Activity (иначе пользователь терял бы прогресс сессии).
 *
 * @param list        список слов для тренировки.
 * @param autoAdvance если true - после правильного ответа автоматически
 *                    переходим к следующему слову.
 * @param onStop      вызывается при завершении тренировки (кнопка или «Назад»).
 */
@Composable
fun TrainingProcess(
    list: WordList,
    autoAdvance: Boolean,
    reverseMode: Boolean,
    onReverseModeChange: (Boolean) -> Unit,
    onStop: () -> Unit
) {
    // Системный «Назад» внутри экрана тренировки = «Завершить».
    BackHandler { onStop() }

    val tts = rememberTextToSpeech()
    // pickNextWord(list, null) - первичный выбор без «предыдущего» слова.
    var currentWord by remember { mutableStateOf(pickNextWord(list, null)) }
    var userInput by remember { mutableStateOf("") }
    var resultText by remember { mutableStateOf("") }
    // Защита от многократного начисления веса: одна проверка - одна запись.
    var answerGiven by remember { mutableStateOf(false) }
    var answerTrigger by remember { mutableStateOf(0) }
    var lastAnswerStatus by remember { mutableStateOf<AnswerStatus?>(null) }

    /**
     * Единая точка перехода к следующему слову.
     *
     * Раньше логика дублировалась бы в кнопке «Следующее слово» и в
     * автопереходе - теперь изменение поведения делается в одном месте.
     */
    fun goNext() {
        currentWord = pickNextWord(list, currentWord)
        userInput = ""
        resultText = ""
        answerGiven = false
        lastAnswerStatus = null // сбрасываем статус при переходе
    }

    // Автопереход: срабатывает при каждом увеличении correctStreak.
    // Проверяем autoAdvance внутри эффекта, а не снаружи, чтобы
    // изменение настройки на лету подхватывалось корректно.
    // Задержка 400 мс - чтобы пользователь успел увидеть «✅ Правильно!».
    LaunchedEffect(answerTrigger) {
        // Если ответ был неправильным (WRONG) или автопереход выключен — ничего не делаем.
        // Пользователь сам нажмет "Следующее слово", когда прочитает ошибку.
        if (autoAdvance && (lastAnswerStatus == AnswerStatus.CORRECT || lastAnswerStatus == AnswerStatus.TYPO)) {

            // Для правильного ответа хватит 1 секунды (просто подтвердить успех),
            // для опечатки дадим 2.5 секунды (чтобы прочитал предупреждение).
            val delayMs = if (lastAnswerStatus == AnswerStatus.CORRECT) 400L else 800L

            delay(delayMs)

            // Проверяем, не нажал ли пользователь кнопку вручную за это время
            if (answerGiven) {
                goNext()
            }
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        // Верхняя панель с названием списка и кнопкой реверса
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(list.name, fontSize = 14.sp)

            // Кнопка смены направления
            IconButton(onClick = { onReverseModeChange(!reverseMode) }) {
                Icon(
                    imageVector = Icons.Default.SwapHoriz,
                    contentDescription = "Сменить направление",
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        }

        Spacer(Modifier.height(24.dp))

        // Определяем, что показывать как вопрос, а что как ответ
        val questionText = if (reverseMode) currentWord?.russian else currentWord?.english
        val correctAnswer = if (reverseMode) currentWord?.english else currentWord?.russian

        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = questionText ?: "—",
                fontSize = 36.sp,
                style = MaterialTheme.typography.headlineLarge
            )
            // Кнопка озвучки рядом со словом (показываем только если это английское слово)
            if (!reverseMode && currentWord?.english != null) {
                Spacer(Modifier.width(8.dp))
                IconButton(onClick = {
                    tts?.speak(currentWord?.english, TextToSpeech.QUEUE_FLUSH, null, null)
                }) {
                    Icon(Icons.Default.VolumeUp, contentDescription = "Озвучить")
                }
            }
        }

        // Транскрипцию показываем только в режиме EN->RU (для русского она бессмысленна)
        val transcription = currentWord?.transcription
        if (!reverseMode && !transcription.isNullOrBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = "[$transcription]",
                fontSize = 18.sp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
            )
        }

        Spacer(Modifier.height(32.dp))

        OutlinedTextField(
            value = userInput,
            onValueChange = { userInput = it },
            label = { Text(if (reverseMode) "Введите перевод на английском..." else "Введите перевод...") },
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(Modifier.height(16.dp))

        Button(
            onClick = {
                val normalizedInput = userInput.trim().lowercase()
                val normalizedCorrect = correctAnswer?.trim()?.lowercase() ?: ""

                // Проверяем на точное совпадение
                val isExact = normalizedInput == normalizedCorrect
                // Если не точное, проверяем на опечатку
                val isTypo = !isExact && normalizedCorrect.isNotEmpty() &&
                        isTypoMatch(normalizedInput, normalizedCorrect)

                val isCorrect = isExact || isTypo // Засчитываем и опечатку

                lastAnswerStatus = when {
                    isExact -> AnswerStatus.CORRECT
                    isTypo -> AnswerStatus.TYPO
                    else -> AnswerStatus.WRONG
                }

                resultText = when {
                    isExact -> "✅ Правильно!"
                    isTypo -> "⚠️ Опечатка! Засчитано. ($correctAnswer)"
                    else -> "❌ Правильный ответ: $correctAnswer"
                }

                if (!answerGiven) {
                    currentWord?.let { word ->
                        adjustWeightOnAnswer(word, isCorrect)
                        WordListRepository.save()
                    }
                    answerGiven = true
                    // Если это была опечатка, мы все равно увеличиваем streak,
                    // чтобы автопереход сработал (если включен)
                    answerTrigger++
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Проверить")
        }

        Spacer(Modifier.height(16.dp))

        if (resultText.isNotEmpty()) {
            Text(resultText, fontSize = 20.sp)
        }

        Spacer(Modifier.height(104.dp))

        OutlinedButton(
            onClick = { goNext() },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Следующее слово")
        }

        Spacer(Modifier.height(16.dp))

        TextButton(onClick = onStop) {
            Text("Завершить тренировку")
        }
    }
}

fun levenshtein(a: String, b: String): Int {
    val dp = Array(a.length + 1) { IntArray(b.length + 1) }
    for (i in 0..a.length) dp[i][0] = i
    for (j in 0..b.length) dp[0][j] = j

    for (i in 1..a.length) {
        for (j in 1..b.length) {
            val cost = if (a[i - 1] == b[j - 1]) 0 else 1
            dp[i][j] = minOf(
                dp[i - 1][j] + 1,      // удаление
                dp[i][j - 1] + 1,      // вставка
                dp[i - 1][j - 1] + cost // замена
            )
        }
    }
    return dp[a.length][b.length]
}

/** Проверяет, является ли ввод опечаткой (допустимое количество ошибок). */
fun isTypoMatch(input: String, correct: String): Boolean {
    // Если длина сильно отличается, это вряд ли опечатка
    if (abs(input.length - correct.length) > 2) return false

    val maxTypos = when {
        correct.length <= 4 -> 0 // короткие слова требуют точного совпадения
        correct.length <= 8 -> 1
        else -> 2
    }

    val distance = levenshtein(input, correct)
    return distance in 1..maxTypos
}
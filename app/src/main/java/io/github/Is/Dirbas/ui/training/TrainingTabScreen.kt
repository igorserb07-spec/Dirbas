package io.github.Is.Dirbas.ui.training

import androidx.compose.ui.res.stringResource

import io.github.Is.Dirbas.*
import io.github.Is.Dirbas.R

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
    model: TrainingViewModel,
    list: WordList?,
    trainingKey: String?,
    autoAdvance: Boolean,
    audioDictation: Boolean,
    onAudioDictationChange: (Boolean) -> Unit,
    reverseMode: Boolean,
    onReverseModeChange: (Boolean) -> Unit
) {
    if (list == null || trainingKey == null) {
        Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            Text(stringResource(R.string.training_choose_list), textAlign = TextAlign.Center)
        }
        return
    }

    val session = model.current(trainingKey)
    val dictationSource = dictationUsesSource(list.sourceLang, list.targetLang)
    val dictationLanguage = if (dictationSource) list.sourceLang else list.targetLang
    val dictationSpeech = if (audioDictation) rememberDeviceSpeech(offlineOnly = true, languageTag = dictationLanguage) else null
    if (session != null) {
        TrainingProcess(model, list, autoAdvance, dictationSource, dictationSpeech, session, onReverseModeChange) {
            model.finish()
        }
    } else {
        StartTrainingScreen(
            list = list,
            dictationLanguage = dictationLanguage,
            dictationSpeech = dictationSpeech,
            onAudioDictationChange = onAudioDictationChange,
            onStart = { model.start(trainingKey, list, reverseMode, audioDictation) }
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
        Text(stringResource(R.string.training_list_size, list.words.size))

        Card(Modifier.fillMaxWidth()) {
            Row(
                Modifier.fillMaxWidth().padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.training_dictation), style = MaterialTheme.typography.titleMedium)
                    Text(
                        stringResource(R.string.training_dictation_help, speechLanguageName(dictationLanguage)),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                val dictationLabel = stringResource(R.string.training_dictation)
                Switch(
                    checked = dictationSpeech != null,
                    onCheckedChange = onAudioDictationChange,
                    modifier = Modifier.semantics { contentDescription = dictationLabel }
                )
            }
        }

        if (dictationSpeech != null && !dictationSpeech.ready) {
            Text(dictationSpeech.error ?: stringResource(R.string.training_offline_check),
                color = if (dictationSpeech.error != null) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Button(
            onClick = onStart,
            enabled = list.words.isNotEmpty() && (dictationSpeech == null || dictationSpeech.ready),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(stringResource(R.string.training_start))
        }

        if (list.words.isEmpty()) {
            Text(stringResource(R.string.training_empty), textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun TrainingProcess(
    model: TrainingViewModel,
    list: WordList,
    autoAdvance: Boolean,
    dictationSource: Boolean,
    dictationSpeech: DeviceSpeech?,
    session: TrainingRound,
    onReverseModeChange: (Boolean) -> Unit,
    onStop: () -> Unit
) {
    val savingProgress = model.savingProgress
    val progressError by model.progressWriteError.collectAsState()
    BackHandler { if (!savingProgress) onStop() }

    val reverseMode = session.reverse
    val round = session.turn
    val englishInput = session.english
    val translationInput = session.translation
    val answerStatus = session.result
    val audioDictation = dictationSpeech != null
    fun goNext() = model.advance(session, round, list, audioDictation)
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
            Text(stringResource(R.string.training_done), style = MaterialTheme.typography.headlineMedium)
            if (session.planned > 0) {
                Text(stringResource(R.string.progress_round_counts, session.planned, session.exact, session.typos))
                Text(stringResource(R.string.progress_round_review, session.wrong, session.skipped, session.unvisited))
                val review = session.reviewIndices.mapNotNull { list.words.getOrNull(it)?.source }
                if (review.isNotEmpty()) Text(stringResource(R.string.progress_round_examples, review.joinToString(", ")))
            } else {
                Text(stringResource(R.string.training_done_info))
            }
            Button(onClick = onStop, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.common_return)) }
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
                IconButton(enabled = !graded && !savingProgress, onClick = { if (session.swap(round)) onReverseModeChange(session.reverse) }) {
                    Icon(Icons.Default.SwapHoriz, contentDescription = stringResource(R.string.training_swap))
                }
            }
        }

        if (audioDictation) {
            Text(stringResource(R.string.training_dictation), style = MaterialTheme.typography.headlineMedium)
            if (speech.ready) {
                OutlinedButton(onClick = { speech.speak(spokenWord) }) {
                    Icon(Icons.Default.VolumeUp, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.training_listen))
                }
            } else if (speech.error == null) {
                Text(stringResource(R.string.training_voice_loading))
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
                    Icon(Icons.Default.VolumeUp, contentDescription = stringResource(R.string.training_speak))
                }
            }
            if (!reverseMode && !word.transcription.isNullOrBlank()) {
                Text("[${word.transcription}]", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        speech.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }

        if (progressError) {
            Text(stringResource(R.string.progress_write_error), color = MaterialTheme.colorScheme.error)
        }
        val inputEnabled = !graded && !savingProgress && (!audioDictation || (speech.ready && speech.error == null))
        if (audioDictation) {
            OutlinedTextField(
                value = englishInput,
                onValueChange = { if (session.result == null && session.turn == round) session.english = it },
                enabled = graded || inputEnabled,
                readOnly = graded,
                label = { Text(stringResource(R.string.training_spell)) },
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
            label = { Text(if (reverseMode && !audioDictation) stringResource(R.string.training_source) else stringResource(R.string.word_translation)) },
            modifier = Modifier.fillMaxWidth(),
            keyboardOptions = if (audioDictation) dictationKeyboard else KeyboardOptions.Default,
            singleLine = true
        )

        Button(
            onClick = {
                if (model.submit(session, round, reverseMode, list, word, expected,
                        if (audioDictation) spokenWord to translation else null,
                        SystemClock.elapsedRealtime())) {
                    focus.clearFocus()
                }
            },
            enabled = inputEnabled && translationInput.isNotBlank() &&
                (!audioDictation || englishInput.isNotBlank()),
            modifier = Modifier.fillMaxWidth()
        ) { Text(stringResource(R.string.training_check)) }

        val grade = session.grade
        if (audioDictation && grade != null) {
            DictationFeedback(stringResource(R.string.training_spell), grade.spelling, spokenWord)
            DictationFeedback(stringResource(R.string.word_translation), grade.translation, translation)
        } else {
            answerStatus?.let { AnswerFeedbackPanel(status = it, expected = expected) }
        }

        OutlinedButton(
            onClick = { goNext() },
            enabled = !savingProgress && (!audioDictation || speech.ready),
            modifier = Modifier.fillMaxWidth()
        ) { Text(stringResource(R.string.training_next)) }

        TextButton(onClick = onStop, enabled = !savingProgress) { Text(stringResource(R.string.training_finish)) }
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

@Composable
private fun answerFeedback(status: AnswerStatus, expected: String): String = when (status) {
    AnswerStatus.CORRECT -> stringResource(R.string.training_correct)
    AnswerStatus.TYPO -> stringResource(R.string.training_typo, expected)
    AnswerStatus.WRONG -> stringResource(R.string.training_wrong, expected)
}

package io.github.Is.Dirbas.progress

import android.database.sqlite.SQLiteException
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.Is.Dirbas.R
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
internal fun ProgressScreen(store: ProgressStore, goal: Int, onGoal: (Int) -> Unit) {
    var period by rememberSaveable { mutableStateOf(ProgressPeriod.WEEK) }
    var day by remember { mutableLongStateOf(localDay(System.currentTimeMillis())) }
    val version by store.version.collectAsState()
    val writeError by store.hasWriteError.collectAsState()
    var retry by remember { mutableIntStateOf(0) }
    var data by remember(period, day, goal) { mutableStateOf<ProgressSnapshot?>(null) }
    var error by remember { mutableStateOf(false) }
    var preview by rememberSaveable { mutableStateOf<Array<String>?>(null) }
    var diagnostic by rememberSaveable { mutableStateOf<String?>(null) }
    var goalDialog by rememberSaveable { mutableStateOf(false) }
    var clearDialog by rememberSaveable { mutableStateOf(false) }
    var clearing by remember { mutableStateOf(false) }
    var sharing by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    @Suppress("DEPRECATION")
    val versionName = remember(context) { context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty() }
    LaunchedEffect(Unit) {
        while (true) {
            day = localDay(System.currentTimeMillis())
            delay(10_000)
        }
    }
    LaunchedEffect(period, version, day, goal, retry) {
        error = false
        try {
            data = store.snapshot(period, day, goal)
        } catch (_: SQLiteException) {
            error = true
        }
    }
    val periodNames = listOf(R.string.progress_day, R.string.progress_week, R.string.progress_month)
    val periodName = stringResource(periodNames[period.ordinal])
    val current = data
    LazyColumn(
        Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { Text(stringResource(R.string.progress_tab), style = MaterialTheme.typography.headlineMedium) }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ProgressPeriod.entries.forEach { option ->
                    FilterChip(selected = period == option, onClick = { period = option },
                        label = { Text(stringResource(periodNames[option.ordinal])) })
                }
            }
        }
        if (error || writeError) item {
            Text(stringResource(if (error) R.string.progress_read_error else R.string.progress_write_error),
                color = MaterialTheme.colorScheme.error)
            if (error) TextButton(onClick = { retry++ }) { Text(stringResource(R.string.settings_retry)) }
        }
        if (!error && current == null) item { CircularProgressIndicator() }
        if (!error && current != null) {
            item {
                ProgressPanel(stringResource(R.string.progress_goal)) {
                    Text(stringResource(R.string.progress_goal_count, current.todayCards, goal))
                    LinearProgressIndicator(progress = { (current.todayCards.toFloat() / goal).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth())
                    Text(stringResource(R.string.progress_streak, current.streak))
                    Text(stringResource(R.string.progress_streak_rule), style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = { goalDialog = true }) { Text(stringResource(R.string.progress_change_goal)) }
                }
            }
            item {
                ProgressPanel(periodName) {
                    if (current.attempts == 0) Text(stringResource(R.string.progress_no_answers))
                    Text(stringResource(R.string.progress_cards, current.cards, current.learned))
                    val rate = accuracy(current.exact, current.attempts)
                    val rateText = if (rate == null) "—" else stringResource(R.string.progress_percent, rate)
                    val accuracyText = stringResource(R.string.progress_accuracy, rateText)
                    Text(accuracyText)
                    Text(stringResource(R.string.progress_distribution, current.exact, current.typos, current.wrong))
                    Text(stringResource(R.string.progress_learned_rule), style = MaterialTheme.typography.bodySmall)
                    val card = arrayOf(
                        stringResource(R.string.progress_share_title), periodName,
                        stringResource(R.string.progress_share_cards, current.cards),
                        accuracyText,
                        stringResource(R.string.progress_streak, current.streak)
                    )
                    Button(enabled = current.attempts > 0, onClick = { preview = card }) {
                        Text(stringResource(R.string.progress_share))
                    }
                }
            }
            item {
                ProgressPanel(stringResource(R.string.progress_dictation)) {
                    if (current.dictations == 0) Text(stringResource(R.string.progress_no_answers))
                    else Text(stringResource(R.string.progress_dictation_counts, current.dictations,
                        accuracy(current.spelling, current.dictations) ?: 0,
                        accuracy(current.translations, current.dictations) ?: 0))
                }
            }
            item {
                ProgressPanel(stringResource(R.string.progress_difficult)) {
                    Text(stringResource(R.string.progress_difficult_rule), style = MaterialTheme.typography.bodySmall)
                    if (current.difficult.isEmpty()) Text(stringResource(R.string.progress_no_difficult))
                    current.difficult.forEach {
                        Text(stringResource(R.string.progress_difficult_line, it.label, it.wrong, it.attempts))
                    }
                }
            }
            item {
                val report = stringResource(R.string.progress_diag_content, versionName,
                    current.sessionsStarted, current.sessionsFinished, current.dictationsStarted, current.importErrors)
                TextButton(onClick = { diagnostic = report }) { Text(stringResource(R.string.progress_share_diag)) }
                TextButton(onClick = { clearDialog = true }, enabled = !clearing) { Text(stringResource(R.string.progress_clear)) }
                Text(stringResource(R.string.progress_local), style = MaterialTheme.typography.bodySmall)
            }
            item { Text(stringResource(R.string.progress_history), style = MaterialTheme.typography.titleLarge) }
            if (current.history.isEmpty()) item { Text(stringResource(R.string.progress_history_empty)) }
            items(current.history) { row ->
                val date = remember(row.started) { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(row.started)) }
                ProgressPanel(date) {
                    val type = stringResource(if (row.dictation) R.string.progress_dictation else R.string.tab_training)
                    val outcome = stringResource(when (row.state) {
                        1 -> R.string.progress_complete
                        2 -> R.string.progress_ended_early
                        else -> R.string.progress_unfinished
                    })
                    Text(stringResource(R.string.progress_history_header, type, outcome))
                    Text(stringResource(R.string.progress_history_counts, row.answered, row.exact, row.skipped))
                }
            }
        }
    }
    if (clearDialog) AlertDialog(
        onDismissRequest = { if (!clearing) clearDialog = false },
        title = { Text(stringResource(R.string.progress_clear)) },
        text = { Text(stringResource(R.string.progress_clear_warning)) },
        confirmButton = {
            TextButton(enabled = !clearing, onClick = {
                clearing = true
                scope.launch {
                    try {
                        if (store.clearHistory().await()) clearDialog = false
                        else Toast.makeText(context, R.string.progress_write_error, Toast.LENGTH_LONG).show()
                    } finally { clearing = false }
                }
            }) { Text(stringResource(R.string.common_delete), color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = {
            TextButton(enabled = !clearing, onClick = { clearDialog = false }) { Text(stringResource(R.string.common_cancel)) }
        }
    )
    if (goalDialog) AlertDialog(
        onDismissRequest = { goalDialog = false },
        title = { Text(stringResource(R.string.progress_goal)) },
        text = {
            Column {
                DAILY_GOALS.forEach { option ->
                    TextButton(onClick = { onGoal(option); goalDialog = false }) {
                        Text(stringResource(if (option == goal) R.string.progress_goal_current_choice
                            else R.string.progress_goal_choice, option))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { goalDialog = false }) { Text(stringResource(android.R.string.cancel)) } }
    )
    preview?.let { lines ->
        AlertDialog(
            onDismissRequest = { if (!sharing) preview = null },
            title = { Text(stringResource(R.string.progress_preview)) },
            text = { ProgressPanel(lines.first()) { lines.drop(1).forEach { Text(it) } } },
            confirmButton = {
                Button(enabled = !sharing, onClick = {
                    sharing = true
                    scope.launch {
                        try {
                            shareProgressImage(context, lines.toList())
                            preview = null
                        } catch (_: java.io.IOException) {
                            Toast.makeText(context, R.string.progress_share_error, Toast.LENGTH_LONG).show()
                        } catch (_: android.content.ActivityNotFoundException) {
                            Toast.makeText(context, R.string.progress_share_error, Toast.LENGTH_LONG).show()
                        } finally {
                            sharing = false
                        }
                    }
                }) { Text(stringResource(R.string.progress_send)) }
            },
            dismissButton = { TextButton(enabled = !sharing, onClick = { preview = null }) { Text(stringResource(android.R.string.cancel)) } }
        )
    }
    diagnostic?.let { report ->
        AlertDialog(
            onDismissRequest = { diagnostic = null },
            title = { Text(stringResource(R.string.progress_share_diag)) },
            text = { Text(report, Modifier.verticalScroll(rememberScrollState())) },
            confirmButton = {
                Button(onClick = {
                    try {
                        shareDiagnostics(context, report)
                        diagnostic = null
                    } catch (_: android.content.ActivityNotFoundException) {
                        Toast.makeText(context, R.string.progress_share_error, Toast.LENGTH_LONG).show()
                    }
                }) { Text(stringResource(R.string.progress_send)) }
            },
            dismissButton = { TextButton(onClick = { diagnostic = null }) { Text(stringResource(android.R.string.cancel)) } }
        )
    }
}

@Composable
private fun ProgressPanel(title: String, contents: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            contents()
        }
    }
}

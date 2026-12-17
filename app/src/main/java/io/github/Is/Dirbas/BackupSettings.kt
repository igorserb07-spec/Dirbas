package io.github.Is.Dirbas

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
internal fun BackupActions(storageError: String? = null) {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    var enabled by remember { mutableStateOf<Boolean?>(null) }
    var initialBackupStatus by remember { mutableStateOf("") }
    LaunchedEffect(context, storageError) {
        if (storageError == null) {
            val setup = withContext(Dispatchers.IO) {
                DirbasBackups.enabled(context) to DirbasBackups.configuredStatus(context)
            }
            initialBackupStatus = setup.second
            enabled = setup.first
        }
    }
    var busy by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    var pending by remember { mutableStateOf<BackupInspection?>(null) }
    val emergency = WordListRepository.hasUnsavedChanges
    val retrying = WordListRepository.retrying

    val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null && (WordListRepository.storageError == null || WordListRepository.hasUnsavedChanges)) {
            busy = true
            scope.launch {
                note = try {
                    val snapshot = WordListRepository.snapshotInBackground()
                    withContext(Dispatchers.IO) { DirbasBackups.write(context, uri, snapshot) }
                    "Копия проверена. Списков: ${snapshot.size}."
                } catch (_: BackupSizeException) { "Полная копия превышает 32 МиБ. Файл не записан." }
                catch (_: Exception) { "Не удалось записать или проверить копию." }
                finally { busy = false }
            }
        }
    }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            busy = true
            scope.launch {
                note = try {
                    pending = withContext(Dispatchers.IO) { DirbasBackups.read(context, uri) }
                    null
                } catch (_: BackupSizeException) { "Полная копия превышает 32 МиБ. Текущие списки не менялись." }
                catch (_: Exception) { "Не удалось прочитать полный архив Dirbas. Текущие данные не менялись." }
                finally { busy = false }
            }
        }
    }
    val folder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null && WordListRepository.storageError == null) {
            busy = true
            scope.launch {
                note = try {
                    DirbasBackups.configure(context, uri)
                    enabled = true
                    null
                } catch (_: Exception) { "Не удалось сохранить доступ к папке." }
                finally { busy = false }
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Резервные копии списков", style = MaterialTheme.typography.titleLarge)
        Text("Копия включает все списки, карточки, транскрипции, вес слов и настройки распределения. " +
            "Выбирайте общую папку, например Documents/Dirbas, чтобы файлы остались после удаления приложения.")
        if (storageError == null) {
            OutlinedButton(enabled = !busy, onClick = {
                val stamp = SimpleDateFormat("yyyy-MM-dd-HHmmss", Locale.US).format(Date())
                create.launch("Dirbas-backup-$stamp.json")
            }) { Text("Сохранить полную копию") }
            OutlinedButton(enabled = !busy && enabled != null, onClick = { folder.launch(null) }) {
                Text(if (enabled == true) "Сменить папку автокопий" else "Выбрать папку для автокопий")
            }
            if (enabled == true) {
                Text(DirbasBackups.status ?: initialBackupStatus)
                TextButton(enabled = !busy, onClick = {
                    busy = true
                    scope.launch {
                        try {
                            DirbasBackups.disable(context)
                            enabled = false
                        } catch (_: Exception) { note = "Не удалось отключить автокопии." }
                        finally { busy = false }
                    }
                }) { Text("Отключить автокопии") }
            }
        }
        if (emergency) {
            Button(enabled = !busy && !retrying, onClick = WordListRepository::retrySave) {
                Text(if (retrying) "Сохранение…" else "Повторить сохранение")
            }
            OutlinedButton(enabled = !busy && !retrying, onClick = {
                val stamp = SimpleDateFormat("yyyy-MM-dd-HHmmss", Locale.US).format(Date())
                create.launch("Dirbas-emergency-$stamp.json")
            }) { Text("Сохранить аварийную копию") }
        }
        OutlinedButton(enabled = !busy && !retrying, onClick = { open.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }) {
            Text("Восстановить из полной копии")
        }
        if (storageError != null) {
            fun openInternal(olderOnly: Boolean) {
                busy = true
                scope.launch {
                    try {
                        pending = withContext(Dispatchers.IO) {
                            WordListRepository.previousSnapshot(olderOnly)?.let(::inspectBackup)
                        }
                        note = if (pending == null) "Внутренней копии не найдено." else null
                    } finally { busy = false }
                }
            }
            TextButton(enabled = !busy && !retrying, onClick = { openInternal(false) }) {
                Text("Найти предыдущую внутреннюю копию")
            }
            TextButton(enabled = !busy && !retrying, onClick = { openInternal(true) }) {
                Text("Найти более старую копию")
            }
        }
        note?.let { Text(it) }
    }

    pending?.let { inspection ->
        AlertDialog(
            onDismissRequest = { pending = null },
            title = { Text(if (inspection.needsCompatibilityConfirmation) "Восстановить данные старого формата?" else "Восстановить списки?") },
            text = {
                val message = buildString {
                    append("Списков: ${inspection.lists.size}, карточек: ${inspection.totalWords}. ")
                    append(when {
                        emergency -> "Несохранённые правки останутся. Отличающиеся версии списков хранятся отдельно."
                        storageError == null -> "Текущие списки останутся. Совпадающие копии не добавятся."
                        else -> "Если текущий файл не читается, Dirbas сохранит его отдельно перед восстановлением."
                    })
                    if (inspection.oversizedLists > 0) append("\nСписков свыше 20 000 слов: ${inspection.oversizedLists}. Слова не будут удалены.")
                    if (inspection.incompleteWords > 0) append("\nКарточек без слова или перевода: ${inspection.incompleteWords}. Их можно исправить после восстановления.")
                    if (inspection.missingLanguagePairs > 0) append("\nСписков без заданного языка: ${inspection.missingLanguagePairs}. Данные останутся без изменений.")
                    if (inspection.adjustedWeights > 0) append("\nВес карточек будет приведён к допустимому диапазону: ${inspection.adjustedWeights}.")
                }
                Column(Modifier.verticalScroll(rememberScrollState())) { Text(message) }
            },
            confirmButton = {
                TextButton(onClick = {
                    pending = null
                    WordListRepository.restore(inspection.lists) { message ->
                        android.widget.Toast.makeText(context, message, android.widget.Toast.LENGTH_LONG).show()
                    }
                }) { Text("Восстановить") }
            },
            dismissButton = { TextButton(onClick = { pending = null }) { Text("Отмена") } }
        )
    }
}

@Composable
internal fun DataRecoveryScreen(message: String) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(message, color = MaterialTheme.colorScheme.error)
        BackupActions(storageError = message)
    }
}

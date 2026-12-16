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
    var enabled by remember { mutableStateOf(DirbasBackups.enabled(context)) }
    var busy by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    var pending by remember { mutableStateOf<List<StoredList>?>(null) }

    val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null && WordListRepository.storageError == null) {
            val snapshot = WordListRepository.snapshot()
            busy = true
            scope.launch {
                note = try {
                    withContext(Dispatchers.IO) { DirbasBackups.write(context, uri, snapshot) }
                    "Копия проверена. Списков: ${snapshot.size}."
                } catch (_: Exception) { "Не удалось записать или проверить копию." }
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
                } catch (_: Exception) { "Не удалось прочитать полный архив Dirbas. Текущие данные не менялись." }
                finally { busy = false }
            }
        }
    }
    val folder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null && WordListRepository.storageError == null) {
            note = try {
                DirbasBackups.configure(context, uri, WordListRepository.snapshot())
                enabled = true
                null
            } catch (_: Exception) { "Не удалось сохранить доступ к папке." }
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
            OutlinedButton(enabled = !busy, onClick = { folder.launch(null) }) {
                Text(if (enabled) "Сменить папку автокопий" else "Выбрать папку для автокопий")
            }
            if (enabled) {
                Text(DirbasBackups.configuredStatus(context))
                TextButton(onClick = { DirbasBackups.disable(context); enabled = false }) {
                    Text("Отключить автокопии")
                }
            }
        }
        OutlinedButton(enabled = !busy, onClick = { open.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }) {
            Text("Восстановить из полной копии")
        }
        if (storageError != null) {
            TextButton(enabled = !busy, onClick = {
                busy = true
                scope.launch {
                    pending = withContext(Dispatchers.IO) { WordListRepository.previousSnapshot() }
                    note = if (pending == null) "Внутренней копии не найдено." else null
                    busy = false
                }
            }) { Text("Найти предыдущую внутреннюю копию") }
        }
        note?.let { Text(it) }
    }

    pending?.let { snapshot ->
        AlertDialog(
            onDismissRequest = { pending = null },
            title = { Text("Восстановить списки?") },
            text = {
                Text("Списков: ${snapshot.size}, карточек: ${snapshot.sumOf { it.words.size }}. " +
                    if (storageError == null) "Текущие списки останутся. Совпадающие копии не добавятся."
                    else "Если текущий файл не читается, Dirbas сохранит его отдельно перед восстановлением.")
            },
            confirmButton = {
                TextButton(onClick = {
                    pending = null
                    note = try {
                        val added = WordListRepository.restore(snapshot)
                        if (added > 0) "Добавлено списков: $added." else "Новых списков нет."
                    } catch (_: Exception) { "Восстановить списки не удалось. Проверьте свободное место." }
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

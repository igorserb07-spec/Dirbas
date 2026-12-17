package io.github.Is.Dirbas

import io.github.Is.Dirbas.data.backup.backupService

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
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
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    var enabled by remember { mutableStateOf<Boolean?>(null) }
    var initialBackupStatus by remember { mutableStateOf("") }
    LaunchedEffect(context, storageError) {
        if (storageError == null) {
            val setup = withContext(Dispatchers.IO) {
                backupService.enabled(context) to backupService.configuredStatus(context)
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
                    withContext(Dispatchers.IO) { backupService.write(context, uri, snapshot) }
                    resources.getString(R.string.backup_done, snapshot.size)
                } catch (_: BackupSizeException) { resources.getString(R.string.backup_too_large_write) }
                catch (_: Exception) { resources.getString(R.string.backup_write_failed) }
                finally { busy = false }
            }
        }
    }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            busy = true
            scope.launch {
                note = try {
                    pending = withContext(Dispatchers.IO) { backupService.read(context, uri) }
                    null
                } catch (_: BackupSizeException) { resources.getString(R.string.backup_too_large_read) }
                catch (_: Exception) { resources.getString(R.string.backup_read_failed) }
                finally { busy = false }
            }
        }
    }
    val folder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null && WordListRepository.storageError == null) {
            busy = true
            scope.launch {
                note = try {
                    backupService.configure(context, uri, WordListRepository::snapshotInBackground)
                    enabled = true
                    null
                } catch (_: Exception) { resources.getString(R.string.backup_folder_failed) }
                finally { busy = false }
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.backup_title), style = MaterialTheme.typography.titleLarge)
        Text(stringResource(R.string.backup_summary))
        if (storageError == null) {
            OutlinedButton(enabled = !busy, onClick = {
                val stamp = SimpleDateFormat("yyyy-MM-dd-HHmmss", Locale.US).format(Date())
                create.launch("Dirbas-backup-$stamp.json")
            }) { Text(stringResource(R.string.backup_manual)) }
            OutlinedButton(enabled = !busy && enabled != null, onClick = { folder.launch(null) }) {
                Text(stringResource(if (enabled == true) R.string.backup_folder_change else R.string.backup_folder_select))
            }
            if (enabled == true) {
                Text(backupService.status ?: initialBackupStatus)
                TextButton(enabled = !busy, onClick = {
                    busy = true
                    scope.launch {
                        try {
                            backupService.disable(context)
                            enabled = false
                        } catch (_: Exception) { note = resources.getString(R.string.backup_auto_disable_failed) }
                        finally { busy = false }
                    }
                }) { Text(stringResource(R.string.backup_auto_disable)) }
            }
        }
        if (emergency) {
            Button(enabled = !busy && !retrying, onClick = WordListRepository::retrySave) {
                Text(stringResource(if (retrying) R.string.backup_retrying else R.string.backup_retry))
            }
            OutlinedButton(enabled = !busy && !retrying, onClick = {
                val stamp = SimpleDateFormat("yyyy-MM-dd-HHmmss", Locale.US).format(Date())
                create.launch("Dirbas-emergency-$stamp.json")
            }) { Text(stringResource(R.string.backup_emergency)) }
        }
        OutlinedButton(enabled = !busy && !retrying, onClick = { open.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }) {
            Text(stringResource(R.string.backup_restore_file))
        }
        if (storageError != null) {
            fun openInternal(olderOnly: Boolean) {
                busy = true
                scope.launch {
                    try {
                        pending = withContext(Dispatchers.IO) {
                            WordListRepository.previousSnapshot(olderOnly)?.let(::inspectBackup)
                        }
                        note = if (pending == null) resources.getString(R.string.backup_internal_missing) else null
                    } finally { busy = false }
                }
            }
            TextButton(enabled = !busy && !retrying, onClick = { openInternal(false) }) {
                Text(stringResource(R.string.backup_internal_previous))
            }
            TextButton(enabled = !busy && !retrying, onClick = { openInternal(true) }) {
                Text(stringResource(R.string.backup_internal_older))
            }
        }
        note?.let { Text(it) }
    }

    pending?.let { inspection ->
        AlertDialog(
            onDismissRequest = { pending = null },
            title = { Text(if (inspection.needsCompatibilityConfirmation) resources.getString(R.string.backup_compat_title) else resources.getString(R.string.backup_restore_title)) },
            text = {
                val message = buildString {
                    append(resources.getString(R.string.backup_restore_count, inspection.lists.size, inspection.totalWords))
                    append(when {
                        emergency -> resources.getString(R.string.backup_restore_pending)
                        storageError == null -> resources.getString(R.string.backup_restore_merge)
                        else -> resources.getString(R.string.backup_restore_corrupt)
                    })
                    if (inspection.oversizedLists > 0) append(resources.getString(R.string.backup_restore_oversize, inspection.oversizedLists))
                    if (inspection.incompleteWords > 0) append(resources.getString(R.string.backup_restore_incomplete, inspection.incompleteWords))
                    if (inspection.missingLanguagePairs > 0) append(resources.getString(R.string.backup_restore_lang, inspection.missingLanguagePairs))
                    if (inspection.adjustedWeights > 0) append(resources.getString(R.string.backup_restore_weights, inspection.adjustedWeights))
                }
                Column(Modifier.verticalScroll(rememberScrollState())) { Text(message) }
            },
            confirmButton = {
                TextButton(onClick = {
                    pending = null
                    WordListRepository.restore(inspection.lists) { message ->
                        android.widget.Toast.makeText(context, message, android.widget.Toast.LENGTH_LONG).show()
                    }
                }) { Text(stringResource(R.string.backup_restore)) }
            },
            dismissButton = { TextButton(onClick = { pending = null }) { Text(stringResource(R.string.common_cancel)) } }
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

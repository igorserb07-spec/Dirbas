package io.github.Is.Dirbas.ui.lists

import androidx.compose.ui.res.stringResource

import io.github.Is.Dirbas.*
import io.github.Is.Dirbas.R

import android.widget.Toast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun WordDetailScreen(
    model: ListsViewModel,
    list: WordList,
    onBack: () -> Unit,
    onDeleted: () -> Unit
) {
    BackHandler { onBack() }

    DisposableEffect(list) { onDispose { model.flush() } }
    var showAddDialog by remember { mutableStateOf(false) }
    var editingWord by remember { mutableStateOf<Word?>(null) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    var preparingExport by remember { mutableStateOf(false) }
    var pendingExport by remember { mutableStateOf<WordListIO.PreparedExport?>(null) }
    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        val prepared = pendingExport
        pendingExport = null
        if (uri != null) {
            preparingExport = true
            scope.launch {
                try {
                    val ok = withContext(Dispatchers.IO) {
                        // The activity may have recreated while the system picker was open.
                        WordListIO.exportToUri(context, prepared ?: WordListIO.prepareExport(list), uri)
                    }
                    Toast.makeText(context, if (ok) resources.getString(R.string.export_saved) else resources.getString(R.string.export_verify_failed), Toast.LENGTH_SHORT).show()
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: IllegalArgumentException) {
                    Toast.makeText(context, e.message ?: resources.getString(R.string.export_invalid), Toast.LENGTH_LONG).show()
                } catch (_: Exception) {
                    Toast.makeText(context, resources.getString(R.string.export_failed), Toast.LENGTH_SHORT).show()
                } finally { preparingExport = false }
            }
        } else preparingExport = false
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back)) }
                Text(stringResource(R.string.list_words), fontSize = 22.sp)
            }

            OutlinedTextField(
                value = list.name,
                onValueChange = { model.rename(list, it) },
                label = { Text(stringResource(R.string.list_title_edit)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(12.dp))
            Text(stringResource(R.string.list_word_limit, list.words.size, MAX_WORDS_PER_LIST), fontSize = 16.sp)
            Spacer(Modifier.height(6.dp))

            // Здесь мы больше НЕ ИСПОЛЬЗУЕМ refreshKey. SnapshotStateList сам обновит UI.
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                contentPadding = PaddingValues(bottom = 88.dp)
            ) {
                itemsIndexed(list.words) { index, word ->
                    Card(
                        modifier = Modifier.fillMaxWidth().clickable { editingWord = word },
                        colors = CardDefaults.cardColors(containerColor = wordStatusContainerColor(word.weight))
                    ) {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            val transcriptionPart = if (!word.transcription.isNullOrBlank()) " [${word.transcription}]" else ""
                            Text(
                                text = "${index + 1}. ${word.source}$transcriptionPart — ${word.translation}",
                                fontSize = 15.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = {
                                model.edit(list, word, null)
                            }) {
                                Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.common_delete))
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = {
                        preparingExport = true
                        scope.launch {
                            try {
                                val prepared = withContext(Dispatchers.IO) { WordListIO.prepareExport(list) }
                                pendingExport = prepared
                                exportLauncher.launch(prepared.filename)
                            } catch (e: kotlinx.coroutines.CancellationException) {
                                throw e
                            } catch (e: IllegalArgumentException) {
                                pendingExport = null
                                Toast.makeText(context, e.message ?: resources.getString(R.string.export_invalid), Toast.LENGTH_LONG).show()
                            } catch (_: Exception) {
                                pendingExport = null
                                Toast.makeText(context, resources.getString(R.string.export_prepare_failed), Toast.LENGTH_SHORT).show()
                            } finally {
                                if (pendingExport == null) preparingExport = false
                            }
                        }
                    },
                    enabled = !preparingExport,
                    modifier = Modifier.weight(1f)
                ) { Text(stringResource(R.string.list_export)) }

                OutlinedButton(
                    onClick = { showDeleteConfirm = true },
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.weight(1f)
                ) { Text(stringResource(R.string.list_delete)) }
            }
        }

        FloatingActionButton(onClick = { showAddDialog = true }, modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp)) {
            Icon(Icons.Default.Add, contentDescription = stringResource(R.string.word_add))
        }
    }

    if (showAddDialog) {
        val atLimit = list.words.size >= MAX_WORDS_PER_LIST
        WordFormDialog(
            title = stringResource(R.string.word_new),
            confirmLabel = stringResource(R.string.common_add),
            initialEnglish = "", initialTranscription = "", initialRussian = "",
            confirmBlockedReason = if (atLimit) stringResource(R.string.word_limit_reached, MAX_WORDS_PER_LIST) else null,
            onConfirm = { english, transcription, russian ->
                if (list.words.size < MAX_WORDS_PER_LIST) {
                    val countBefore = list.words.size
                    model.insert(list, Word(english.trim(), russian.trim(), transcription.trim()))
                    if (list.words.size > countBefore) showAddDialog = false
                }
            },
            onDismiss = { showAddDialog = false }
        )
    }

    editingWord?.let { current ->
        WordFormDialog(
            title = stringResource(R.string.word_edit),
            confirmLabel = stringResource(R.string.common_save),
            initialEnglish = current.source,
            initialTranscription = current.transcription.orEmpty(),
            initialRussian = current.translation,
            onConfirm = { english, transcription, russian ->
                model.edit(list, current, current.copy(source = english.trim(), translation = russian.trim(), transcription = transcription.trim()))
                editingWord = null
            },
            onDismiss = { editingWord = null }
        )
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text(stringResource(R.string.list_delete_title)) },
            text = { Text(stringResource(R.string.list_delete_warning, list.name, list.words.size)) },
            confirmButton = {
                TextButton(onClick = { showDeleteConfirm = false; onDeleted() }) {
                    Text(stringResource(R.string.common_delete), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { showDeleteConfirm = false }) { Text(stringResource(R.string.common_cancel)) } }
        )
    }
}

@Composable
private fun WordFormDialog(
    title: String,
    confirmLabel: String,
    initialEnglish: String,
    initialTranscription: String,
    initialRussian: String,
    confirmBlockedReason: String? = null,
    onConfirm: (english: String, transcription: String, russian: String) -> Unit,
    onDismiss: () -> Unit
) {
    var english by remember { mutableStateOf(initialEnglish) }
    var transcription by remember { mutableStateOf(initialTranscription) }
    var russian by remember { mutableStateOf(initialRussian) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                OutlinedTextField(value = english, onValueChange = { english = it }, label = { Text(stringResource(R.string.word_source_label)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(value = transcription, onValueChange = { transcription = it }, label = { Text(stringResource(R.string.word_transcription)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(value = russian, onValueChange = { russian = it }, label = { Text(stringResource(R.string.word_translation)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                confirmBlockedReason?.let {
                    Spacer(Modifier.height(8.dp))
                    Text(it, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(english, transcription, russian) }, enabled = confirmBlockedReason == null && english.isNotBlank() && russian.isNotBlank()) {
                Text(confirmLabel)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) } }
    )
}

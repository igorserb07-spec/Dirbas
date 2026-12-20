package io.github.Is.Dirbas.ui.lists

import androidx.compose.ui.res.stringResource

import io.github.Is.Dirbas.*
import io.github.Is.Dirbas.R

import android.widget.Toast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.border
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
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

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun WordDetailScreen(
    model: ListsViewModel,
    list: WordList,
    onBack: () -> Unit,
    onDeleted: () -> Unit
) {
    val selection = remember(model, list) { model.selectionFor(list) }

    DisposableEffect(list) { onDispose { model.flush() } }
    var showAddDialog by rememberSaveable(list.id) { mutableStateOf(false) }
    var editingIndex by rememberSaveable(list.id) { mutableIntStateOf(-1) }
    var editingIdentity by rememberSaveable(list.id) { mutableIntStateOf(0) }
    fun dismissEditor() { editingIndex = -1 }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var searchOpen by rememberSaveable(list.id) { mutableStateOf(false) }
    var query by rememberSaveable(list.id) { mutableStateOf("") }
    var pendingDelete by remember { mutableStateOf<Set<Word>?>(null) }
    var transferCopy by rememberSaveable(list.id) { mutableStateOf<Boolean?>(null) }
    val words = list.words.toList()
    val currentEdit = words.getOrNull(editingIndex)?.takeIf { System.identityHashCode(it) == editingIdentity }
    LaunchedEffect(editingIndex, currentEdit) {
        if (editingIndex >= 0 && currentEdit == null) dismissEditor()
    }
    val term = query.trim()
    val match by produceState<WordSearchResult?>(null, words, term) {
        if (term.isNotEmpty()) {
            delay(150)
            value = withContext(Dispatchers.Default) {
                val indices = words.indices.filter { index ->
                    ensureActive()
                    val word = words[index]
                    word.source.contains(term, ignoreCase = true) || word.translation.contains(term, ignoreCase = true)
                }
                WordSearchResult(words, term, indices)
            }
        }
    }
    val currentMatch = match?.takeIf { it.words == words && it.term == term }
    val searchPending = term.isNotEmpty() && currentMatch == null
    val allIndices = remember(words) { words.indices.toList() }
    val visible = if (term.isEmpty()) allIndices else currentMatch?.indices.orEmpty()
    val visibleWords = remember(words, visible) { if (term.isEmpty()) words else visible.map(words::get) }
    val visibleSet = remember(visibleWords, selection.active, term) {
        if (selection.active && term.isNotEmpty()) visibleWords.toHashSet() else emptySet()
    }
    val focus = LocalFocusManager.current
    val searchFocus = remember { FocusRequester() }
    fun closeSearch() {
        focus.clearFocus()
        query = ""
        searchOpen = false
    }
    fun exit() {
        when {
            selection.active -> selection.clear()
            searchOpen -> closeSearch()
            else -> onBack()
        }
    }
    BackHandler { exit() }
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    fun deleteCards(cards: Set<Word>) {
        focus.clearFocus()
        if (model.deleteWithUndo(list, cards)) selection.clear()
        else Toast.makeText(context, resources.getString(R.string.batch_changed), Toast.LENGTH_LONG).show()
    }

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
                IconButton(onClick = { exit() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription =
                    stringResource(if (selection.active) R.string.batch_exit else R.string.common_back)) }
                Text(if (selection.active) stringResource(R.string.batch_selected, selection.count) else stringResource(R.string.list_words),
                    fontSize = 22.sp, modifier = Modifier.weight(1f))
                IconButton(onClick = { if (searchOpen) closeSearch() else searchOpen = true }) {
                    Icon(
                        if (searchOpen) Icons.Default.Close else Icons.Default.Search,
                        contentDescription = stringResource(if (searchOpen) R.string.batch_search_close else R.string.batch_search)
                    )
                }
            }

            if (!selection.active) OutlinedTextField(
                value = list.name,
                onValueChange = { model.rename(list, it) },
                label = { Text(stringResource(R.string.list_title_edit)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(8.dp))
            if (searchOpen) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    placeholder = {
                        Text(stringResource(R.string.batch_search_hint), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
                    modifier = Modifier.fillMaxWidth().focusRequester(searchFocus)
                )
                LaunchedEffect(searchFocus) { searchFocus.requestFocus() }
            }
            if (searchPending) LinearProgressIndicator(Modifier.fillMaxWidth())
            else if (term.isNotEmpty()) Text(stringResource(R.string.batch_matches, visible.size, words.size))
            else if (!selection.active) Text(stringResource(R.string.list_word_limit, words.size, MAX_WORDS_PER_LIST), fontSize = 16.sp)
            if (selection.active && term.isNotEmpty() && !searchPending) {
                val hidden = selection.snapshot().count { it !in visibleSet }
                if (hidden > 0) Text(stringResource(R.string.batch_hidden, hidden), style = MaterialTheme.typography.bodySmall)
            }
            Spacer(Modifier.height(6.dp))

            Box(Modifier.weight(1f).fillMaxWidth()) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    contentPadding = PaddingValues(bottom = if (selection.active) 8.dp else 88.dp)
                ) {
                    if (term.isNotEmpty() && !searchPending && visible.isEmpty()) item {
                        Text(stringResource(R.string.batch_no_matches), modifier = Modifier.padding(vertical = 12.dp))
                    }
                    items(visible.size, key = { visible[it] }) { row ->
                        val index = visible[row]
                        val word = words[index]
                        val checked = selection.selected(word)
                        val selectLabel = stringResource(R.string.batch_choose)
                        val interaction = if (selection.active) Modifier.toggleable(
                            value = checked, role = Role.Checkbox, onValueChange = { selection.toggle(word) }
                        ) else Modifier.combinedClickable(
                            onClick = { editingIdentity = System.identityHashCode(word); editingIndex = index },
                            onLongClickLabel = selectLabel,
                            onLongClick = { focus.clearFocus(); selection.begin(word) }
                        )
                        Card(
                            modifier = Modifier.fillMaxWidth().then(interaction),
                            colors = CardDefaults.cardColors(containerColor = wordStatusContainerColor(word.weight))
                        ) {
                            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                if (selection.active) {
                                    Icon(if (checked) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                                        contentDescription = null, modifier = Modifier.padding(end = 10.dp),
                                        tint = if (checked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                val transcriptionPart = if (!word.transcription.isNullOrBlank()) " [${word.transcription}]" else ""
                                Text(
                                    text = "${index + 1}. ${word.source}$transcriptionPart — ${word.translation}",
                                    fontSize = 15.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                if (!selection.active) IconButton(onClick = { deleteCards(setOf(word)) }) {
                                    Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.common_delete))
                                }
                            }
                        }
                    }
                }
                if (!selection.active) FloatingActionButton(
                    onClick = { showAddDialog = true },
                    modifier = Modifier.align(Alignment.BottomEnd)
                ) {
                    Icon(Icons.Default.Add, contentDescription = stringResource(R.string.word_add))
                }
            }

            Spacer(Modifier.height(12.dp))
            if (selection.active) {
                WordActions(
                    canSelectAll = !searchPending && visibleWords.any { !selection.selected(it) },
                    canAct = selection.count > 0,
                    onSelectAll = { focus.clearFocus(); selection.selectAll(visibleWords) },
                    onCopy = { focus.clearFocus(); transferCopy = true },
                    onMove = { focus.clearFocus(); transferCopy = false },
                    onDelete = {
                        focus.clearFocus()
                        val picked = selection.snapshot()
                        if (picked.size > 1) pendingDelete = picked
                        else if (picked.size == 1) deleteCards(picked)
                    }
                )
            } else Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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

    }

    pendingDelete?.let { picked ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text(stringResource(R.string.batch_delete_title, picked.size)) },
            text = { Text(stringResource(R.string.batch_delete_message, list.name)) },
            confirmButton = {
                TextButton(onClick = { pendingDelete = null; deleteCards(picked) }) {
                    Text(stringResource(R.string.common_delete), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text(stringResource(R.string.common_cancel)) } }
        )
    }

    transferCopy?.takeIf { selection.count > 0 }?.let { copy ->
        WordTransferDialog(
            source = list, lists = model.lists, count = selection.count, copy = copy,
            onDismiss = { transferCopy = null },
            onConfirm = { target, newName ->
                val result = model.transferWords(list, selection.snapshot(), target, newName, copy)
                val message = when (result.failure) {
                    TransferFailure.CAPACITY -> resources.getString(R.string.batch_limit, MAX_WORDS_PER_LIST)
                    TransferFailure.LANGUAGE -> resources.getString(R.string.batch_same_languages)
                    TransferFailure.NAME -> resources.getString(R.string.batch_name_required)
                    TransferFailure.EMPTY, TransferFailure.STALE -> resources.getString(R.string.batch_changed)
                    null -> resources.getString(if (copy) R.string.batch_copied else R.string.batch_moved,
                        result.count, result.destination?.name.orEmpty())
                }
                Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                if (result.failure == null) { selection.clear(); transferCopy = null }
            }
        )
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

    currentEdit?.let { current ->
        WordFormDialog(
            title = stringResource(R.string.word_edit),
            confirmLabel = stringResource(R.string.common_save),
            initialEnglish = current.source,
            initialTranscription = current.transcription.orEmpty(),
            initialRussian = current.translation,
            onConfirm = { english, transcription, russian ->
                model.edit(list, current, current.copy(source = english.trim(), translation = russian.trim(), transcription = transcription.trim()))
                dismissEditor()
            },
            onDismiss = { dismissEditor() }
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

private data class WordSearchResult(val words: List<Word>, val term: String, val indices: List<Int>)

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
    var english by rememberSaveable { mutableStateOf(initialEnglish) }
    var transcription by rememberSaveable { mutableStateOf(initialTranscription) }
    var russian by rememberSaveable { mutableStateOf(initialRussian) }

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

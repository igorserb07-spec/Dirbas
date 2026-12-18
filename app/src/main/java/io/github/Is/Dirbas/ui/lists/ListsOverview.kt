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
import androidx.compose.material.icons.filled.MoreVert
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
internal fun ListsOverview(
    model: ListsViewModel,
    selectedListId: Int?,
    onToggleSelect: (Int?) -> Unit,
    onOpen: (Int) -> Unit,
    onOpenProbability: (Int) -> Unit,
    onOpenCatalog: () -> Unit
) {
    val lists = model.lists
    var showCreateDialog by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val imported = withContext(Dispatchers.IO) { WordListIO.importFromUri(context, uri) }
                if (imported == null) {
                    io.github.Is.Dirbas.progress.ProgressStore.get(context).importError()
                    Toast.makeText(context, resources.getString(R.string.list_import_failed), Toast.LENGTH_LONG).show()
                } else {
                    val newList = model.importList(imported, resources.getString(R.string.list_import_default))
                    Toast.makeText(context, resources.getString(R.string.list_imported, newList.name), Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().padding(16.dp)) {
            // Шапка с кнопкой каталога
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(stringResource(R.string.lists_title), fontSize = 28.sp, style = MaterialTheme.typography.headlineMedium)
                OutlinedButton(onClick = onOpenCatalog) {
                    Text(stringResource(R.string.catalog_title))
                }
            }

            Spacer(Modifier.height(4.dp))
            Text(stringResource(R.string.lists_hint), fontSize = 12.sp)
            Spacer(Modifier.height(16.dp))

            if (lists.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(stringResource(R.string.lists_empty), fontSize = 15.sp, textAlign = TextAlign.Center)
                }
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 88.dp)) {
                    itemsIndexed(lists, key = { _, list -> list.id }) { _, list ->
                        val isSelected = list.id == selectedListId
                        Card(
                            modifier = Modifier.fillMaxWidth().clickable { onOpen(list.id) },
                            colors = CardDefaults.cardColors(
                                containerColor = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant
                            )
                        ) {
                            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                                    Text(list.name, fontSize = 18.sp)
                                    Text(stringResource(R.string.list_size, list.words.size), fontSize = 13.sp)
                                    if (isSelected) Surface(
                                        color = MaterialTheme.colorScheme.secondaryContainer,
                                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                        shape = MaterialTheme.shapes.small,
                                        modifier = Modifier.padding(top = 4.dp)
                                    ) {
                                        Text(stringResource(R.string.list_selected), fontSize = 12.sp,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp))
                                    }
                                }
                                var menu by remember { mutableStateOf(false) }
                                Box {
                                    IconButton(onClick = { menu = true }) {
                                        Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.list_actions, list.name))
                                    }
                                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                        DropdownMenuItem(
                                            text = { Text(stringResource(if (isSelected) R.string.list_unselect_training else R.string.list_select_training)) },
                                            onClick = { menu = false; onToggleSelect(if (isSelected) null else list.id) }
                                        )
                                        DropdownMenuItem(text = { Text(stringResource(R.string.distribution_title)) },
                                            onClick = { menu = false; onOpenProbability(list.id) })
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        FloatingActionButton(
            onClick = { showCreateDialog = true },
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp)
                .border(2.dp, MaterialTheme.colorScheme.onPrimaryContainer, FloatingActionButtonDefaults.shape)
        ) {
            Icon(Icons.Default.Add, contentDescription = stringResource(R.string.create_list))
        }
    }

    if (showCreateDialog) {
        CreateListDialog(
            // Теперь onCreate принимает три параметра: имя, исходный язык, язык перевода
            onCreate = { name, sourceLang, targetLang ->
                model.create(name, sourceLang, targetLang)
                showCreateDialog = false
            },
            onImportClick = {
                showCreateDialog = false
                importLauncher.launch(arrayOf("application/json"))
            },
            onDismiss = { showCreateDialog = false }
        )
    }
}

package io.github.Is.Dirbas.ui.lists

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.Is.Dirbas.MAX_WORDS_PER_LIST
import io.github.Is.Dirbas.R
import io.github.Is.Dirbas.WordList
import io.github.Is.Dirbas.sameLanguages

@Composable
internal fun WordActions(
    canSelectAll: Boolean,
    canAct: Boolean,
    onSelectAll: () -> Unit,
    onCopy: () -> Unit,
    onMove: () -> Unit,
    onDelete: () -> Unit
) {
    var menu by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = onSelectAll, enabled = canSelectAll, modifier = Modifier.weight(1f)) {
            Text(stringResource(R.string.batch_select_all_shown))
        }
        Box {
            Button(onClick = { menu = true }, enabled = canAct) { Text(stringResource(R.string.batch_actions)) }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text(stringResource(R.string.batch_copy)) },
                    onClick = { menu = false; onCopy() })
                DropdownMenuItem(text = { Text(stringResource(R.string.batch_move)) },
                    onClick = { menu = false; onMove() })
                DropdownMenuItem(text = { Text(stringResource(R.string.common_delete), color = MaterialTheme.colorScheme.error) },
                    onClick = { menu = false; onDelete() })
            }
        }
    }
}

@Composable
internal fun WordTransferDialog(
    source: WordList,
    lists: List<WordList>,
    count: Int,
    copy: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (target: WordList?, newName: String?) -> Unit
) {
    var selectedId by rememberSaveable { mutableStateOf<Int?>(null) }
    var createNew by rememberSaveable { mutableStateOf(false) }
    var name by rememberSaveable { mutableStateOf("") }
    val compatible = lists.filter { it !== source && sameLanguages(source, it) }
    val target = compatible.firstOrNull { it.id == selectedId && it.words.size + count <= MAX_WORDS_PER_LIST }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (copy) R.string.batch_copy_title else R.string.batch_move_title, count)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (createNew) {
                    OutlinedTextField(
                        value = name, onValueChange = { name = it }, singleLine = true,
                        label = { Text(stringResource(R.string.list_name)) },
                        modifier = Modifier.fillMaxWidth()
                    )
                    TextButton(onClick = { createNew = false }) { Text(stringResource(R.string.batch_choose_existing)) }
                } else {
                    Text(stringResource(R.string.batch_same_languages), style = MaterialTheme.typography.bodySmall)
                    if (compatible.isEmpty()) Text(stringResource(R.string.batch_no_targets))
                    if (compatible.isNotEmpty()) LazyColumn(
                        modifier = Modifier.heightIn(max = 220.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        items(compatible, key = { it.id }) { destination ->
                            val fits = destination.words.size + count <= MAX_WORDS_PER_LIST
                            val current = destination.id == selectedId
                            TextButton(onClick = { selectedId = destination.id }, enabled = fits,
                                modifier = Modifier.fillMaxWidth()) {
                                Column(Modifier.fillMaxWidth()) {
                                    Text(destination.name)
                                    Text(stringResource(when {
                                        !fits -> R.string.batch_target_full
                                        current -> R.string.batch_target_selected
                                        else -> R.string.list_size
                                    }, destination.words.size), style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                    OutlinedButton(onClick = { createNew = true }) { Text(stringResource(R.string.batch_new_list)) }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = count > 0 && (if (createNew) name.isNotBlank() else target != null),
                onClick = { if (createNew) onConfirm(null, name.trim()) else target?.let { onConfirm(it, null) } }
            ) { Text(stringResource(if (copy) R.string.batch_copy_button else R.string.batch_move_button)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) } }
    )
}

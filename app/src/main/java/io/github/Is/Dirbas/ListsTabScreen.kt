package io.github.Is.Dirbas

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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun ListsTabScreen(
    selectedListId: Int?,
    onSelectList: (Int?) -> Unit,
    onListDeleted: (Int) -> Unit
) {
    var openedListId by rememberSaveable { mutableStateOf<Int?>(null) }
    var probabilityListId by rememberSaveable { mutableStateOf<Int?>(null) }
    var showCatalog by remember { mutableStateOf(false) } // Для каталога

    val openedList = openedListId?.let { WordListRepository.getById(it) }
    val probabilityList = probabilityListId?.let { WordListRepository.getById(it) }

    when {
        showCatalog -> CatalogScreen(onBack = { showCatalog = false })

        probabilityList != null -> ProbabilitySettingsScreen(
            list = probabilityList,
            onBack = { probabilityListId = null }
        )
        openedList != null -> WordDetailScreen(
            list = openedList,
            onBack = { openedListId = null },
            onDeleted = {
                val id = openedList.id
                WordListRepository.remove(openedList)
                openedListId = null
                onListDeleted(id)
            }
        )
        else -> ListsOverview(
            selectedListId = selectedListId,
            onToggleSelect = onSelectList,
            onOpen = { openedListId = it },
            onOpenProbability = { probabilityListId = it },
            onOpenCatalog = { showCatalog = true }
        )
    }
}

@Composable
fun ListsOverview(
    selectedListId: Int?,
    onToggleSelect: (Int?) -> Unit,
    onOpen: (Int) -> Unit,
    onOpenProbability: (Int) -> Unit,
    onOpenCatalog: () -> Unit
) {
    val lists = WordListRepository.lists
    var showCreateDialog by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val imported = withContext(Dispatchers.IO) { WordListIO.importFromUri(context, uri) }
                if (imported == null) {
                    Toast.makeText(context, "Проверьте JSON, название и пары слов. Допустимо до 20 000 слов и до 8 МиБ.", Toast.LENGTH_LONG).show()
                } else {
                    val newList = WordList(
                        id = WordListRepository.nextId(),
                        name = imported.name.ifBlank { "Импортированный список" },
                        words = mutableStateListOf<Word>().apply {
                            addAll(imported.words.map {
                                Word(
                                    source = it.source,
                                    translation  = it.translation,
                                    transcription = it.transcription.orEmpty(),
                                    weight = WEIGHT_START
                                )
                            })
                        },
                        sourceLang = imported.sourceLang,
                        targetLang = imported.targetLang
                    )
                    WordListRepository.add(newList)
                    Toast.makeText(context, "Импортировано: ${newList.name}", Toast.LENGTH_SHORT).show()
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
                Text("Мои списки", fontSize = 28.sp, style = MaterialTheme.typography.headlineMedium)
                OutlinedButton(onClick = onOpenCatalog) {
                    Text("Каталог")
                }
            }

            Spacer(Modifier.height(4.dp))
            Text("Отметьте список для тренировки, нажмите на карточку — чтобы редактировать слова", fontSize = 12.sp)
            Spacer(Modifier.height(16.dp))

            if (lists.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("Списков пока нет.\nНажмите «+», чтобы создать первый.", fontSize = 15.sp, textAlign = TextAlign.Center)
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
                                Checkbox(checked = isSelected, onCheckedChange = { onToggleSelect(if (isSelected) null else list.id) })
                                Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                                    Text(list.name, fontSize = 18.sp)
                                    Text("Слов: ${list.words.size}", fontSize = 13.sp)
                                    if (isSelected) Text("✓ выбран для тренировки", fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)
                                }
                                IconButton(onClick = { onOpenProbability(list.id) }) {
                                    Icon(Icons.Default.Build, contentDescription = "Распределение", tint = MaterialTheme.colorScheme.primary)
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
            Icon(Icons.Default.Add, contentDescription = "Создать список")
        }
    }

    if (showCreateDialog) {
        CreateListDialog(
            // Теперь onCreate принимает три параметра: имя, исходный язык, язык перевода
            onCreate = { name, sourceLang, targetLang ->
                val newList = WordList(
                    id = WordListRepository.nextId(),
                    name = name.trim(),
                    sourceLang = sourceLang, // Передаем выбранный язык слова
                    targetLang = targetLang  // Передаем выбранный язык перевода
                )
                WordListRepository.add(newList)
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

@Composable
fun WordDetailScreen(
    list: WordList,
    onBack: () -> Unit,
    onDeleted: () -> Unit
) {
    BackHandler { onBack() }

    DisposableEffect(list) { onDispose { WordListRepository.flush() } }
    var showAddDialog by remember { mutableStateOf(false) }
    var editingWord by remember { mutableStateOf<Word?>(null) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    val context = LocalContext.current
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
                    Toast.makeText(context, if (ok) "Список сохранён" else "Не удалось проверить сохранённый файл", Toast.LENGTH_SHORT).show()
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: IllegalArgumentException) {
                    Toast.makeText(context, e.message ?: "Список не подходит для экспорта", Toast.LENGTH_LONG).show()
                } catch (_: Exception) {
                    Toast.makeText(context, "Не удалось сохранить список", Toast.LENGTH_SHORT).show()
                } finally { preparingExport = false }
            }
        } else preparingExport = false
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад") }
                Text("Слова списка", fontSize = 22.sp)
            }

            OutlinedTextField(
                value = list.name,
                onValueChange = { WordListRepository.rename(list, it) },
                label = { Text("Название списка") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(12.dp))
            Text("Слова: ${list.words.size} / $MAX_WORDS_PER_LIST", fontSize = 16.sp)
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
                                WordListRepository.edit(list, word, null)
                            }) {
                                Icon(Icons.Default.Delete, contentDescription = "Удалить")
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
                                Toast.makeText(context, e.message ?: "Список не подходит для экспорта", Toast.LENGTH_LONG).show()
                            } catch (_: Exception) {
                                pendingExport = null
                                Toast.makeText(context, "Не удалось подготовить список к экспорту", Toast.LENGTH_SHORT).show()
                            } finally {
                                if (pendingExport == null) preparingExport = false
                            }
                        }
                    },
                    enabled = !preparingExport,
                    modifier = Modifier.weight(1f)
                ) { Text("Экспорт") }

                OutlinedButton(
                    onClick = { showDeleteConfirm = true },
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.weight(1f)
                ) { Text("Удалить список") }
            }
        }

        FloatingActionButton(onClick = { showAddDialog = true }, modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp)) {
            Icon(Icons.Default.Add, contentDescription = "Добавить слово")
        }
    }

    if (showAddDialog) {
        val atLimit = list.words.size >= MAX_WORDS_PER_LIST
        WordFormDialog(
            title = "Новое слово",
            confirmLabel = "Добавить",
            initialEnglish = "", initialTranscription = "", initialRussian = "",
            confirmBlockedReason = if (atLimit) "Достигнут лимит: $MAX_WORDS_PER_LIST слов в списке. Удалите слово или создайте другой список." else null,
            onConfirm = { english, transcription, russian ->
                if (list.words.size < MAX_WORDS_PER_LIST) {
                    val countBefore = list.words.size
                    WordListRepository.insert(list, Word(english.trim(), russian.trim(), transcription.trim()))
                    if (list.words.size > countBefore) showAddDialog = false
                }
            },
            onDismiss = { showAddDialog = false }
        )
    }

    editingWord?.let { current ->
        WordFormDialog(
            title = "Редактировать слово",
            confirmLabel = "Сохранить",
            initialEnglish = current.source,
            initialTranscription = current.transcription.orEmpty(),
            initialRussian = current.translation,
            onConfirm = { english, transcription, russian ->
                WordListRepository.edit(list, current, current.copy(source = english.trim(), translation = russian.trim(), transcription = transcription.trim()))
                editingWord = null
            },
            onDismiss = { editingWord = null }
        )
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Удалить список?") },
            text = { Text("«${list.name}» и все ${list.words.size} слов будут удалены. Это действие нельзя отменить.") },
            confirmButton = {
                TextButton(onClick = { showDeleteConfirm = false; onDeleted() }) {
                    Text("Удалить", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { showDeleteConfirm = false }) { Text("Отмена") } }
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
                OutlinedTextField(value = english, onValueChange = { english = it }, label = { Text("Слово(оригинал)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(value = transcription, onValueChange = { transcription = it }, label = { Text("Транскрипция (не обязательно)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(value = russian, onValueChange = { russian = it }, label = { Text("Перевод") }, singleLine = true, modifier = Modifier.fillMaxWidth())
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
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } }
    )
}

@Composable
fun ProbabilitySettingsScreen(list: WordList, onBack: () -> Unit) {
    BackHandler { onBack() }
    val currentMode = list.distributionMode
    val scroll = rememberScrollState()

    Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад") }
            Text("Распределение", fontSize = 22.sp)
        }

        Text("Определяет, насколько часто слова выпадают при тренировке", fontSize = 13.sp)
        Spacer(Modifier.height(16.dp))

        ModeOption(
            title = "Куча", description = "Все слова выпадают с одинаковой вероятностью.",
            selected = currentMode == DistributionMode.PILE,
            onClick = { WordListRepository.mode(list, DistributionMode.PILE) }
        )
        Spacer(Modifier.height(10.dp))
        ModeOption(
            title = "Одноразовый (Экзамен)",
            description = "Слова выпадают в случайном порядке ровно по одному разу. Тренировка завершится, когда закончатся слова.",
            selected = currentMode == DistributionMode.ONE_TIME,
            onClick = { WordListRepository.mode(list, DistributionMode.ONE_TIME) }
        )
        Spacer(Modifier.height(10.dp))
        ModeOption(
            title = "Прогрессивная", description = "Недавно добавленные слова выпадают чаще.",
            selected = currentMode == DistributionMode.PROGRESSIVE,
            onClick = { WordListRepository.mode(list, DistributionMode.PROGRESSIVE) }
        )
        Spacer(Modifier.height(10.dp))
        ModeOption(
            title = "Динамическая", description = "Вес слова меняется по результатам ответов:\nУгаданные слова выпадают реже",
            selected = currentMode == DistributionMode.ADAPTIVE,
            onClick = { WordListRepository.mode(list, DistributionMode.ADAPTIVE) }
        )

        Spacer(Modifier.height(24.dp))
        Text("Всего слов: ${list.words.size}", fontSize = 13.sp)

        if (currentMode == DistributionMode.ADAPTIVE) {
            Spacer(Modifier.height(16.dp))
            OutlinedButton(
                onClick = {
                    WordListRepository.reset(list)
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Сбросить все веса") }
        }
    }
}

@Composable
private fun ModeOption(title: String, description: String, selected: Boolean, onClick: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().clickable { onClick() },
        colors = CardDefaults.cardColors(containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.Top) {
            RadioButton(selected = selected, onClick = onClick)
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(title, fontSize = 17.sp)
                Spacer(Modifier.height(4.dp))
                Text(description, fontSize = 13.sp)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CreateListDialog(
    onCreate: (name: String, sourceLang: String, targetLang: String) -> Unit,
    onImportClick: () -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf("") }

    // Словарь доступных языков (можно расширять)
    val languages = listOf(
        "en" to "Английский",
        "ru" to "Русский",
        "de" to "Немецкий",
        "zh" to "Китайский",
        "fr" to "Французский"
    )

    var sourceLang by remember { mutableStateOf("en") }
    var targetLang by remember { mutableStateOf("ru") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Новый список") },
        text = {
            Column {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Название") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(16.dp))

                // Выбор языка слова (что показываем в вопросе)
                Text("Язык слова:", fontSize = 12.sp)
                LanguageDropdown(
                    selectedLang = sourceLang,
                    languages = languages,
                    onLangSelected = { sourceLang = it }
                )

                Spacer(Modifier.height(8.dp))

                // Выбор языка перевода (что вводит пользователь)
                Text("Язык перевода:", fontSize = 12.sp)
                LanguageDropdown(
                    selectedLang = targetLang,
                    languages = languages,
                    onLangSelected = { targetLang = it }
                )

                Spacer(Modifier.height(16.dp))
                Text("или", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = onImportClick, modifier = Modifier.fillMaxWidth()) {
                    Text("Импортировать из файла")
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onCreate(name, sourceLang, targetLang) },
                enabled = name.isNotBlank()
            ) { Text("Создать") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Отмена") }
        }
    )
}

// Вспомогательный компонент для выпадающего списка
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LanguageDropdown(
    selectedLang: String,
    languages: List<Pair<String, String>>,
    onLangSelected: (String) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val selectedName = languages.find { it.first == selectedLang }?.second ?: selectedLang

    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = it }
    ) {
        OutlinedTextField(
            value = selectedName,
            onValueChange = {},
            readOnly = true,
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier.menuAnchor().fillMaxWidth()
        )
        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            languages.forEach { (code, langName) ->
                DropdownMenuItem(
                    text = { Text(langName) },
                    onClick = {
                        onLangSelected(code)
                        expanded = false
                    }
                )
            }
        }
    }
}

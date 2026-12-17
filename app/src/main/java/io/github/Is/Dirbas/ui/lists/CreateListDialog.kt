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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CreateListDialog(
    onCreate: (name: String, sourceLang: String, targetLang: String) -> Unit,
    onImportClick: () -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf("") }

    // Словарь доступных языков (можно расширять)
    val languages = listOf(
        "en" to stringResource(R.string.lang_en),
        "ru" to stringResource(R.string.lang_ru),
        "de" to stringResource(R.string.lang_de),
        "zh" to stringResource(R.string.lang_zh),
        "fr" to stringResource(R.string.lang_fr)
    )

    var sourceLang by remember { mutableStateOf("en") }
    var targetLang by remember { mutableStateOf("ru") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.list_new)) },
        text = {
            Column {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.list_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(16.dp))

                // Выбор языка слова (что показываем в вопросе)
                Text(stringResource(R.string.language_word), fontSize = 12.sp)
                LanguageDropdown(
                    selectedLang = sourceLang,
                    languages = languages,
                    onLangSelected = { sourceLang = it }
                )

                Spacer(Modifier.height(8.dp))

                // Выбор языка перевода (что вводит пользователь)
                Text(stringResource(R.string.language_translation), fontSize = 12.sp)
                LanguageDropdown(
                    selectedLang = targetLang,
                    languages = languages,
                    onLangSelected = { targetLang = it }
                )

                Spacer(Modifier.height(16.dp))
                Text(stringResource(R.string.common_or), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = onImportClick, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.list_import))
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onCreate(name, sourceLang, targetLang) },
                enabled = name.isNotBlank()
            ) { Text(stringResource(R.string.common_create)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) }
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

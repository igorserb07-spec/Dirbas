package io.github.Is.Dirbas

import androidx.compose.ui.res.stringResource

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Settings are rendered from the DataStore state owned by the activity. */
@Composable
fun SettingsTabScreen(
    darkTheme: Boolean,
    onThemeChange: (Boolean) -> Unit,
    autoAdvance: Boolean,
    onAutoAdvanceChange: (Boolean) -> Unit
) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Text(stringResource(R.string.tab_settings), fontSize = 28.sp, style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(24.dp))

        // Одна карточка = одна настройка. Разметка повторяется, но
        // выносить её в отдельный composable ради двух экземпляров
        // преждевременно: если появится третья настройка — извлечём
        // SettingRow(title, subtitle, checked, onCheckedChange).
        Card {
            Row(
                Modifier.fillMaxWidth().padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.settings_dark), fontSize = 18.sp)
                    Text(stringResource(R.string.settings_dark_description), fontSize = 13.sp)
                }
                Switch(checked = darkTheme, onCheckedChange = onThemeChange)
            }
        }

        Spacer(Modifier.height(12.dp))

        Card {
            Row(
                Modifier.fillMaxWidth().padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.settings_auto_advance), fontSize = 18.sp)
                    Text(stringResource(R.string.settings_auto_advance_description), fontSize = 13.sp)
                }
                Switch(checked = autoAdvance, onCheckedChange = onAutoAdvanceChange)
            }
        }

        Spacer(Modifier.height(24.dp))
        BackupActions()
    }
}
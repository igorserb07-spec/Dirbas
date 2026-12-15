package io.github.Is.Dirbas

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Вкладка «Настройки» - два переключателя: тема и автопереход.
 *
 * ## Stateless-контракт
 * Функция не хранит состояние и не пишет в [AppSettings] сама. Текущие
 * значения приходят сверху, изменения уходят через колбэки. Запись в
 * SharedPreferences делает вызывающий (`App` в `MainActivity.kt`) -
 * там же, где читает. Это позволяет:
 *  - использовать экран в превью/тестах без реального хранилища;
 *  - не плодить два источника истины (state в App и prefs в AppSettings);
 *  - менять место хранения настроек, не трогая UI.
 *
 * @param darkTheme          текущее значение темы.
 * @param onThemeChange      вызывается при переключении Switch'а темы.
 * @param autoAdvance        текущее значение автоперехода.
 * @param onAutoAdvanceChange вызывается при переключении Switch'а автоперехода.
 */
@Composable
fun SettingsTabScreen(
    darkTheme: Boolean,
    onThemeChange: (Boolean) -> Unit,
    autoAdvance: Boolean,
    onAutoAdvanceChange: (Boolean) -> Unit
) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Text("Настройки", fontSize = 28.sp, style = MaterialTheme.typography.headlineMedium)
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
                    Text("Тёмная тема", fontSize = 18.sp)
                    Text("Использовать тёмную цветовую схему", fontSize = 13.sp)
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
                    Text("Автопереход при правильном ответе", fontSize = 18.sp)
                    Text("Сразу открывать следующее слово после верного ответа", fontSize = 13.sp)
                }
                Switch(checked = autoAdvance, onCheckedChange = onAutoAdvanceChange)
            }
        }

        Spacer(Modifier.height(24.dp))
        BackupActions()
    }
}
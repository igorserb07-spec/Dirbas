package io.github.Is.Dirbas

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp

/**
 * Единственная [ComponentActivity] приложения.
 *
 * Отвечает за инициализацию глобальных синглтонов-репозиториев
 * ([WordListRepository], [AppSettings]) до первого обращения UI к их данным,
 * после чего передаёт управление корневому composable [App].
 *
 * Вся бизнес-логика и навигация вынесены в Compose-слой - Activity
 * остаётся максимально «тонкой» (см. Single-Activity Architecture).
 */
class MainActivity : ComponentActivity() {
    override fun onStop() {
        WordListRepository.flush()
        super.onStop()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Инициализируем репозиторий списков слов (загрузка из persistent-хранилища).
        WordListRepository.init(applicationContext)
        // Инициализируем настройки приложения (SharedPreferences-обёртка).
        // Делается именно здесь, чтобы значения были доступны до первого
        // вызова App() и до чтения свойств в remember { ... }.
        AppSettings.init(applicationContext)   // ← добавили
        setContent { App() } //точка входа
    }
}

/**
 * Корневой composable приложения.
 *
 * Содержит:
 *  - тему Material 3 (светлая/тёмная);
 *  - нижнюю навигацию между тремя вкладками: «Тренировка», «Списки», «Настройки»;
 *  - хостинг содержимого активной вкладки через [Scaffold].
 *
 * ## Управление состоянием
 *
 * Начальные значения UI-состояния берутся из [AppSettings] (SharedPreferences).
 * При пересоздании Activity (например, поворот экрана) функция вызывается заново
 * и снова читает актуальные значения из хранилища - поэтому здесь достаточно
 * `remember`, а не `rememberSaveable` для настроек. Для `currentTab` используется
 * `rememberSaveable`, чтобы сохранить выбранную вкладку между пересозданиями.
 *
 * Каждое изменение, затрагивающее настройки ([darkTheme], [autoAdvance],
 * [selectedListId]), синхронно пишется обратно в [AppSettings].
 */
    @Composable
    fun App() {
    // Тема оформления. Источник истины - SharedPreferences, кэшируем в State
    // для перерисовки при изменении.
        var darkTheme by remember { mutableStateOf(AppSettings.darkTheme) }
    // Индекс активной вкладки. Сохраняется системой (rememberSaveable),
    // чтобы переживать пересоздание Activity.
        var currentTab by rememberSaveable { mutableStateOf(0) }
    // Идентификатор выбранного пользователем списка слов. null означает
    // «список не выбран» (используется значение по умолчанию в TrainingTabScreen).
        var selectedListId by remember { mutableStateOf(AppSettings.selectedListId) }
    // Флаг автоматического перехода к следующему слову после ответа.
        var autoAdvance by remember { mutableStateOf(AppSettings.autoAdvance) }
        var reverseMode by remember { mutableStateOf(AppSettings.reverseMode) }
        var audioDictation by remember { mutableStateOf(AppSettings.audioDictation) }

        MaterialTheme(
            colorScheme = if (darkTheme) darkColorScheme() else lightColorScheme()
        ) {
            if (WordListRepository.busy) {
                Text("Загрузка списков…")
                return@MaterialTheme
            }
            val storageError = WordListRepository.storageError
            if (storageError != null) {
                DataRecoveryScreen(storageError)
                return@MaterialTheme
            }

            val training = rememberTraining(selectedListId?.let(WordListRepository::getById), audioDictation)
            val hideNavigation = currentTab == 0 && WindowInsets.ime.getBottom(LocalDensity.current) > 0
            Scaffold(
                // Нижняя панель навигации по трём основным разделам приложения.
                bottomBar = {
                    if (!hideNavigation) NavigationBar {
                        NavigationBarItem(
                            selected = currentTab == 0,
                            onClick = { currentTab = 0 },
                            icon = { Icon(Icons.Default.PlayArrow, contentDescription = "Тренировка") },
                            label = { Text("Тренировка") }
                        )
                        NavigationBarItem(
                            selected = currentTab == 1,
                            onClick = { currentTab = 1 },
                            icon = { Icon(Icons.AutoMirrored.Filled.List, contentDescription = "Списки") },
                            label = { Text("Списки") }
                        )
                        NavigationBarItem(
                            selected = currentTab == 2,
                            onClick = { currentTab = 2 },
                            icon = { Icon(Icons.Default.Settings, contentDescription = "Настройки") },
                            label = { Text("Настройки") }
                        )
                    }
                }
            ) { innerPadding ->
                // Контейнер для содержимого активной вкладки.
                // padding(innerPadding) обязателен: иначе контент будет
                // перекрываться системными барами и нижней навигацией.
                Box(Modifier.fillMaxSize().padding(innerPadding).consumeWindowInsets(innerPadding)) {
                    when (currentTab) {
                        // Вкладка «Тренировка»
                        // Получает активный список и флаг автоперехода как
                        // read-only параметры; изменения настроек здесь не пишутся.
                        0 -> TrainingTabScreen(
                            training = training,
                            selectedListId = selectedListId,
                            autoAdvance = autoAdvance,
                            audioDictation = audioDictation,
                            onAudioDictationChange = {
                                audioDictation = it
                                AppSettings.audioDictation = it
                            },
                            reverseMode = reverseMode,
                            onReverseModeChange = {
                                reverseMode = it
                                AppSettings.reverseMode = it // сохраняем
                            }
                        )
                        // Вкладка «Списки»
                        // Позволяет выбрать активный список и удалять списки.
                        1 -> ListsTabScreen(
                            selectedListId = selectedListId,
                            onSelectList = { newId ->
                                // Обновляем локальный state (для немедленной
                                // перерисовки) и синхронизируем с настройками,
                                // чтобы выбор сохранился между запусками.
                                selectedListId = newId
                                AppSettings.selectedListId = newId   // ← сохраняем
                            },
                            onListDeleted = { deletedId ->
                                // Если удалили список, который сейчас выбран,
                                // сбрасываем выбор - иначе TrainingTabScreen
                                // будет ссылаться на несуществующий id.
                                if (selectedListId == deletedId) {
                                    selectedListId = null
                                    AppSettings.selectedListId = null
                                }
                            }
                        )
                        // Вкладка «Настройки»
                        // Двусторонняя синхронизация: UI-состояние ↔ SharedPreferences.
                        2 -> SettingsTabScreen(
                            darkTheme = darkTheme,
                            onThemeChange = {
                                darkTheme = it
                                AppSettings.darkTheme = it
                            },
                            autoAdvance = autoAdvance,
                            onAutoAdvanceChange = {
                                autoAdvance = it
                                AppSettings.autoAdvance = it
                            }
                        )
                    }
                }
            }
        }
    }
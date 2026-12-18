package io.github.Is.Dirbas

import io.github.Is.Dirbas.ui.lists.ListsTabScreen
import io.github.Is.Dirbas.progress.ProgressStore
import io.github.Is.Dirbas.progress.ProgressScreen
import androidx.compose.material.icons.filled.BarChart
import io.github.Is.Dirbas.ui.training.TrainingTabScreen
import io.github.Is.Dirbas.ui.training.TrainingViewModel
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import java.io.IOException
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val listsModel by viewModels<ListsViewModel> {
        viewModelFactory { initializer { ListsViewModel(WordListRepository) } }
    }
    private val trainingModel by viewModels<TrainingViewModel> {
        viewModelFactory { initializer { TrainingViewModel(WordListRepository, createSavedStateHandle(), ProgressStore.get(applicationContext)) } }
    }

    override fun onStop() {
        WordListRepository.flush()
        super.onStop()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WordListRepository.init(applicationContext)
        setContent { App() }
    }

    private fun writeSettings(change: suspend () -> Unit) {
        lifecycleScope.launch {
            try {
                change()
            } catch (_: IOException) {
                Toast.makeText(this@MainActivity, R.string.settings_save_error, Toast.LENGTH_LONG).show()
            }
        }
    }

    @Composable
    private fun App() {
        var settings by remember { mutableStateOf<Settings?>(null) }
        var failed by remember { mutableStateOf(false) }
        var attempt by remember { mutableIntStateOf(0) }
        var currentTab by rememberSaveable { mutableIntStateOf(0) }
        LaunchedEffect(attempt) {
            failed = false
            try {
                AppSettings.observe(applicationContext).collect { settings = it }
            } catch (_: IOException) {
                failed = true
            }
        }
        val current = settings
        MaterialTheme(colorScheme = if (current?.darkTheme == true) darkColorScheme() else lightColorScheme()) {
            val storageError = WordListRepository.storageError
            if (storageError != null) {
                DataRecoveryScreen(storageError)
                return@MaterialTheme
            }
            if (failed) {
                Column {
                    Text(stringResource(R.string.settings_load_error))
                    Button(onClick = { attempt++ }) { Text(stringResource(R.string.settings_retry)) }
                }
                return@MaterialTheme
            }
            if (current == null || WordListRepository.busy) {
                Text(stringResource(R.string.loading_lists))
                return@MaterialTheme
            }

            val list = current.selectedListId?.let(listsModel::getById)
            val key = remember(list, list?.words?.toList(), list?.distributionMode, current.audioDictation) {
                list?.trainingKey(current.audioDictation)
            }
            SideEffect { trainingModel.bind(key) }
            val hideNavigation = currentTab == 0 && WindowInsets.ime.getBottom(LocalDensity.current) > 0
            Scaffold(bottomBar = {
                if (!hideNavigation) NavigationBar {
                    val icons = listOf(Icons.Default.PlayArrow, Icons.AutoMirrored.Filled.List, Icons.Default.Settings, Icons.Default.BarChart)
                    val labels = listOf(R.string.tab_training, R.string.tab_lists, R.string.tab_settings, R.string.progress_tab)
                    labels.forEachIndexed { i, label ->
                        val name = stringResource(label)
                        NavigationBarItem(
                            selected = currentTab == i,
                            onClick = { currentTab = i },
                            icon = { Icon(icons[i], contentDescription = name) },
                            label = { Text(name) }
                        )
                    }
                }
            }) { innerPadding ->
                Box(Modifier.fillMaxSize().padding(innerPadding).consumeWindowInsets(innerPadding)) {
                    when (currentTab) {
                        0 -> TrainingTabScreen(
                            model = trainingModel,
                            list = list,
                            trainingKey = key,
                            autoAdvance = current.autoAdvance,
                            audioDictation = current.audioDictation,
                            onAudioDictationChange = { writeSettings { AppSettings.set(applicationContext, AppSettings.audioDictation, it) } },
                            reverseMode = current.reverseMode,
                            onReverseModeChange = { writeSettings { AppSettings.set(applicationContext, AppSettings.reverseMode, it) } }
                        )
                        1 -> ListsTabScreen(
                            model = listsModel,
                            selectedListId = current.selectedListId,
                            onSelectList = { writeSettings { AppSettings.set(applicationContext, AppSettings.selectedListId, it) } },
                            onListDeleted = { id -> writeSettings { AppSettings.clearSelectionIf(applicationContext, id) } }
                        )
                        3 -> ProgressScreen(ProgressStore.get(applicationContext), current.dailyGoal) {
                            writeSettings { AppSettings.set(applicationContext, AppSettings.dailyGoal, it) }
                        }
                        2 -> SettingsTabScreen(
                            darkTheme = current.darkTheme,
                            onThemeChange = { writeSettings { AppSettings.set(applicationContext, AppSettings.darkTheme, it) } },
                            autoAdvance = current.autoAdvance,
                            onAutoAdvanceChange = { writeSettings { AppSettings.set(applicationContext, AppSettings.autoAdvance, it) } }
                        )
                    }
                }
            }
        }
    }
}
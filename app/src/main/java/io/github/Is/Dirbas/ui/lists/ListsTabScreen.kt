package io.github.Is.Dirbas.ui.lists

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

@Composable
internal fun ListsTabScreen(
    model: ListsViewModel,
    selectedListId: Int?,
    onSelectList: (Int?) -> Unit,
    onListDeleted: (Int) -> Unit
) {
    var openedListId by rememberSaveable { mutableStateOf<Int?>(null) }
    var probabilityListId by rememberSaveable { mutableStateOf<Int?>(null) }
    var showCatalog by remember { mutableStateOf(false) } // Для каталога

    val openedList = openedListId?.let { model.getById(it) }
    val probabilityList = probabilityListId?.let { model.getById(it) }

    val context = LocalContext.current
    val resources = androidx.compose.ui.platform.LocalResources.current
    val snackbars = remember { SnackbarHostState() }
    val undo = model.pendingUndo
    LaunchedEffect(undo) {
        if (undo != null) {
            val result = snackbars.showSnackbar(
                message = resources.getString(R.string.batch_deleted, undo.removed.size),
                actionLabel = resources.getString(R.string.batch_undo),
                withDismissAction = true, duration = SnackbarDuration.Long
            )
            if (!model.finishUndo(undo, result == SnackbarResult.ActionPerformed)) {
                Toast.makeText(context, R.string.batch_undo_unavailable, Toast.LENGTH_LONG).show()
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        when {
        showCatalog -> CatalogScreen(repository = model, onBack = { showCatalog = false })

        probabilityList != null -> ProbabilitySettingsScreen(
            repository = model,
            list = probabilityList,
            onBack = { probabilityListId = null }
        )
        openedList != null -> WordDetailScreen(
            model = model,
            list = openedList,
            onBack = { openedListId = null },
            onDeleted = {
                val id = openedList.id
                model.remove(openedList)
                openedListId = null
                onListDeleted(id)
            }
        )
        else -> ListsOverview(
            model = model,
            selectedListId = selectedListId,
            onToggleSelect = onSelectList,
            onOpen = { openedListId = it },
            onOpenProbability = { probabilityListId = it },
            onOpenCatalog = { showCatalog = true }
        )
    }
    SnackbarHost(snackbars, Modifier.align(Alignment.BottomCenter))
    }
}

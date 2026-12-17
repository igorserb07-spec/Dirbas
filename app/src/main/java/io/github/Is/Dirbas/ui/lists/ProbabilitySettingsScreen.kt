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

@Composable
internal fun ProbabilitySettingsScreen(list: WordList, onBack: () -> Unit, repository: ListRepository = WordListRepository) {
    BackHandler { onBack() }
    val currentMode = list.distributionMode
    val scroll = rememberScrollState()

    Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back)) }
            Text(stringResource(R.string.distribution_title), fontSize = 22.sp)
        }

        Text(stringResource(R.string.distribution_hint), fontSize = 13.sp)
        Spacer(Modifier.height(16.dp))

        ModeOption(
            title = stringResource(R.string.distribution_random), description = stringResource(R.string.distribution_random_info),
            selected = currentMode == DistributionMode.PILE,
            onClick = { repository.mode(list, DistributionMode.PILE) }
        )
        Spacer(Modifier.height(10.dp))
        ModeOption(
            title = stringResource(R.string.distribution_once),
            description = stringResource(R.string.distribution_once_info),
            selected = currentMode == DistributionMode.ONE_TIME,
            onClick = { repository.mode(list, DistributionMode.ONE_TIME) }
        )
        Spacer(Modifier.height(10.dp))
        ModeOption(
            title = stringResource(R.string.distribution_progressive), description = stringResource(R.string.distribution_progressive_info),
            selected = currentMode == DistributionMode.PROGRESSIVE,
            onClick = { repository.mode(list, DistributionMode.PROGRESSIVE) }
        )
        Spacer(Modifier.height(10.dp))
        ModeOption(
            title = stringResource(R.string.distribution_adaptive), description = stringResource(R.string.distribution_adaptive_info),
            selected = currentMode == DistributionMode.ADAPTIVE,
            onClick = { repository.mode(list, DistributionMode.ADAPTIVE) }
        )

        Spacer(Modifier.height(24.dp))
        Text(stringResource(R.string.distribution_total, list.words.size), fontSize = 13.sp)

        if (currentMode == DistributionMode.ADAPTIVE) {
            Spacer(Modifier.height(16.dp))
            OutlinedButton(
                onClick = {
                    repository.reset(list)
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text(stringResource(R.string.distribution_reset)) }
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

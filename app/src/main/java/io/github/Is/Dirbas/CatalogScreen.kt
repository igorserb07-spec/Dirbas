package io.github.Is.Dirbas

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import android.widget.Toast
import androidx.compose.runtime.remember
import androidx.compose.ui.text.style.TextAlign

@Composable
internal fun CatalogScreen(repository: ListRepository, onBack: () -> Unit) {
    BackHandler { onBack() }
    val context = LocalContext.current
    val resources = LocalResources.current

    // Демо-данные. В будущем этот список будет приходить из сети (например, из API твоего вуза).
    val catalogCourses = remember {
        PublicCatalog.getCourses() + BmstuCatalog.getCourses()
    }

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.common_back))
            }
            Text(stringResource(R.string.catalog_programs), fontSize = 22.sp)
        }

        Spacer(Modifier.height(8.dp))
        Text(
            stringResource(R.string.catalog_explanation),
            fontSize = 14.sp,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
        )
        Spacer(Modifier.height(16.dp))

        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(bottom = 32.dp)
        ) {
            items(catalogCourses) { course ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text(
                            course.title,
                            fontSize = 18.sp,
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            stringResource(R.string.catalog_author, course.author),
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(course.description, fontSize = 14.sp)

                        Spacer(Modifier.height(12.dp))

                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(stringResource(R.string.list_size, course.words.size), fontSize = 12.sp)

                            Button(onClick = {
                                // Логика скачивания: глубокое копирование, чтобы не изменить оригинал
                                val newList = WordList(
                                    id = repository.nextId(),
                                    name = course.title,
                                    words = mutableStateListOf<Word>().apply {
                                        addAll(course.words.map { it.copy() })
                                    },
                                    sourceLang = course.sourceLang,
                                    targetLang = course.targetLang
                                )
                                repository.add(newList)

                                Toast.makeText(
                                    context,
                                    resources.getString(R.string.catalog_added, course.title),
                                    Toast.LENGTH_SHORT
                                ).show()
                                onBack()
                            }) {
                                Text(stringResource(R.string.catalog_download))
                            }
                        }
                    }
                }
            }

        }
    }
}
package io.github.Is.Dirbas

import android.content.Context
import android.net.Uri
import com.google.gson.Gson
import com.google.gson.GsonBuilder

/**
 * Импорт/экспорт списков через системный file-picker (SAF).
 *
 * Отделён от [WordListRepository] намеренно:
 *  - репозиторий работает с внутренним файлом и «живыми» объектами;
 *  - IO — разовый обмен с внешним миром, без побочных эффектов на память.
 *
 * Формат — [PortableWordList]: только имя и слова, **без** id, `weight`
 * и `distributionMode`. Причины: чужой `weight` бессмысленен на другом
 * устройстве (другая история ответов), а `id` присваивается при импорте
 * (см. `ListsOverview`). Экспорт — pretty-print, чтобы файл можно было
 * открыть и отредактировать руками.
 */

object WordListIO {
    private val gson: Gson = GsonBuilder().setPrettyPrinting().create()

    fun exportToUri(context: Context, list: WordList, uri: Uri): Boolean = try {
        val view = androidx.compose.runtime.snapshots.Snapshot.takeSnapshot()
        val portable = try {
            view.enter {
                PortableWordList(
                    list.name,
                    list.words.map { PortableWord(it.source, it.translation, it.transcription) },
                    list.sourceLang,
                    list.targetLang
                )
            }
        } finally { view.dispose() }
        val bytes = gson.toJson(portable).encodeToByteArray(throwOnInvalidSequence = true)
        val resolver = context.contentResolver
        writeVerified(bytes, { resolver.openOutputStream(uri, "wt") }, { resolver.openInputStream(uri) })
    } catch (e: Exception) {
        e.printStackTrace(); false
    }

    fun importFromUri(context: Context, uri: Uri): PortableWordList? = try {
        context.contentResolver.openInputStream(uri)?.use { it.readPortable() }
    } catch (e: Exception) {
        e.printStackTrace(); null
    }
}
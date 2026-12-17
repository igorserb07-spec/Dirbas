package io.github.Is.Dirbas

import android.content.Context
import android.net.Uri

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
 * Экспорт проверяется по тому же контракту, что и импорт.
 */

object WordListIO {
    internal data class PreparedExport(val filename: String, val document: PreparedPortable)

    internal fun prepareExport(list: WordList): PreparedExport {
        val view = androidx.compose.runtime.snapshots.Snapshot.takeSnapshot()
        val portable = try {
            view.enter {
                requireDictionarySize(list.words.size)
                PortableWordList(
                    list.name,
                    list.words.map { PortableWord(it.source, it.translation, it.transcription) },
                    list.sourceLang,
                    list.targetLang
                )
            }
        } finally { view.dispose() }
        return PreparedExport(portableFileName(portable.name), PreparedPortable.from(portable))
    }

    internal fun exportToUri(context: Context, export: PreparedExport, uri: Uri): Boolean {
        val resolver = context.contentResolver
        return export.document.writeVerified({ resolver.openOutputStream(uri, "wt") }, { resolver.openInputStream(uri) })
    }

    fun importFromUri(context: Context, uri: Uri): PortableWordList? = try {
        context.contentResolver.openInputStream(uri)?.use { it.readPortable() }
    } catch (e: Exception) {
        e.printStackTrace(); null
    }
}

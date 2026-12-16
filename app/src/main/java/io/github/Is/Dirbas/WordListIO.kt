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
        val portable = PortableWordList(
            name = list.name,
            words = list.words.map {
                PortableWord(it.source, it.translation, it.transcription)
            },
            sourceLang = list.sourceLang,
            targetLang = list.targetLang
        )
        context.contentResolver.openOutputStream(uri)?.use { stream ->
            stream.write(gson.toJson(portable).toByteArray(Charsets.UTF_8))
            true
        } ?: false
    } catch (e: Exception) {
        e.printStackTrace(); false
    }

    fun importFromUri(context: Context, uri: Uri): PortableWordList? = try {
        val json = context.contentResolver.openInputStream(uri)?.use {
            it.readBytes().toString(Charsets.UTF_8)
        }
        if (json.isNullOrBlank()) null
        else WordListCodec.decodePortable(json)
    } catch (e: Exception) {
        e.printStackTrace(); null
    }
}
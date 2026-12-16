package io.github.Is.Dirbas

import android.content.Context
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File

object WordListRepository {
    private lateinit var storage: WordListStorage
    private var initialized = false
    private lateinit var appContext: Context
    val lists = mutableStateListOf<WordList>()
    var storageError by mutableStateOf<String?>(null)
        private set

    fun init(context: Context) {
        if (initialized) return
        initialized = true
        appContext = context.applicationContext
        storage = WordListStorage(File(appContext.filesDir, "word_lists.json"))
        try {
            val saved = storage.load()
            if (saved == null) {
                lists.add(WordList(1, "Базовые слова", mutableStateListOf(
                    Word("apple", "яблоко", "ˈæp.əl"),
                    Word("house", "дом", "haʊs"),
                    Word("cat", "кот", "kæt")
                )))
                lists.add(WordList(2, "Животные", mutableStateListOf(
                    Word("dog", "собака", "dɒɡ"),
                    Word("bird", "птица", "bɜːd")
                )))
                save()
            } else {
                replaceInMemory(saved)
            }
        } catch (e: Exception) {
            Log.e("Dirbas", "Word lists could not be loaded", e)
            storageError = "Не удалось прочитать списки. Файл не перезаписан. " +
                "Не очищайте данные приложения. Если файл создан новой версией Dirbas, обновите приложение."
        }
    }

    fun save() {
        if (storageError != null) return
        try {
            val snapshot = snapshot()
            storage.save(snapshot)
            DirbasBackups.enqueue(appContext, snapshot)
        } catch (e: Exception) {
            Log.e("Dirbas", "Word lists could not be saved", e)
            storageError = "Не удалось сохранить последние изменения. Предыдущее сохранение не перезаписано. " +
                "Проверьте свободное место и перезапустите Dirbas."
        }
    }

    internal fun snapshot(): List<StoredList> = lists.map { list ->
        StoredList(list.id, list.name, list.words.map {
            StoredWord(it.source, it.translation, it.transcription.orEmpty(), it.weight)
        }, list.distributionMode.name, list.sourceLang, list.targetLang)
    }

    internal fun previousSnapshot(): List<StoredList>? = storage.latestBackup()

    internal fun restore(incoming: List<StoredList>): Int {
        val countBefore = lists.size
        val restored = storage.restore(incoming)
        replaceInMemory(restored)
        storageError = null
        DirbasBackups.enqueue(appContext, restored)
        return (restored.size - countBefore).coerceAtLeast(0)
    }

    private fun replaceInMemory(snapshot: List<StoredList>) {
        val restored = snapshot.map { list ->
            WordList(
                id = list.id,
                name = list.name,
                words = mutableStateListOf<Word>().apply {
                    addAll(list.words.map { Word(it.english, it.russian, it.transcription, it.weight) })
                },
                distributionMode = DistributionMode.valueOf(list.distributionMode),
                sourceLang = list.sourceLang,
                targetLang = list.targetLang
            )
        }
        lists.clear()
        lists.addAll(restored)
    }

    fun getById(id: Int): WordList? = lists.find { it.id == id }

    fun nextId(): Int = (lists.maxOfOrNull { it.id } ?: 0) + 1
}

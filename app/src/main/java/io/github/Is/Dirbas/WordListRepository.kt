package io.github.Is.Dirbas

import android.content.Context
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File
import androidx.compose.runtime.snapshots.Snapshot
import kotlinx.coroutines.*

object WordListRepository {
    private lateinit var storage: WordListStorage
    private var initialized = false
    private lateinit var appContext: Context
    private val items = mutableStateListOf<WordList>()
    val lists: List<WordList> get() = items
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var debounce: Job? = null
    private var writer: Job? = null
    private var dirty = false
    var busy by mutableStateOf(true)
        private set
    var storageError by mutableStateOf<String?>(null)
        private set

    fun init(context: Context) {
        if (initialized) return
        initialized = true
        appContext = context.applicationContext
        scope.launch { load() }
    }

    private suspend fun load() {
        try {
            val saved = withContext(Dispatchers.IO) {
                storage = WordListStorage(File(appContext.filesDir, "word_lists.json"))
                storage.load()
            }
            if (saved == null) {
                items.add(WordList(1, "Базовые слова", mutableStateListOf(
                    Word("apple", "яблоко", "ˈæp.əl"),
                    Word("house", "дом", "haʊs"),
                    Word("cat", "кот", "kæt")
                )))
                items.add(WordList(2, "Животные", mutableStateListOf(
                    Word("dog", "собака", "dɒɡ"),
                    Word("bird", "птица", "bɜːd")
                )))
                dirty = true
                flush()
            } else {
                replaceInMemory(saved)
            }
        } catch (e: Exception) {
            Log.e("Dirbas", "Word lists could not be loaded", e)
            storageError = "Не удалось прочитать списки. Файл не перезаписан. " +
                "Не очищайте данные приложения. Если файл создан новой версией Dirbas, обновите приложение."
        } finally {
            busy = false
        }
    }

    // Main dispatcher owns mutations and scheduling. A running write is never cancelled.
    private fun change(delayed: Boolean = false, edit: () -> Unit) {
        if (busy || storageError != null) return
        edit()
        dirty = true
        debounce?.cancel()
        if (delayed) debounce = scope.launch { delay(350); flush() }
        else flush()
    }

    fun add(list: WordList) = change { items.add(0, list) }
    fun remove(list: WordList) = change { items.remove(list) }
    fun rename(list: WordList, name: String) = change(true) { list.name = name }
    fun mode(list: WordList, mode: DistributionMode) = change { list.distributionMode = mode }
    fun reset(list: WordList) = change { list.words.forEach { it.weight = WEIGHT_START } }
    fun answer(word: Word, correct: Boolean) = change { adjustWeightOnAnswer(word, correct) }
    fun insert(list: WordList, word: Word) = change {
        if (list.words.size < MAX_WORDS_PER_LIST) list.words.add(0, word)
    }
    fun edit(list: WordList, word: Word, replacement: Word?) = change {
        val index = list.words.indexOfFirst { it === word }
        if (index >= 0) {
            if (replacement == null) list.words.removeAt(index) else list.words[index] = replacement
        }
    }

    fun flush() {
        debounce?.cancel()
        debounce = null
        if (!dirty || writer?.isActive == true || storageError != null) return
        writer = scope.launch {
            while (dirty && debounce == null) {
                dirty = false
                try {
                    val view = Snapshot.takeSnapshot()
                    try {
                        withContext(Dispatchers.IO) {
                            val data = view.enter { snapshot() }
                            storage.save(data)
                            DirbasBackups.enqueue(appContext, data)
                        }
                    } finally { view.dispose() }
                } catch (e: Exception) {
                    Log.e("Dirbas", "Word lists could not be saved", e)
                    storageError = "Не удалось сохранить последние изменения. Проверьте свободное место и перезапустите Dirbas."
                    break
                }
            }
        }
    }

    internal fun snapshot(): List<StoredList> = lists.map { list ->
        StoredList(list.id, list.name, list.words.map {
            StoredWord(it.source, it.translation, it.transcription.orEmpty(), it.weight)
        }, list.distributionMode.name, list.sourceLang, list.targetLang)
    }

    internal fun previousSnapshot(): List<StoredList>? = storage.latestBackup()

    internal fun restore(incoming: List<StoredList>, report: (String) -> Unit) {
        if (busy) return
        busy = true
        val recovering = storageError != null
        flush()
        scope.launch {
            try {
                writer?.join()
                if (!recovering && storageError != null) return@launch
                val countBefore = lists.size
                val restored = withContext(Dispatchers.IO) { storage.restore(incoming) }
                replaceInMemory(restored)
                storageError = null
                DirbasBackups.enqueue(appContext, restored)
                val added = restored.size - countBefore
                report(if (added > 0) "Добавлено списков: $added." else "Новых списков нет.")
            } catch (_: Exception) {
                report("Восстановить списки не удалось. Проверьте свободное место.")
            } finally { busy = false }
        }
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
        items.clear()
        items.addAll(restored)
    }

    fun getById(id: Int): WordList? = lists.find { it.id == id }

    fun nextId(): Int = (lists.maxOfOrNull { it.id } ?: 0) + 1
}

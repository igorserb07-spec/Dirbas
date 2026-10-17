package io.github.Is.Dirbas

import android.content.Context
import androidx.compose.runtime.mutableStateListOf
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.io.File

/**
 * Единственный источник истины по спискам слов.
 *
 * ## Схема работы
 * - `init()` читает JSON из `filesDir` один раз при старте приложения;
 * - `lists` живёт в памяти, UI читает напрямую;
 * - `save()` сериализует всё в тот же файл. Вызывается после **каждого**
 *   изменения (`lists.add`, `words.add`, `weight = ...` и т.п.).
 *
 * ## Обязательства вызывающего
 * - `init()` - **до** любого обращения к `lists` / `save()`;
 * - `save()` - **после** каждой мутации, иначе изменения потеряются
 *   при следующем старте.
 */
object WordListRepository {
    private val gson = Gson()
    private lateinit var file: File
    private var initialized = false

    // Списки, которые сейчас в памяти. UI читает их напрямую.
    val lists = mutableStateListOf<WordList>()

    /**
     * DTO (Data Transfer Object) для Gson.
     * Gson не умеет создавать SnapshotStateList, поэтому при сохранении
     * мы переводим данные в этот промежуточный класс с обычным List.
     */
    private data class WordListDto(
        val id: Int,
        val name: String,
        val words: List<Word>,
        val distributionMode: DistributionMode
    )

    /** Вызывается один раз при старте приложения. */
    fun init(context: Context) {
        if (initialized) return
        file = File(context.applicationContext.filesDir, "word_lists.json")
        load()

        // Постобработка после Gson: Gson создаёт объекты через Unsafe,
        // не вызывая конструктор, поэтому дефолты (weight = 1.0) не применяются.
        lists.forEach { list ->
            list.words.forEach { word ->
                if (word.weight <= 0.0) word.weight = 1.0
            }
        }
        initialized = true
    }

    /**
     * Читает JSON из `file` в `lists`. Ошибки не пробрасывает:
     * повреждённый файл - не повод падать, начинаем с чистого листа.
     */
    private fun load() {
        if (file.exists()) {
            try {
                val json = file.readText()
                // Используем WordListDto для парсинга
                val type = object : TypeToken<MutableList<WordListDto>>() {}.type
                val loadedDtos: MutableList<WordListDto>? = gson.fromJson(json, type)

                if (loadedDtos != null) {
                    lists.clear()
                    // Перекладываем из DTO в реактивную модель
                    loadedDtos.forEach { dto ->
                        lists.add(
                            WordList(
                                id = dto.id,
                                name = dto.name,
                                words = mutableStateListOf<Word>().apply { addAll(dto.words) },
                                distributionMode = dto.distributionMode
                            )
                        )
                    }
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }

        // Первый запуск: заполняем демо-данными.
        if (lists.isEmpty()) {
            lists.add(
                WordList(1, "Базовые слова", mutableStateListOf(
                    Word("apple", "яблоко", "ˈæp.əl"),
                    Word("house", "дом", "haʊs"),
                    Word("cat", "кот", "kæt")
                ))
            )
            lists.add(
                WordList(2, "Животные", mutableStateListOf(
                    Word("dog", "собака", "dɒɡ"),
                    Word("bird", "птица", "bɜːd")
                ))
            )
            save()
        }
    }

    /** Записывает текущее состояние в файл. Вызывать после каждого изменения. */
    fun save() {
        // Конвертируем реактивную модель в DTO перед сохранением
        val dtos = lists.map { list ->
            WordListDto(
                id = list.id,
                name = list.name,
                words = list.words.toList(),
                distributionMode = list.distributionMode
            )
        }
        file.writeText(gson.toJson(dtos))
    }

    /** Линейный поиск: список маленький, индекса нет и не нужен. */
    fun getById(id: Int): WordList? = lists.find { it.id == id }

    fun nextId(): Int = (lists.maxOfOrNull { it.id } ?: 0) + 1
}
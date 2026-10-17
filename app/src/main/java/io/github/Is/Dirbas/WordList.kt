package io.github.Is.Dirbas

import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.snapshots.SnapshotStateList

enum class DistributionMode {
    PILE,        // куча - все равновероятны
    PROGRESSIVE,  // прогрессивная
    ADAPTIVE     // динамическая - по результатам ответов
}

/**
 * `var weight`, а остальные `val`: вес меняется адаптацией в тренировке,
 * а правка текста идёт через `copy()` - так вес переживает редактирование.
 */
data class Word(
    val english: String,
    val russian: String,
    val transcription: String? = "",
    var weight: Double = 1.0
)

/**
 * `MutableList` - компромисс: O(1) add/remove, но Compose не наблюдает
 * мутации, поэтому экраны используют ручной `refreshKey`. Альтернатива -
 * `SnapshotStateList`, но это миграция сохранений. Пока оставлено так.
 */
data class WordList(
    val id: Int,
    var name: String,
    val words: SnapshotStateList<Word> = mutableStateListOf(),
    var distributionMode: DistributionMode = DistributionMode.PILE
)

// Лимит из O(n) в pickNextWord и O(n)-сериализации на каждое save().
// 20000 покрывает реальные сценарии с запасом и защищает от импорта гигантов.
const val MAX_WORDS_PER_LIST = 20000
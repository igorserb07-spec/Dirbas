package io.github.Is.Dirbas

import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.snapshots.SnapshotStateList
import com.google.gson.annotations.SerializedName

enum class DistributionMode {
    PILE,        // куча - все равновероятны
    PROGRESSIVE,  // прогрессивная
    ADAPTIVE,    // динамическая — по результатам ответов
    ONE_TIME     // одноразовый — каждое слово выпадает ровно 1 раз (ВОТ ОНА)
}

/**
 * `var weight`, а остальные `val`: вес меняется адаптацией в тренировке,
 * а правка текста идёт через `copy()` - так вес переживает редактирование.
 */
data class Word(
    @SerializedName("english") val source: String,
    @SerializedName("russian") val translation: String,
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
    var distributionMode: DistributionMode = DistributionMode.PILE,
    val sourceLang: String = "en", // Язык слова (вопрос)
    val targetLang: String = "ru"  // Язык перевода (ответ)
)

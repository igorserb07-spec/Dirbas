package io.github.Is.Dirbas

import androidx.compose.runtime.*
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
class Word(
    @SerializedName("english") val source: String,
    @SerializedName("russian") val translation: String,
    val transcription: String? = "",
    weight: Double = 1.0
) {
    var weight by mutableDoubleStateOf(weight)
        internal set

    fun copy(source: String = this.source, translation: String = this.translation,
             transcription: String? = this.transcription, weight: Double = this.weight) =
        Word(source, translation, transcription, weight)
}

class WordList(
    val id: Int,
    name: String,
    val words: SnapshotStateList<Word> = mutableStateListOf(),
    distributionMode: DistributionMode = DistributionMode.PILE,
    val sourceLang: String = "en", // Язык слова (вопрос)
    val targetLang: String = "ru",
    internal val progressId: String = java.util.UUID.randomUUID().toString()
) {
    var name by mutableStateOf(name)
        internal set
    var distributionMode by mutableStateOf(distributionMode)
        internal set
}

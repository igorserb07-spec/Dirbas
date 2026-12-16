package io.github.Is.Dirbas

import com.google.gson.annotations.SerializedName

/**
 * DTO для импорта/экспорта через файл.
 *
 * ## Зачем отдельный тип, а не [WordList] напрямую
 *
 * [WordList] содержит служебные поля, которые **не должны** пересекать
 * границу устройства:
 *  - `id` - выдаётся локально при импорте (`WordListRepository.nextId()`),
 *    чужой id бессмыслен;
 *  - `distributionMode` - настройка конкретной тренировки, не свойство
 *    данных списка;
 *  - `Word.weight` - накопленная адаптация под ответы **этого** пользователя.
 *
 * Экспортировать их - значит переносить чужую историю. Поэтому наружу
 * уходит только «портативная» часть: имя + слова без веса.
 *
 * ## Почему `data class` и nullable transcription
 *
 * `data class` - автогенерация `equals`/`hashCode`/`copy` (нужна для тестов).
 * `transcription: String?` с дефолтом `""` - совместимость: старые файлы
 * без поля читаются корректно, а `null`/`""` в UI трактуются одинаково
 * (`isNullOrBlank`).
 *
 * ## Версионирование
 *
 * Поля `version` нет. Если формат изменится несовместимо (например,
 * добавим обязательное поле), старые файлы начнут падать при импорте -
 * вернуть их будет нечем. При первом же таком изменении стоит добавить
 * `version: Int` и миграции. Пока формат стабилен - оставлено просто.
 */
data class PortableWordList(
    val name: String,
    val words: List<PortableWord>,
    val sourceLang: String = "en",
    val targetLang: String = "ru"
)

data class PortableWord(
    @SerializedName("english") val source: String,
    @SerializedName("russian") val translation: String,
    val transcription: String? = ""
)
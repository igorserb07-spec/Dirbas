package io.github.Is.Dirbas

import kotlin.random.Random

/**
 * Стартовый вес слова - «нейтральное» значение, с которого начинается
 * адаптация. Совпадает с `Word.weight` по умолчанию; вынесено отдельно,
 * чтобы [adjustWeightOnAnswer] и сброс весов ссылались на одну константу.
 */

const val WEIGHT_START = 1.0

// Нижний пол: даже «идеально выученное» слово должно изредка выпадать,
// иначе оно выпадет из интервального повторения и забудется.
const val WEIGHT_MIN = 0.1
// Верхний потолок: без него серия из 20 ошибок даёт 1.4^20 ≈ 836,
// и одно слово «забивает» все остальные.
const val WEIGHT_MAX = 10.0
const val WEIGHT_CORRECT_MULT = 0.7
// Асимметрия 0.7 / 1.4 осознанна: забыть хуже, чем повторить выученное.
const val WEIGHT_WRONG_MULT = 1.4

/** Мутирует `word.weight`. Сохранение на диск — забота вызывающего. */
fun adjustWeightOnAnswer(word: Word, correct: Boolean) {
    val next = if (correct) word.weight * WEIGHT_CORRECT_MULT
    else word.weight * WEIGHT_WRONG_MULT
    word.weight = next.coerceIn(WEIGHT_MIN, WEIGHT_MAX)
}

/**
 * Относительный вес слова для взвешенной рулетки в [pickNextWord].
 * PROGRESSIVE использует `rank` (позиция с 1). Два случая:
 *  - `total < 90` - фиксированные «полки» 1.0 / 0.5 / 0.25;
 *  - `total >= 90` - доли, дающие сумму ≈ 100 независимо от total,
 *    чтобы приоритет первых 60 слов не «размывался» при добавлении новых.
 * ADAPTIVE берёт `word.weight` с полом WEIGHT_MIN - защита от нулевых весов
 * в повреждённых сохранениях.
 */
fun computeEffectiveWeight(rank: Int, total: Int, mode: DistributionMode, word: Word): Double {
    return when (mode) {
        DistributionMode.PILE -> 1.0
        DistributionMode.ADAPTIVE -> word.weight.coerceAtLeast(WEIGHT_MIN)
        DistributionMode.ONE_TIME -> 1.0

        DistributionMode.PROGRESSIVE -> {
            if (total >= 90) {
                when (rank) {
                    in 1..30 -> 60.0 / 30.0
                    in 31..60 -> 20.0 / 30.0
                    // coerceAtLeast(1) — защита от деления на 0 на границе total == 60.
                    else -> 20.0 / (total - 60).coerceAtLeast(1)
                }
            } else {
                when (rank) {
                    in 1..30 -> 1.0
                    in 31..60 -> 0.5
                    else -> 0.25
                }
            }
        }
    }
}

/**
 * Выбирает следующее слово. `word === previousWord` - по ссылке, не по
 * значению: два слова с одинаковым текстом — разные объекты, исключаем
 * только тот, что реально был на экране.
 */
fun pickNextWord(list: WordList, previousWord: Word?): Word? {
    if (list.words.isEmpty()) return null
    // Одно слово — повторяем его же: иначе выбор невозможен.
    if (list.words.size == 1) return list.words[0]

    val candidates = mutableListOf<Pair<Word, Int>>()
    for ((index, word) in list.words.withIndex()) {
        if (word === previousWord) continue
        candidates.add(word to (index + 1))
    }

    val weights = candidates.map { (word, rank) ->
        computeEffectiveWeight(rank, list.words.size, list.distributionMode, word)
    }
    val totalWeight = weights.sum()
    // Только при повреждённых данных (все веса 0). Откат на равномерный выбор.
    if (totalWeight <= 0.0) return candidates.random().first

    var roll = Random.nextDouble() * totalWeight
    for (i in candidates.indices) {
        roll -= weights[i]
        if (roll <= 0.0) return candidates[i].first
    }
    return candidates.last().first // недостижимо, страховка от погрешностей double
}
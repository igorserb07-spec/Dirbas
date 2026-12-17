package io.github.Is.Dirbas

import androidx.compose.runtime.snapshots.SnapshotStateList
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
 * Относительный вес слова для взвешенной рулетки в [pickNextIndex].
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

        DistributionMode.PROGRESSIVE -> progressiveWeight(rank, total)
    }
}

private fun progressiveWeight(rank: Int, total: Int): Double = when {
    rank <= 30 -> if (total >= 90) 2.0 else 1.0
    rank <= 60 -> if (total >= 90) 20.0 / 30.0 else 0.5
    else -> if (total >= 90) 20.0 / (total - 60) else 0.25
}

/** There are always at most three contiguous ranks with equal weight. */
private fun pickProgressiveIndex(size: Int, excluded: Int, random: Random): Int {
    fun count(start: Int, end: Int) = end - start - if (excluded in start until end) 1 else 0
    val firstEnd = minOf(30, size)
    val secondEnd = minOf(60, size)
    val firstWeight = progressiveWeight(1, size)
    val secondWeight = progressiveWeight(31, size)
    val thirdWeight = progressiveWeight(61, size)
    val first = count(0, firstEnd) * firstWeight
    val second = count(firstEnd, secondEnd) * secondWeight
    val third = count(secondEnd, size) * thirdWeight
    val roll = random.nextDouble() * (first + second + third)

    fun indexIn(start: Int, end: Int, weight: Double, draw: Double): Int {
        val offset = (kotlin.math.ceil(draw / weight).toInt() - 1).coerceIn(0, count(start, end) - 1)
        val index = start + offset
        return if (excluded in start until end && index >= excluded) index + 1 else index
    }
    return when {
        first > 0.0 && roll <= first -> indexIn(0, firstEnd, firstWeight, roll)
        second > 0.0 && (roll <= first + second || third == 0.0) ->
            indexIn(firstEnd, secondEnd, secondWeight, roll - first)
        third > 0.0 -> indexIn(secondEnd, size, thirdWeight, roll - first - second)
        else -> indexIn(0, firstEnd, firstWeight, roll) // Protect against rounding at the upper end.
    }
}

/**
 * Select by position: a session already knows the previous index and does not need
 * to search for the selected card afterwards. Identical text on another card is allowed.
 */
internal fun pickNextIndex(
    words: List<Word>,
    mode: DistributionMode,
    previousIndex: Int = -1,
    random: Random = Random.Default
): Int {
    val size = words.size
    if (size <= 1) return size - 1
    val excluded = previousIndex.takeIf { it in 0 until size } ?: -1
    fun uniform(): Int {
        val draw = random.nextInt(if (excluded < 0) size else size - 1)
        return if (excluded >= 0 && draw >= excluded) draw + 1 else draw
    }

    // PILE needs just one uniform draw. ONE_TIME uses a separate shuffled queue in TrainingRound.
    if (mode == DistributionMode.PILE || mode == DistributionMode.ONE_TIME) return uniform()
    if (mode == DistributionMode.PROGRESSIVE) return pickProgressiveIndex(size, excluded, random)

    // SnapshotStateList.toList() exposes its existing immutable backing list.
    // Read the list state once instead of once per card and per pass.
    val cards = if (words is SnapshotStateList<Word>) words.toList() else words
    var totalWeight = 0.0
    for (index in 0 until size) {
        if (index != excluded) totalWeight += cards[index].weight.coerceAtLeast(WEIGHT_MIN)
    }
    if (!totalWeight.isFinite() || totalWeight <= 0.0) return uniform()

    var roll = random.nextDouble() * totalWeight
    for (index in 0 until size) {
        if (index == excluded) continue
        roll -= cards[index].weight.coerceAtLeast(WEIGHT_MIN)
        if (roll <= 0.0) return index
    }
    // Roundoff fallback still skips the previous card.
    return if (excluded == size - 1) size - 2 else size - 1
}

/** Compatibility entry point for callers that have a card, not its position. */
fun pickNextWord(list: WordList, previousWord: Word?): Word? {
    val previousIndex = if (previousWord == null) -1 else list.words.indexOfFirst { it === previousWord }
    return list.words.getOrNull(pickNextIndex(list.words, list.distributionMode, previousIndex))
}

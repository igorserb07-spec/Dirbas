package io.github.Is.Dirbas

import kotlin.math.abs

enum class AnswerStatus { CORRECT, TYPO, WRONG }

/** Preserve English dictations on existing lists; otherwise prefer the non-Russian side. */
internal fun dictationUsesSource(sourceLanguage: String, targetLanguage: String): Boolean {
    fun base(tag: String) = java.util.Locale.forLanguageTag(tag).language
    val source = base(sourceLanguage)
    val target = base(targetLanguage)
    return when {
        source == "en" -> true
        target == "en" -> false
        source == "ru" && target != "ru" && target.isNotEmpty() -> false
        else -> true
    }
}

internal fun gradeAnswer(input: String, expected: String, acceptTypos: Boolean = true): AnswerStatus {
    val actual = input.trim().lowercase()
    val correct = expected.trim().lowercase()
    return when {
        actual.isEmpty() || correct.isEmpty() -> AnswerStatus.WRONG
        actual == correct -> AnswerStatus.CORRECT
        acceptTypos && isTypoMatch(actual, correct) -> AnswerStatus.TYPO
        else -> AnswerStatus.WRONG
    }
}

internal data class DictationGrade(val spelling: AnswerStatus, val translation: AnswerStatus) {
    val overall: AnswerStatus
        get() = when {
            spelling == AnswerStatus.WRONG || translation == AnswerStatus.WRONG -> AnswerStatus.WRONG
            translation == AnswerStatus.TYPO -> AnswerStatus.TYPO
            else -> AnswerStatus.CORRECT
        }
}

internal fun gradeDictation(
    spelling: String,
    translation: String,
    spokenWord: String,
    expectedTranslation: String
) = DictationGrade(
    gradeAnswer(spelling, spokenWord, acceptTypos = false),
    gradeAnswer(translation, expectedTranslation)
)

// Only cells within the allowed distance of the diagonal can reach a valid answer.
// The column within each row is (j - i + limit), so each row stores at most five cells.
private fun boundedLevenshtein(a: String, b: String, limit: Int): Int {
    val tooFar = limit + 1
    if (abs(a.length - b.length) > limit) return tooFar

    // Common edges do not change edit distance. Use offsets rather than copying substrings.
    var start = 0
    var aEnd = a.length
    var bEnd = b.length
    while (start < aEnd && start < bEnd && a[start] == b[start]) start++
    while (aEnd > start && bEnd > start && a[aEnd - 1] == b[bEnd - 1]) {
        aEnd--
        bEnd--
    }
    val rows = aEnd - start
    val columns = bEnd - start
    if (rows == 0 || columns == 0) return maxOf(rows, columns).coerceAtMost(tooFar)
    val width = 2 * limit + 1
    var previous = IntArray(width) { index ->
        val column = index - limit
        if (column in 0..columns) column else tooFar
    }
    var current = IntArray(width)
    for (i in 1..rows) {
        current.fill(tooFar)
        var smallest = tooFar
        for (j in maxOf(0, i - limit)..minOf(columns, i + limit)) {
            val index = j - i + limit
            val distance = if (j == 0) i else {
                val deletion = if (index + 1 < width) previous[index + 1] + 1 else tooFar
                val insertion = if (index > 0) current[index - 1] + 1 else tooFar
                val diagonal = previous[index] + if (a[start + i - 1] == b[start + j - 1]) 0 else 1
                minOf(deletion, insertion, diagonal, tooFar)
            }
            current[index] = distance
            smallest = minOf(smallest, distance)
        }
        if (smallest > limit) return tooFar
        val swap = previous
        previous = current
        current = swap
    }
    return previous[columns - rows + limit]
}

/** Проверяет, является ли ввод опечаткой (допустимое количество ошибок). */
fun isTypoMatch(input: String, correct: String): Boolean {
    val maxTypos = when {
        correct.length <= 4 -> return false // короткие слова требуют точного совпадения
        correct.length <= 8 -> 1
        else -> 2
    }
    return boundedLevenshtein(input, correct, maxTypos) in 1..maxTypos
}

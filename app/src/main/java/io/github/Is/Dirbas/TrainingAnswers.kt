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

fun levenshtein(a: String, b: String): Int {
    val dp = Array(a.length + 1) { IntArray(b.length + 1) }
    for (i in 0..a.length) dp[i][0] = i
    for (j in 0..b.length) dp[0][j] = j

    for (i in 1..a.length) {
        for (j in 1..b.length) {
            val cost = if (a[i - 1] == b[j - 1]) 0 else 1
            dp[i][j] = minOf(
                dp[i - 1][j] + 1,      // удаление
                dp[i][j - 1] + 1,      // вставка
                dp[i - 1][j - 1] + cost // замена
            )
        }
    }
    return dp[a.length][b.length]
}

/** Проверяет, является ли ввод опечаткой (допустимое количество ошибок). */
fun isTypoMatch(input: String, correct: String): Boolean {
    // Если длина сильно отличается, это вряд ли опечатка
    if (abs(input.length - correct.length) > 2) return false

    val maxTypos = when {
        correct.length <= 4 -> 0 // короткие слова требуют точного совпадения
        correct.length <= 8 -> 1
        else -> 2
    }

    val distance = levenshtein(input, correct)
    return distance in 1..maxTypos
}

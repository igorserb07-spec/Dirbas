package io.github.Is.Dirbas

import org.junit.Assert.assertEquals
import org.junit.Test

class TrainingAnswersTest {
    @Test
    fun dictationCanUseEnglishOnEitherSideOfAList() {
        assertEquals(true, englishIsSource("en-US", "ru"))
        assertEquals(false, englishIsSource("de", "en-GB"))
        assertEquals(null, englishIsSource("de", "ru"))
    }

    @Test
    fun dictationAcceptsBothAnswersRegardlessOfCaseAndOuterSpaces() {
        val grade = gradeDictation(" BOOK ", "  КНИГА ", "book", "книга")
        assertEquals(AnswerStatus.CORRECT, grade.spelling)
        assertEquals(AnswerStatus.CORRECT, grade.translation)
        assertEquals(AnswerStatus.CORRECT, grade.overall)
    }

    @Test
    fun englishSpellingMustBeExactEvenWhenOrdinaryTrainingWouldAcceptATypo() {
        assertEquals(AnswerStatus.TYPO, gradeAnswer("ornge", "orange"))
        val grade = gradeDictation("ornge", "апельсин", "orange", "апельсин")
        assertEquals(AnswerStatus.WRONG, grade.spelling)
        assertEquals(AnswerStatus.CORRECT, grade.translation)
        assertEquals(AnswerStatus.WRONG, grade.overall)
    }

    @Test
    fun missingOrWrongTranslationDoesNotCountAsSuccess() {
        for (input in listOf(" ", "груша")) {
            val grade = gradeDictation("orange", input, "orange", "апельсин")
            assertEquals(AnswerStatus.CORRECT, grade.spelling)
            assertEquals(AnswerStatus.WRONG, grade.translation)
            assertEquals(AnswerStatus.WRONG, grade.overall)
        }
    }

    @Test
    fun smallTranslationTypoIsMarkedAndUsesNormalTrainingRules() {
        val grade = gradeDictation("orange", "апелсин", "orange", "апельсин")
        assertEquals(AnswerStatus.CORRECT, grade.spelling)
        assertEquals(AnswerStatus.TYPO, grade.translation)
        assertEquals(AnswerStatus.TYPO, grade.overall)
    }
}

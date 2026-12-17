package io.github.Is.Dirbas

import org.junit.Assert.assertEquals
import org.junit.Test

class TrainingAnswersTest {
    @Test
    fun dictationStillUsesEnglishOnEitherSideOfAnExistingList() {
        assertEquals(true, dictationUsesSource("en-US", "ru"))
        assertEquals(false, dictationUsesSource("de", "en-GB"))
    }

    @Test
    fun dictationSupportsGermanOnEitherSideOfARussianList() {
        assertEquals(true, dictationUsesSource("de-DE", "ru"))
        assertEquals(false, dictationUsesSource("ru-RU", "de"))
        assertEquals(true, dictationUsesSource("fr-FR", "de-DE"))
        val grade = gradeDictation("Bücher", "книги", "Bücher", "книги")
        assertEquals(AnswerStatus.CORRECT, grade.overall)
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

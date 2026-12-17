package io.github.Is.Dirbas

import androidx.compose.runtime.mutableStateListOf
import org.junit.Assert.*
import org.junit.Test

class TrainingRoundTest {
    private val list = WordList(7, "Test", mutableStateListOf(
        Word("a", "а"), Word("a", "а"), Word("b", "б")
    ), DistributionMode.ONE_TIME)

    @Test fun restoredQueueHasEachIndexOnceAndStaleTimerCannotSkip() {
        var session = TrainingRound.start(list, false)
        val seen = mutableSetOf<Int>()
        repeat(3) { turn ->
            assertTrue(seen.add(session.index))
            session = TrainingRound.restore(session.save())
            session.advance(turn, list)
            session.advance(turn, list)
            assertEquals(turn + 1, session.turn)
        }
        assertEquals(-1, TrainingRound.restore(session.save()).index)
    }

    @Test fun restoredGradeCannotBeResubmitted() {
        val session = TrainingRound.start(list, false)
        session.english = "a"
        session.translation = "а"
        val grade = DictationGrade(AnswerStatus.CORRECT, AnswerStatus.TYPO)
        assertTrue(session.submit(0, grade.overall, grade, 100))
        val restored = TrainingRound.restore(session.save())
        assertFalse(restored.submit(0, AnswerStatus.WRONG, null, 200))
        assertFalse(restored.swap(0))
        assertEquals(session.index, restored.index)
        assertEquals("a", restored.english)
        assertEquals("а", restored.translation)
        assertEquals(grade, restored.grade)
        assertEquals(1_100L, restored.deadline)
        assertEquals(1_000L, restored.remainingAutoAdvanceMillis(100))
        assertEquals(800L, restored.remainingAutoAdvanceMillis(300))
        assertEquals(0L, restored.remainingAutoAdvanceMillis(1_100))
    }

    @Test fun correctAnswerStillAdvancesAfter400msAndWrongAnswerDoesNotAdvance() {
        val correct = TrainingRound.start(list, false)
        val wrong = TrainingRound.start(list, false)
        assertNull(wrong.remainingAutoAdvanceMillis(100))
        assertTrue(correct.submit(0, AnswerStatus.CORRECT, null, 100))
        assertTrue(wrong.submit(0, AnswerStatus.WRONG, null, 100))
        assertEquals(400L, correct.remainingAutoAdvanceMillis(100))
        assertEquals(0L, correct.remainingAutoAdvanceMillis(500))
        assertNull(wrong.remainingAutoAdvanceMillis(5_000))
    }

    @Test fun swapClearsInputButDoesNotConsumeCard() {
        val session = TrainingRound.start(list, false)
        val index = session.index
        session.translation = "old"
        assertTrue(session.swap(0))
        val restored = TrainingRound.restore(session.save())
        assertEquals("", restored.translation)
        assertTrue(restored.reverse)
        assertEquals(index, restored.index)
    }

    @Test fun sessionKeyPreservesProgressButRejectsChangedCardsAndModes() {
        val key = list.trainingKey(false)
        list.words.first().weight = 2.0
        assertEquals(key, list.trainingKey(false))
        assertNotEquals(key, list.trainingKey(true))
        list.distributionMode = DistributionMode.ADAPTIVE
        assertNotEquals(key, list.trainingKey(false))
        list.distributionMode = DistributionMode.ONE_TIME
        list.words[0] = Word("new", "новый")
        assertNotEquals(key, list.trainingKey(false))
    }
}

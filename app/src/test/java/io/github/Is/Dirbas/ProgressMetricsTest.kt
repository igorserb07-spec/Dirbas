package io.github.Is.Dirbas

import androidx.compose.runtime.mutableStateListOf
import io.github.Is.Dirbas.progress.*
import org.junit.Assert.*
import org.junit.Test
import java.util.TimeZone

class ProgressMetricsTest {
    @Test fun daysFollowLocalMidnight() {
        val zone = TimeZone.getTimeZone("GMT+03:00")
        assertEquals(-1L, localDay(-10_800_001L, zone))
        assertEquals(0L, localDay(-10_800_000L, zone))
        assertEquals(1L, localDay(75_600_000L, zone))
    }
    @Test fun streakUsesYesterdayUntilTodayEndsAndStopsAtGap() {
        assertEquals(3, goalStreak(setOf(5, 7, 8, 9), 10))
        assertEquals(4, goalStreak(setOf(7, 8, 9, 10), 10))
        assertEquals(0, goalStreak(setOf(8), 10))
    }
    @Test fun strictAccuracyNeverCountsTyposAsExact() {
        assertNull(accuracy(0, 0))
        assertEquals(67, accuracy(2, 3))
        assertEquals(0, accuracy(0, 3))
    }
    @Test fun masteryNeedsDistinctSessionsAndRestartsAfterError() {
        val first = Mastery().record(true, "a", 9)
        assertEquals(first, first.record(true, "a", 9))
        val interrupted = first.record(true, "b", 9).record(false, "b", 9)
        val learned = interrupted.record(true, "c", 10).record(true, "d", 11).record(true, "e", 12)
        assertEquals(12L, learned.learnedDay)
        assertEquals(learned, learned.record(false, "f", 13))
    }
    @Test fun keysIgnoreTranscriptionAndWeightButDistinguishListAndTranslation() {
        val word = Word("lead", "вести")
        val original = WordList(1, "X")
        val renamedAndRestored = WordList(2, "Y", progressId = original.progressId)
        assertEquals(cardKey(original, word), cardKey(renamedAndRestored, word.copy(transcription = "liːd", weight = 3.0)))
        assertNotEquals(cardKey(original, word), cardKey(WordList(1, "Fresh list"), word))
        assertNotEquals(cardKey(original, word.copy(translation = "свинец")), cardKey(original, word))
    }
    @Test fun oneTimeReportPreservesCountsAcrossRestoreAndRejectsDuplicateTurns() {
        val list = WordList(1, "Test", mutableStateListOf(Word("a", "а"), Word("b", "б"), Word("c", "в")),
            DistributionMode.ONE_TIME)
        val round = TrainingRound.start(list, false)
        val turn = round.turn
        assertTrue(round.submit(turn, AnswerStatus.TYPO, null, 0))
        assertFalse(round.submit(turn, AnswerStatus.WRONG, null, 1))
        round.advance(turn, list)
        val restored = TrainingRound.restore(round.save())
        assertEquals(round.id, restored.id)
        assertEquals(1, restored.typos)
        restored.advance(restored.turn, list)
        restored.endEarly()
        assertEquals(1, restored.skipped)
        assertEquals(1, restored.unvisited)
        assertEquals(2, restored.reviewIndices.size)
    }
}

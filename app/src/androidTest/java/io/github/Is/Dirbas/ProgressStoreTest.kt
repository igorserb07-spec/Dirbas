package io.github.Is.Dirbas

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.Is.Dirbas.progress.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ProgressStoreTest {
    @Test fun writesAreDeduplicatedAndPeriodsAreCalendarBased() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = ProgressStore(context, null)
        val today = System.currentTimeMillis()
        val yesterday = today - 86_400_000L
        try {
            store.start("one", true, 3, yesterday)
            store.record("one", 0, "a", "word", AnswerStatus.WRONG, DictationGrade(AnswerStatus.CORRECT, AnswerStatus.WRONG), yesterday)
            store.record("one", 0, "a", "word", AnswerStatus.WRONG, null, yesterday)
            store.record("one", 1, "a", "word", AnswerStatus.TYPO, null, today)
            store.record("one", 2, "a", "word", AnswerStatus.CORRECT, null, today)
            store.stop("one", true)
            store.importError()
            withTimeout(5_000) { store.version.first { it >= 7 } }
            val week = store.snapshot(ProgressPeriod.WEEK, localDay(today), 1)
            assertEquals(3, week.attempts)
            assertEquals(1, week.cards)
            assertEquals(1, week.wrong)
            assertEquals(1, week.dictations)
            assertEquals(1, week.spelling)
            assertEquals(0, week.translations)
            assertEquals(2, week.streak)
            assertEquals(1, week.difficult.single().wrong)
            assertEquals(1, week.history.single().state)
            assertEquals(1, week.importErrors)
            assertEquals(2, store.snapshot(ProgressPeriod.DAY, localDay(today), 1).attempts)
        } finally {
            store.close()
        }
    }
}

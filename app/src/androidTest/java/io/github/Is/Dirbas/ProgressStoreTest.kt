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

    @Test fun legacyDatabaseMigratesWithoutLosingStreakAndRoundTripsHistory() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "progress-test-${java.util.UUID.randomUUID()}.db"
        val time = System.currentTimeMillis()
        val day = localDay(time)
        val old = context.openOrCreateDatabase(name, 0, null)
        old.use { db ->
            db.execSQL("CREATE TABLE sessions (id TEXT PRIMARY KEY NOT NULL, started INTEGER NOT NULL, dictation INTEGER NOT NULL, planned INTEGER NOT NULL, state INTEGER NOT NULL DEFAULT 0)")
            db.execSQL("CREATE TABLE turns (session TEXT NOT NULL, turn INTEGER NOT NULL, day INTEGER NOT NULL, card TEXT NOT NULL, label TEXT NOT NULL, grade TEXT NOT NULL, spelling TEXT, translation TEXT, PRIMARY KEY(session, turn))")
            db.execSQL("CREATE TABLE mastery (card TEXT PRIMARY KEY NOT NULL, consecutive INTEGER NOT NULL, session TEXT NOT NULL, learned INTEGER)")
            db.execSQL("CREATE TABLE diagnostics (key TEXT PRIMARY KEY NOT NULL, count INTEGER NOT NULL)")
            db.execSQL("INSERT INTO sessions VALUES ('old',?,0,1,1)", arrayOf(time))
            db.execSQL("INSERT INTO turns VALUES ('old',0,?,'legacy','leaf','CORRECT',NULL,NULL)", arrayOf(day))
            db.execSQL("INSERT INTO mastery VALUES ('legacy',3,'old',?)", arrayOf(day))
            db.version = 1
        }
        val store = ProgressStore(context, name)
        val target = ProgressStore(context, null)
        try {
            val migrated = store.snapshot(ProgressPeriod.WEEK, day, 1)
            assertEquals(1, migrated.streak)
            assertEquals(1, migrated.learned)
            assertEquals(1, migrated.sessionsFinished)
            val archive = store.exportHistory()
            assertTrue(runCatching { target.validateHistory(archive + " x") }.isFailure)
            target.importHistory(archive)
            target.importHistory(archive)
            assertEquals(migrated, target.snapshot(ProgressPeriod.WEEK, day, 1))
        } finally {
            store.close()
            target.close()
            context.deleteDatabase(name)
        }
    }

    @Test fun deletionHidesLabelsButRetainsAggregateHistory() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = ProgressStore(context, null)
        val list = WordList(5, "old")
        val word = Word("private", "перевод")
        val time = System.currentTimeMillis()
        val day = localDay(time)
        try {
            val key = cardKey(list, word)
            repeat(3) { i -> assertTrue(store.record("s", i, key, word.source, AnswerStatus.WRONG, null, time, list.progressId).await()) }
            assertEquals("private", store.snapshot(ProgressPeriod.DAY, day, 1).difficult.single().label)
            store.forgetList(list)
            assertTrue(store.flush())
            val after = store.snapshot(ProgressPeriod.DAY, day, 1)
            assertTrue(after.difficult.isEmpty())
            assertEquals(3, after.wrong)
            assertFalse(store.exportHistory().contains("private"))
            assertNotEquals(key, cardKey(WordList(5, "new"), word))
            assertTrue(store.clearHistory().await())
            assertEquals(0, store.snapshot(ProgressPeriod.DAY, day, 1).attempts)
        } finally { store.close() }
    }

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

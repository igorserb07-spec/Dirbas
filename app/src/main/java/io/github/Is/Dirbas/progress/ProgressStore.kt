package io.github.Is.Dirbas.progress

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import androidx.core.database.sqlite.transaction
import io.github.Is.Dirbas.AnswerStatus
import io.github.Is.Dirbas.DictationGrade
import io.github.Is.Dirbas.WordList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal class ProgressStore internal constructor(context: Context, name: String? = "dirbas_progress.db") :
    SQLiteOpenHelper(context, name, null, 2) {

    private val worker = Dispatchers.IO.limitedParallelism(1)
    private val writes = ProgressWriteQueue(worker) { write -> writableDatabase.transaction { write(this) } }
    val version = writes.version
    val hasWriteError = writes.hasWriteError
    suspend fun flush(): Boolean = writes.flush()

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE sessions (id TEXT PRIMARY KEY NOT NULL, started INTEGER NOT NULL, dictation INTEGER NOT NULL, planned INTEGER NOT NULL, state INTEGER NOT NULL DEFAULT 0)")
        db.execSQL("CREATE INDEX sessions_started ON sessions(started)")
        db.execSQL("CREATE TABLE turns (session TEXT NOT NULL, turn INTEGER NOT NULL, day INTEGER NOT NULL, card TEXT NOT NULL, label TEXT NOT NULL, grade TEXT NOT NULL, spelling TEXT, translation TEXT, PRIMARY KEY(session, turn))")
        db.execSQL("CREATE INDEX turns_day ON turns(day)")
        db.execSQL("CREATE TABLE mastery (card TEXT PRIMARY KEY NOT NULL, consecutive INTEGER NOT NULL, session TEXT NOT NULL, learned INTEGER)")
        db.execSQL("CREATE INDEX mastery_day ON mastery(learned)")
        db.execSQL("CREATE TABLE diagnostics (key TEXT PRIMARY KEY NOT NULL, count INTEGER NOT NULL)")
        upgradeV1(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion == 1 && newVersion == 2) upgradeV1(db)
        else throw android.database.sqlite.SQLiteException("Unsupported progress DB schema: $oldVersion -> $newVersion")
    }

    private fun upgradeV1(db: SQLiteDatabase) {
        db.execSQL("ALTER TABLE turns ADD COLUMN owner TEXT")
        db.execSQL("CREATE INDEX turns_owner ON turns(owner)")
        db.execSQL("CREATE INDEX turns_card ON turns(card)")
        db.execSQL("CREATE TABLE redacted_lists (owner TEXT PRIMARY KEY NOT NULL)")
    }

    fun start(id: String, dictation: Boolean, planned: Int, time: Long) =
        writes.enqueue { db ->
            val values = ContentValues().apply {
                put("id", id); put("started", time); put("dictation", if (dictation) 1 else 0); put("planned", planned)
            }
            db.insertWithOnConflict("sessions", null, values, SQLiteDatabase.CONFLICT_IGNORE)
        }

    fun stop(id: String, completed: Boolean) =
        writes.enqueue { db ->
            db.execSQL("UPDATE sessions SET state = ? WHERE id = ? AND state = 0", arrayOf<Any>(if (completed) 1 else 2, id))
        }

    fun record(
        id: String, turn: Int, card: String, label: String, answer: AnswerStatus?,
        dictation: DictationGrade?, time: Long, owner: String? = null
    ): kotlinx.coroutines.Deferred<Boolean> {
        val day = localDay(time)
        return writes.enqueue { db ->
            val inserted = db.insertWithOnConflict("turns", null, ContentValues().apply {
                put("session", id); put("turn", turn); put("day", day); put("card", card)
                put("owner", owner); put("label", if (owner != null && isRedacted(db, owner)) "" else label)
                put("grade", answer?.name ?: "SKIP"); put("spelling", dictation?.spelling?.name)
                put("translation", dictation?.translation?.name)
            }, SQLiteDatabase.CONFLICT_IGNORE)
            if (inserted != -1L && answer != null) {
                val previous = db.rawQuery("SELECT consecutive, session, learned FROM mastery WHERE card = ?", arrayOf(card)).use {
                    if (it.moveToFirst()) Mastery(it.getInt(0), it.getString(1), if (it.isNull(2)) null else it.getLong(2))
                    else Mastery()
                }
                val next = previous.record(answer == AnswerStatus.CORRECT, id, day)
                if (previous != next) {
                    db.replaceOrThrow("mastery", null, ContentValues().apply {
                        put("card", card); put("consecutive", next.consecutive); put("session", next.session)
                        if (next.learnedDay == null) putNull("learned") else put("learned", next.learnedDay)
                    })
                }
            }
        }
    }

    fun importError() = writes.enqueue { db ->
        db.execSQL("INSERT OR IGNORE INTO diagnostics VALUES ('import', 0)")
        db.execSQL("UPDATE diagnostics SET count = count + 1 WHERE key = 'import'")
    }

    fun forgetList(list: WordList) {
        val legacyWords = if (list.progressId.toIntOrNull() != null) list.words.toList() else emptyList()
        writes.enqueue { db ->
            db.execSQL("INSERT OR IGNORE INTO redacted_lists VALUES (?)", arrayOf(list.progressId))
            db.execSQL("UPDATE turns SET label='' WHERE owner=?", arrayOf(list.progressId))
            // v1 did not store an owner for historical rows; redact keys still mapped to this dictionary.
            if (legacyWords.isNotEmpty()) db.compileStatement("UPDATE turns SET label='' WHERE card=?").use { query ->
                for (word in legacyWords) {
                    query.bindString(1, cardKey(list, word))
                    query.executeUpdateDelete()
                }
            }
        }
    }

    fun clearHistory() = writes.enqueue { db ->
        for (table in listOf("turns", "sessions", "mastery", "diagnostics", "redacted_lists")) db.delete(table, null, null)
    }

    suspend fun exportHistory(): String {
        if (!flush()) throw java.io.IOException("Progress writes did not finish")
        return withContext(worker) { ProgressArchive.export(readableDatabase) }
    }

    suspend fun validateHistory(json: String) = withContext(Dispatchers.IO) { ProgressArchive.validate(json) }

    suspend fun importHistory(json: String) {
        validateHistory(json)
        if (!writes.enqueue { db -> ProgressArchive.restore(db, json) }.await()) {
            throw java.io.IOException("Progress import failed")
        }
    }

    private fun isRedacted(db: SQLiteDatabase, owner: String): Boolean =
        db.rawQuery("SELECT 1 FROM redacted_lists WHERE owner=?", arrayOf(owner)).use { it.moveToFirst() }

    suspend fun snapshot(period: ProgressPeriod, today: Long, goal: Int): ProgressSnapshot = withContext(worker) {
        val db = readableDatabase
        val range = arrayOf((today - period.days + 1).toString(), today.toString())
        val totals = db.rawQuery("""
            SELECT count(*), sum(grade='CORRECT'), sum(grade='TYPO'), sum(grade='WRONG'),
                   count(DISTINCT card), count(spelling), sum(spelling='CORRECT'), sum(translation='CORRECT')
            FROM turns WHERE day BETWEEN ? AND ? AND grade != 'SKIP'
        """.trimIndent(), range).use { it.moveToFirst(); List(8, it::getInt) }
        val difficult = db.rawQuery("""
            SELECT max(label), count(*), sum(grade='WRONG')
            FROM turns WHERE day BETWEEN ? AND ? AND grade != 'SKIP'
            GROUP BY card HAVING max(label) != '' AND count(*) >= 3 AND sum(grade='WRONG') > 0
            ORDER BY sum(grade='WRONG') * 1.0 / count(*) DESC, count(*) DESC, card LIMIT 5
        """.trimIndent(), range).use {
            buildList { while (it.moveToNext()) add(Difficult(it.getString(0), it.getInt(1), it.getInt(2))) }
        }
        val history = db.rawQuery("""
            SELECT s.started, s.dictation, s.planned, s.state,
                   sum(t.grade != 'SKIP'), sum(t.grade = 'CORRECT'), sum(t.grade = 'SKIP')
            FROM (SELECT * FROM sessions ORDER BY started DESC, id LIMIT 30) s
            LEFT JOIN turns t ON t.session=s.id GROUP BY s.id ORDER BY s.started DESC, s.id
        """.trimIndent(), null).use {
            buildList {
                while (it.moveToNext()) add(SessionLine(it.getLong(0), it.getInt(1) != 0, it.getInt(2),
                    it.getInt(3), it.getInt(4), it.getInt(5), it.getInt(6)))
            }
        }
        val met = db.rawQuery("""
            SELECT day FROM turns WHERE day <= ? AND grade != 'SKIP'
            GROUP BY day HAVING count(DISTINCT card) >= CAST(? AS INTEGER)
        """.trimIndent(), arrayOf(today.toString(), goal.toString())).use {
            buildSet { while (it.moveToNext()) add(it.getLong(0)) }
        }
        fun count(sql: String, args: Array<String>? = null) = db.rawQuery(sql, args).use { if (it.moveToFirst()) it.getInt(0) else 0 }
        val sessionTotals = db.rawQuery("SELECT count(*), sum(state=1), sum(dictation=1) FROM sessions", null).use {
            it.moveToFirst(); List(3, it::getInt)
        }
        ProgressSnapshot(
            totals[0], totals[1], totals[2], totals[3], totals[4],
            count("SELECT count(*) FROM mastery WHERE learned BETWEEN ? AND ?", range),
            count("SELECT count(DISTINCT card) FROM turns WHERE day = ? AND grade != 'SKIP'", arrayOf(today.toString())),
            goalStreak(met, today), totals[5], totals[6], totals[7], difficult, history,
            sessionTotals[0], sessionTotals[1], sessionTotals[2],
            count("SELECT count FROM diagnostics WHERE key = 'import'")
        )
    }

    companion object {
        @Volatile private var instance: ProgressStore? = null
        fun get(context: Context): ProgressStore = instance ?: synchronized(this) {
            instance ?: ProgressStore(context.applicationContext).also { instance = it }
        }
    }
}

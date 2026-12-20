package io.github.Is.Dirbas.progress

import android.content.ContentValues
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import com.google.gson.Strictness
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import com.google.gson.stream.JsonWriter
import java.io.IOException
import java.io.StringWriter

/** A versioned data exchange format, not an import of an executable SQLite database. */
internal object ProgressArchive {
    private const val LIMIT = 32 * 1024 * 1024
    private const val ROW_LIMIT = 500_000
    private val grades = setOf("CORRECT", "TYPO", "WRONG")

    private enum class Kind { KEY, LABEL, INTEGER, FLAG, STATE, GRADE, TURN_GRADE, DIAGNOSTIC }
    private data class Field(val name: String, val kind: Kind, val nullable: Boolean = false)
    private data class Table(val name: String, val fields: List<Field>)
    private fun f(name: String, kind: Kind, nullable: Boolean = false) = Field(name, kind, nullable)
    private val tables = listOf(
        Table("redacted_lists", listOf(f("owner", Kind.KEY))),
        Table("sessions", listOf(f("id", Kind.KEY), f("started", Kind.INTEGER), f("dictation", Kind.FLAG),
            f("planned", Kind.INTEGER), f("state", Kind.STATE))),
        Table("turns", listOf(f("session", Kind.KEY), f("turn", Kind.INTEGER), f("day", Kind.INTEGER),
            f("card", Kind.KEY), f("label", Kind.LABEL), f("grade", Kind.TURN_GRADE),
            f("spelling", Kind.GRADE, true), f("translation", Kind.GRADE, true), f("owner", Kind.KEY, true))),
        Table("mastery", listOf(f("card", Kind.KEY), f("consecutive", Kind.INTEGER), f("session", Kind.LABEL),
            f("learned", Kind.INTEGER, true))),
        Table("diagnostics", listOf(f("key", Kind.DIAGNOSTIC), f("count", Kind.INTEGER)))
    )

    fun export(db: SQLiteDatabase): String {
        val buffer = StringWriter()
        JsonWriter(buffer).use { out ->
            out.beginArray().value(1L)
            var rows = 0
            for (table in tables) {
                out.beginArray()
                db.query(table.name, table.fields.map { it.name }.toTypedArray(), null, null, null, null, null).use { cursor ->
                    while (cursor.moveToNext()) {
                        out.beginArray()
                        table.fields.forEachIndexed { i, field -> writeField(out, cursor, i, field.kind) }
                        out.endArray()
                        if (++rows > ROW_LIMIT || buffer.buffer.length > LIMIT) throw IOException("Progress archive is too large")
                    }
                }
                out.endArray()
            }
            out.endArray()
        }
        return buffer.toString()
    }

    private fun writeField(out: JsonWriter, cursor: Cursor, index: Int, kind: Kind) {
        if (cursor.isNull(index)) out.nullValue()
        else if (kind in setOf(Kind.INTEGER, Kind.FLAG, Kind.STATE)) out.value(cursor.getLong(index))
        else out.value(cursor.getString(index))
    }

    fun validate(json: String) = read(json) { _, _ -> }

    fun restore(db: SQLiteDatabase, json: String) {
        read(json) { table, values ->
            db.insertWithOnConflict(table.name, null, values, SQLiteDatabase.CONFLICT_IGNORE)
            when (table.name) {
                "sessions" -> db.execSQL("UPDATE sessions SET state=? WHERE id=? AND state=0",
                    arrayOf<Any>(values.getAsLong("state"), values.getAsString("id")))
                "diagnostics" -> db.execSQL("UPDATE diagnostics SET count=max(count,?) WHERE key=?",
                    arrayOf<Any>(values.getAsLong("count"), values.getAsString("key")))
            }
        }
        db.execSQL("UPDATE turns SET label='' WHERE label!='' AND owner IN (SELECT owner FROM redacted_lists)")
    }

    private fun read(json: String, row: (Table, ContentValues) -> Unit) {
        require(json.length <= LIMIT) { "Progress archive is too large" }
        JsonReader(json.reader()).use { input ->
            input.strictness = Strictness.STRICT
            input.beginArray()
            require(input.integer() == 1L) { "Unsupported progress format" }
            var rows = 0
            for (table in tables) {
                input.beginArray()
                while (input.hasNext()) {
                    require(++rows <= ROW_LIMIT) { "Too many progress rows" }
                    val values = ContentValues()
                    input.beginArray()
                    for (field in table.fields) {
                        if (input.peek() == JsonToken.NULL) {
                            require(field.nullable)
                            input.nextNull()
                            values.putNull(field.name)
                        } else when (field.kind) {
                            Kind.INTEGER, Kind.FLAG, Kind.STATE -> {
                                val n = input.integer()
                                require(when (field.name) {
                                    "day", "learned" -> n in -3_000_000L..3_000_000L
                                    "started" -> n in 0L..253_402_300_799_999L
                                    else -> n in 0L..when (field.kind) {
                                        Kind.FLAG -> 1L
                                        Kind.STATE -> 2L
                                        else -> Int.MAX_VALUE.toLong()
                                    }
                                })
                                values.put(field.name, n)
                            }
                            else -> {
                                require(input.peek() == JsonToken.STRING)
                                val value = input.nextString()
                                require(when (field.kind) {
                                    Kind.KEY -> value.length in 1..160
                                    Kind.LABEL -> value.length <= 160
                                    Kind.GRADE -> value in grades
                                    Kind.TURN_GRADE -> value == "SKIP" || value in grades
                                    Kind.DIAGNOSTIC -> value == "import"
                                    else -> false
                                })
                                values.put(field.name, value)
                            }
                        }
                    }
                    input.endArray()
                    row(table, values)
                }
                input.endArray()
            }
            input.endArray()
            require(input.peek() == JsonToken.END_DOCUMENT)
        }
    }

    private fun JsonReader.integer(): Long {
        require(peek() == JsonToken.NUMBER)
        return requireNotNull(nextString().toLongOrNull())
    }
}

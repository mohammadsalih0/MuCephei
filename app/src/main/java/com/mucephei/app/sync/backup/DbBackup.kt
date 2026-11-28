package com.mucephei.app.sync.backup

import android.content.ContentValues
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.util.Base64
import androidx.sqlite.db.SupportSQLiteDatabase
import com.google.gson.Gson
import com.google.gson.JsonNull
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.BufferedWriter
import java.io.File

/**
 * Table-agnostic database backup. Tables are written as one JSON row per line together with their column list.
 * A restore looks at what the CURRENT schema has: a column that no longer exists is dropped, a new required column
 * is filled with a sensible default, a table that is gone is skipped and reported. No entity class is needed, so
 * adding, changing or removing tables and columns in later versions cannot make an old backup unrestorable.
 */
internal object DbBackup {
    class Col(val name: String, val type: String, val notNull: Boolean, val default: String?, val pk: Int)

    private val gson = Gson()

    fun tables(db: SupportSQLiteDatabase): List<String> =
        db.query("SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%' AND name NOT IN ('android_metadata','room_master_table')")
            .use { c -> buildList { while (c.moveToNext()) add(c.getString(0)) } }

    fun columns(db: SupportSQLiteDatabase, table: String): List<Col> =
        db.query("PRAGMA table_info(`$table`)").use { c ->
            buildList {
                while (c.moveToNext()) add(
                    Col(c.getString(c.getColumnIndexOrThrow("name")), c.getString(c.getColumnIndexOrThrow("type")) ?: "",
                        c.getInt(c.getColumnIndexOrThrow("notnull")) == 1,
                        c.getString(c.getColumnIndexOrThrow("dflt_value")), c.getInt(c.getColumnIndexOrThrow("pk")))
                )
            }
        }

    fun count(db: SupportSQLiteDatabase, table: String): Int =
        try { db.query("SELECT COUNT(*) FROM `$table`").use { if (it.moveToFirst()) it.getInt(0) else 0 } } catch (e: Exception) { 0 }

    private fun cell(c: Cursor, i: Int) = when (c.getType(i)) {
        Cursor.FIELD_TYPE_NULL -> JsonNull.INSTANCE
        Cursor.FIELD_TYPE_INTEGER -> com.google.gson.JsonPrimitive(c.getLong(i))
        Cursor.FIELD_TYPE_FLOAT -> com.google.gson.JsonPrimitive(c.getDouble(i))
        Cursor.FIELD_TYPE_BLOB -> JsonObject().apply { addProperty("\$b", Base64.encodeToString(c.getBlob(i), Base64.NO_WRAP)) }
        else -> com.google.gson.JsonPrimitive(c.getString(i) ?: "")
    }

    /** Writes every readable row. A row that cannot be read is skipped; the rest still make it into the backup. */
    fun dump(db: SupportSQLiteDatabase, table: String, out: BufferedWriter): Pair<Int, Int> {
        var ok = 0
        var bad = 0
        try {
            db.query("SELECT * FROM `$table`").use { c ->
                while (true) {
                    val has = try { c.moveToNext() } catch (e: Exception) { bad++; break }
                    if (!has) break
                    try {
                        val row = JsonObject()
                        for (i in 0 until c.columnCount) row.add(c.getColumnName(i), cell(c, i))
                        out.write(gson.toJson(row)); out.newLine(); ok++
                    } catch (e: Exception) { bad++ }
                }
            }
        } catch (e: Exception) { bad++ }
        return ok to bad
    }

    private fun defaultFor(c: Col): Any = when {
        c.type.uppercase().contains("INT") -> 0L
        c.type.uppercase().let { it.contains("REAL") || it.contains("FLOA") || it.contains("DOUB") } -> 0.0
        c.type.uppercase().contains("BLOB") -> ByteArray(0)
        else -> ""
    }

    private fun put(v: ContentValues, c: Col, el: com.google.gson.JsonElement) {
        val t = c.type.uppercase()
        when {
            t.contains("INT") -> {
                val p = el.asJsonPrimitive
                v.put(c.name, if (p.isBoolean) (if (p.asBoolean) 1L else 0L) else p.asString.toDoubleOrNull()?.toLong() ?: 0L)
            }
            t.contains("REAL") || t.contains("FLOA") || t.contains("DOUB") -> v.put(c.name, el.asDouble)
            t.contains("BLOB") ->
                if (el.isJsonObject && el.asJsonObject.has("\$b")) v.put(c.name, Base64.decode(el.asJsonObject["\$b"].asString, Base64.NO_WRAP))
                else v.put(c.name, el.asString.toByteArray())
            else -> v.put(c.name, if (el.isJsonPrimitive) el.asString else gson.toJson(el))
        }
    }

    /**
     * Inserts the rows of [file] into [table]. Must run inside the caller's transaction. In merge mode a row only
     * replaces the one on this phone if it is newer (by version, then updatedAt, when the table has them).
     * Returns (rows written, rows skipped as older, rows that could not be used).
     */
    fun restore(db: SupportSQLiteDatabase, table: String, file: File, replace: Boolean, report: BackupReport): Triple<Int, Int, Int> {
        val cols = columns(db, table)
        if (cols.isEmpty()) {
            report.skipped.add("Table \u201C$table\u201D no longer exists in this version, so its data was not restored")
            return Triple(0, 0, 0)
        }
        if (replace) db.execSQL("DELETE FROM `$table`")
        val hasId = cols.any { it.name == "id" && it.pk > 0 }
        val hasVersion = cols.any { it.name == "version" }
        val hasUpdated = cols.any { it.name == "updatedAt" }
        var written = 0
        var older = 0
        var bad = 0
        file.useLines { lines ->
            for (line in lines) {
                if (line.isBlank()) continue
                try {
                    val obj = JsonParser.parseString(line).asJsonObject
                    val values = ContentValues()
                    var pkMissing = false
                    for (c in cols) {
                        val el = obj.get(c.name)
                        if (el == null || el.isJsonNull) {
                            if (c.pk > 0 && el == null) { pkMissing = true }
                            else if (c.notNull && c.default == null) {
                                when (val d = defaultFor(c)) {
                                    is Long -> values.put(c.name, d); is Double -> values.put(c.name, d)
                                    is ByteArray -> values.put(c.name, d); else -> values.put(c.name, d.toString())
                                }
                            } else if (!c.notNull) values.putNull(c.name)
                        } else put(values, c, el)
                    }
                    if (pkMissing) { bad++; continue }
                    if (!replace && hasId && (hasVersion || hasUpdated)) {
                        val id = values.getAsString("id")
                        val sel = listOfNotNull(if (hasVersion) "version" else null, if (hasUpdated) "updatedAt" else null).joinToString(",")
                        db.query("SELECT $sel FROM `$table` WHERE id = ?", arrayOf(id)).use { c ->
                            if (c.moveToFirst()) {
                                var i = 0
                                val lv = if (hasVersion) c.getLong(i++) else 0L
                                val lu = if (hasUpdated) c.getLong(i) else 0L
                                val iv = if (hasVersion) values.getAsLong("version") ?: 0L else 0L
                                val iu = if (hasUpdated) values.getAsLong("updatedAt") ?: 0L else 0L
                                if (iv < lv || (iv == lv && iu <= lu)) { older++; null } else Unit
                            } else Unit
                        } ?: continue
                    }
                    db.insert(table, SQLiteDatabase.CONFLICT_REPLACE, values)
                    written++
                } catch (e: Exception) {
                    bad++
                }
            }
        }
        return Triple(written, older, bad)
    }
}

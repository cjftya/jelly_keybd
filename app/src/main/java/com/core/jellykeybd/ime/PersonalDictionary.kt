package com.core.jellykeybd.ime

import android.content.Context
import android.content.ContentValues
import android.database.Cursor
import java.io.File
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.util.Locale

/** Access is serialized by SuggestionRepository, including settings resets. */
internal class PersonalDictionary(context: Context, databaseName: String = "personal-words.db") {
    private val personal = object : SQLiteOpenHelper(context, databaseName, null, SCHEMA_VERSION) {
        override fun onCreate(db: SQLiteDatabase) {
            createSchema(db)
        }
        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
        override fun onConfigure(db: SQLiteDatabase) {
            db.rawQuery("PRAGMA secure_delete=ON", null).use { it.moveToFirst() }
        }
    }

    /** Build a self-contained database, not a copy of a live DB/WAL pair. */
    fun snapshot(file: File) {
        SQLiteDatabase.openOrCreateDatabase(file, null).use { snapshot ->
            createSchema(snapshot)
            snapshot.version = SCHEMA_VERSION
            copyWords(personal.readableDatabase, snapshot)
        }
    }

    /** Only known data columns enter the live DB; never execute imported schema or SQL. */
    fun restore(file: File) {
        SQLiteDatabase.openDatabase(file.path, null,
            SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.NO_LOCALIZED_COLLATORS).use { source ->
            require(source.version == SCHEMA_VERSION)
            source.rawQuery("PRAGMA integrity_check", null).use {
                require(it.moveToFirst() && it.getString(0) == "ok" && !it.moveToNext())
            }
            source.rawQuery("SELECT type, sql FROM sqlite_master WHERE name='personal_words'", null).use {
                require(it.moveToFirst() && it.getString(0) == "table" &&
                    it.getString(1).startsWith("CREATE TABLE personal_words (", ignoreCase = true))
            }
            copyWords(source, personal.writableDatabase, replace = true)
        }
    }

    private fun copyWords(source: SQLiteDatabase, target: SQLiteDatabase, replace: Boolean = false) {
        target.beginTransaction()
        try {
            if (replace) target.delete("personal_words", null, null)
            source.rawQuery("SELECT language, normalized_word, word, search_key, use_count, " +
                "selected_count, last_used_at FROM personal_words", null).use { cursor ->
                var count = 0
                while (cursor.moveToNext()) {
                    require(++count <= 30000)
                    val language = cursor.getString(0)
                    val normalized = cursor.getString(1)
                    val word = cursor.getString(2)
                    val key = cursor.getString(3)
                    val uses = cursor.getLong(4)
                    val selected = cursor.getLong(5)
                    val lastUsed = cursor.getLong(6)
                    if (replace) {
                        require((0..3).all { cursor.getType(it) == Cursor.FIELD_TYPE_STRING })
                        require((4..6).all { cursor.getType(it) == Cursor.FIELD_TYPE_INTEGER })
                        require(language == "ko" || language == "en")
                        val korean = language == "ko"
                        require(isLearnable(word, korean))
                        require(normalized == if (korean) word else word.lowercase(Locale.ROOT))
                        require(key == SuggestionDictionary.lookupKey(normalized, korean))
                        require(uses in 0L..1000000L && selected in 0L..1000000L && lastUsed >= 0L)
                    }
                    target.insertOrThrow("personal_words", null, ContentValues().apply {
                        put("language", language); put("normalized_word", normalized)
                        put("word", word); put("search_key", key)
                        put("use_count", uses); put("selected_count", selected); put("last_used_at", lastUsed)
                    })
                }
            }
            target.setTransactionSuccessful()
        } finally { target.endTransaction() }
    }

    private companion object {
        const val SCHEMA_VERSION = 1

        fun createSchema(db: SQLiteDatabase) {
            db.execSQL("""CREATE TABLE personal_words (
                language TEXT NOT NULL, normalized_word TEXT NOT NULL, word TEXT NOT NULL, search_key TEXT NOT NULL,
                use_count INTEGER NOT NULL, selected_count INTEGER NOT NULL, last_used_at INTEGER NOT NULL,
                PRIMARY KEY(language, normalized_word)) WITHOUT ROWID""")
            db.execSQL("CREATE INDEX personal_search ON personal_words(language, search_key)")
        }
    }

    fun matches(args: Array<String>): List<String> = buildList {
        val now = System.currentTimeMillis()
        personal.readableDatabase.rawQuery("""
            SELECT word FROM personal_words
            WHERE language=? AND search_key>=? AND search_key<?
            ORDER BY (use_count + 2.0 * selected_count) /
              (1.0 + max(0, ? - last_used_at) / 2592000000.0) DESC,
              last_used_at DESC, word LIMIT 12
        """.trimIndent(), args + now.toString()).use { cursor ->
            while (cursor.moveToNext()) add(cursor.getString(0))
        }
    }

    fun learn(word: String, korean: Boolean, selected: Boolean) {
        if (!isLearnable(word, korean)) return
        val language = if (korean) "ko" else "en"
        val canonical = if (korean) word else word.lowercase(Locale.ROOT)
        val searchKey = SuggestionDictionary.lookupKey(canonical, korean)
        val now = System.currentTimeMillis()
        val db = personal.writableDatabase
        db.beginTransaction()
        try {
            // Avoid SQLite UPSERT syntax (not available on all API 24 devices).
            val statement = db.compileStatement("""UPDATE personal_words SET
                use_count=min(use_count+?,1000000), selected_count=min(selected_count+?,1000000),
                last_used_at=?, word=? WHERE language=? AND normalized_word=?""")
            val direct = if (selected) 0L else 1L
            val chosen = if (selected) 1L else 0L
            val updated = statement.use {
                it.bindLong(1,direct); it.bindLong(2,chosen); it.bindLong(3,now)
                it.bindString(4,word); it.bindString(5,language); it.bindString(6,canonical)
                it.executeUpdateDelete()
            }
            if (updated == 0) {
                db.execSQL("INSERT INTO personal_words VALUES (?,?,?,?,?,?,?)",
                    arrayOf<Any>(language, canonical, word, searchKey, direct, chosen, now))
                db.rawQuery("SELECT count(*) FROM personal_words", null).use { cursor ->
                    if (cursor.moveToFirst() && cursor.getInt(0) > 30000) {
                        db.execSQL("""DELETE FROM personal_words WHERE (language || ':' || normalized_word) IN
                            (SELECT language || ':' || normalized_word FROM personal_words
                             ORDER BY (use_count + 2.0*selected_count) /
                             (1.0 + max(0, ? - last_used_at)/2592000000.0), last_used_at LIMIT 500)""",
                            arrayOf(now))
                    }
                }
            }
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }

    fun close() = personal.close()

    fun clearPersonal() {
        val db = personal.writableDatabase
        db.delete("personal_words", null, null)
    }
}

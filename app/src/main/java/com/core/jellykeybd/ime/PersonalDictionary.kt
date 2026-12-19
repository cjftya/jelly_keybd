package com.core.jellykeybd.ime

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.util.Locale

/** Access is serialized by SuggestionRepository, including settings resets. */
internal class PersonalDictionary(context: Context) {
    private val personal = object : SQLiteOpenHelper(context, "personal-words.db", null, 1) {
        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL("""CREATE TABLE personal_words (
                language TEXT NOT NULL, normalized_word TEXT NOT NULL, word TEXT NOT NULL, search_key TEXT NOT NULL,
                use_count INTEGER NOT NULL, selected_count INTEGER NOT NULL, last_used_at INTEGER NOT NULL,
                PRIMARY KEY(language, normalized_word)) WITHOUT ROWID""")
            db.execSQL("CREATE INDEX personal_search ON personal_words(language, search_key)")
        }
        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
        override fun onConfigure(db: SQLiteDatabase) {
            db.rawQuery("PRAGMA secure_delete=ON", null).use { it.moveToFirst() }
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

    fun clearPersonal() {
        val db = personal.writableDatabase
        db.delete("personal_words", null, null)
    }
}

package com.core.jellykeybd.ime

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.util.Log
import java.io.File
import java.util.Locale
import java.util.zip.GZIPInputStream

/** All I/O is called off the UI thread. Serialize accesses, including settings reset. */
internal class SuggestionRepository private constructor(private val context: Context) {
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

    private val dictionary by lazy {
        val path = File(context.noBackupFilesDir, "dictionary-v1-installed.db")
        if (!path.exists()) {
            val pending = File(path.parentFile, "dictionary-v1-installed.tmp")
            // AAPT strips the .gz suffix and decompresses those assets. Use a stable .pack name.
            GZIPInputStream(context.assets.open("suggestions/dictionary-v1.pack")).use { input ->
                pending.outputStream().use { output -> input.copyTo(output) }
            }
            check(pending.renameTo(path)) { "Could not install dictionary" }
        }
        SQLiteDatabase.openDatabase(path.path, null, SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.NO_LOCALIZED_COLLATORS)
    }

    private val legacyKorean by lazy { loadLegacy(true) }
    private val legacyEnglish by lazy { loadLegacy(false) }

    private fun loadLegacy(korean: Boolean): SuggestionDictionary {
        val language = if (korean) "ko" else "en"
        return context.assets.open("suggestions/$language-words.txt").bufferedReader().useLines {
            SuggestionDictionary(it, korean)
        }
    }

    private inline fun readSource(source: String, read: () -> Unit) {
        try {
            read()
        } catch (failure: Exception) {
            // Never log entered words or database query arguments.
            Log.w("JellySuggestions", "$source unavailable: ${failure.javaClass.simpleName}")
        }
    }

    @Synchronized
    fun suggest(context: SuggestionContext, korean: Boolean, personalized: Boolean): List<String> {
        if (context.prefix.isEmpty()) {
            return (if (korean) SuggestionDictionary.koreanNext else SuggestionDictionary.englishNext)[context.previousWord].orEmpty()
        }
        val language = if (korean) "ko" else "en"
        val key = SuggestionDictionary.lookupKey(context.prefix, korean)
        if (key.isEmpty()) return emptyList()
        val args = arrayOf(language, key, prefixUpperBound(key))
        val candidates = mutableListOf<String>()
        if (personalized) readSource("personal dictionary") {
            val now = System.currentTimeMillis()
            personal.readableDatabase.rawQuery("""
                SELECT word FROM personal_words
                WHERE language=? AND search_key>=? AND search_key<?
                ORDER BY (use_count + 2.0 * selected_count) /
                  (1.0 + max(0, ? - last_used_at) / 2592000000.0) DESC,
                  last_used_at DESC, word LIMIT 12
            """.trimIndent(), args + now.toString()).use { cursor ->
                while (cursor.moveToNext()) candidates.add(cursor.getString(0))
            }
        }
        var baseAvailable = false
        readSource("indexed dictionary") {
            dictionary.rawQuery("""
            SELECT word FROM words WHERE language=? AND search_key>=? AND search_key<?
            ORDER BY score DESC, word LIMIT 12
            """.trimIndent(), args).use { cursor ->
                while (cursor.moveToNext()) candidates.add(cursor.getString(0))
            }
            baseAvailable = true
        }
        if (!baseAvailable) readSource("legacy dictionary") {
            candidates.addAll((if (korean) legacyKorean else legacyEnglish).suggest(context))
        }
        return candidates.map { SuggestionDictionary.matchCase(it, context.prefix, korean) }
            .distinctBy { if (korean) it else it.lowercase(Locale.ROOT) }.take(3)
    }

    @Synchronized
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
                    arrayOf(language, canonical, word, searchKey, direct, chosen, now))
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

    @Synchronized
    fun clearPersonal() {
        val db = personal.writableDatabase
        db.delete("personal_words", null, null)
    }

    companion object {
        @Volatile private var instance: SuggestionRepository? = null
        fun get(context: Context): SuggestionRepository = instance ?: synchronized(this) {
            instance ?: SuggestionRepository(context.applicationContext).also { instance = it }
        }
    }
}

internal fun prefixUpperBound(key: String): String =
    key.dropLast(1) + (key.last().code + 1).toChar()

internal fun isLearnable(word: String, korean: Boolean): Boolean =
    word.length in 2..31 && if (korean) word.all { it in '가'..'힣' || it in 'ㄱ'..'ㅣ' }
    else word.first().isLetter() && word.last().isLetter() &&
        word.all { it in 'a'..'z' || it in 'A'..'Z' || it == '\'' }

package com.core.jellykeybd.ime

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import android.database.sqlite.SQLiteDatabase
import android.util.Log
import java.util.concurrent.locks.ReentrantReadWriteLock
import kotlin.concurrent.read
import kotlin.concurrent.write
import java.io.File
import java.util.Locale
import java.util.zip.GZIPInputStream

/** All I/O is called off the UI thread. Coordinate personal data access across the IME and settings. */
internal class SuggestionRepository private constructor(private val context: Context) {

    private val personal = PersonalDictionary(context)
    private val _personalRevision = MutableStateFlow(0L)
    val personalRevision = _personalRevision.asStateFlow()

    // Fair ordering keeps writes from starving. Never hold a personal lock for
    // dictionary installation, indexed lookups or storage provider I/O.
    private val personalLock = ReentrantReadWriteLock(true)
    fun backupPersonal(uri: Uri) = withTemporaryDatabase { file ->
        personalLock.read { personal.snapshot(file) }
        file.inputStream().use { input ->
            val output = checkNotNull(context.contentResolver.openOutputStream(uri, "wt"))
            output.use { PersonalBackupArchive.write(input, it) }
        }
    }

    fun restorePersonal(uri: Uri) = withTemporaryDatabase { file ->
        val input = checkNotNull(context.contentResolver.openInputStream(uri))
        input.use { archive ->
            file.outputStream().use { PersonalBackupArchive.read(archive, it) }
        }
        personalLock.write {
            personal.restore(file)
            _personalRevision.value++
        }
    }

    private inline fun withTemporaryDatabase(action: (File) -> Unit) {
        val file = File.createTempFile("personal-backup-", ".db", context.cacheDir)
        try { action(file) }
        finally {
            SQLiteDatabase.deleteDatabase(file)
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
            candidates.addAll(personalLock.read { personal.matches(args) })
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

    fun learn(word: String, korean: Boolean, selected: Boolean) =
        personalLock.write { personal.learn(word, korean, selected) }

    fun clearPersonal(): Unit = personalLock.write {
        personal.clearPersonal()
        _personalRevision.value += 1L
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

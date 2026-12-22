package com.core.jellykeybd.ime

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.UUID
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PersonalDictionaryBackupTest {
    private lateinit var context: Context
    private lateinit var name: String
    private lateinit var dictionary: PersonalDictionary
    private lateinit var snapshot: File

    @Before fun setup() {
        context = InstrumentationRegistry.getInstrumentation().targetContext
        name = "backup-test-${UUID.randomUUID()}.db"
        dictionary = PersonalDictionary(context, name)
        snapshot = File.createTempFile("backup-test-", ".db", context.cacheDir)
    }

    @After fun cleanup() {
        dictionary.close()
        context.deleteDatabase(name)
        SQLiteDatabase.deleteDatabase(snapshot)
    }

    @Test fun restoreReplacesRowsAndPreservesCounts() {
        repeat(3) { dictionary.learn("hello", false, false) }
        dictionary.learn("hello", false, true)
        dictionary.learn("ㅋㅋㅋ", true, false)
        dictionary.snapshot(snapshot)
        dictionary.clearPersonal()
        dictionary.learn("other", false, false)
        dictionary.restore(snapshot)
        assertEquals(listOf("hello"), dictionary.matches(arrayOf("en", "he", "hf")))
        assertEquals(emptyList<String>(), dictionary.matches(arrayOf("en", "ot", "ou")))
        SQLiteDatabase.openDatabase(context.getDatabasePath(name).path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
            db.rawQuery("SELECT use_count, selected_count FROM personal_words WHERE word='hello'", null).use {
                check(it.moveToFirst())
                assertEquals(3, it.getInt(0))
                assertEquals(1, it.getInt(1))
            }
            db.rawQuery("SELECT count(*) FROM personal_words", null).use {
                check(it.moveToFirst())
                assertEquals(2, it.getInt(0))
            }
        }
    }

    @Test fun invalidRowRollsBackReplacement() {
        dictionary.learn("hello", false, false)
        dictionary.snapshot(snapshot)
        SQLiteDatabase.openDatabase(snapshot.path, null, SQLiteDatabase.OPEN_READWRITE).use {
            it.execSQL("UPDATE personal_words SET use_count=-1")
        }
        dictionary.clearPersonal()
        dictionary.learn("other", false, false)
        assertThrows(IllegalArgumentException::class.java) { dictionary.restore(snapshot) }
        assertEquals(listOf("other"), dictionary.matches(arrayOf("en", "ot", "ou")))
    }

    @Test fun emptyBackupClearsExistingData() {
        dictionary.snapshot(snapshot)
        dictionary.learn("hello", false, false)
        dictionary.restore(snapshot)
        assertEquals(emptyList<String>(), dictionary.matches(arrayOf("en", "he", "hf")))
    }
}

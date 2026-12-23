package com.core.jellykeybd.ime

import android.os.Build
import android.view.inputmethod.InputConnection
import android.view.inputmethod.SurroundingText
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.lang.reflect.Proxy
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SuggestionCommitTest {
    @Test fun acceptsPartialSurroundingTextWithoutExtractedTextAndRejectsStalePrefix() {
        assumeTrue(Build.VERSION.SDK_INT >= 31)
        val calls = mutableListOf<String>()
        val connection = Proxy.newProxyInstance(
            InputConnection::class.java.classLoader, arrayOf(InputConnection::class.java)
        ) { _, method, args ->
            when (method.name) {
                "getSurroundingText" -> SurroundingText("앞 hel!", 5, 5, 120)
                "getExtractedText" -> error("Absolute offset already available")
                "setComposingRegion" -> calls.add("region ${args!![0]} ${args[1]}")
                "commitText" -> calls.add("commit ${args!![0]}")
                else -> true
            }
        } as InputConnection
        val session = InputSession()
        assertEquals(false, session.acceptSuggestion(connection, SuggestionContext("ha", null), "hat", false))
        assertEquals(true, calls.isEmpty())
        assertEquals(true, session.acceptSuggestion(connection, SuggestionContext("hel", null), "hello", false))
        assertEquals(listOf("region 122 125", "commit hello"), calls)
    }
}

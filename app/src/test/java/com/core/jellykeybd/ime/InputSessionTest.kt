package com.core.jellykeybd.ime

import android.view.inputmethod.InputConnection
import java.lang.reflect.Proxy
import org.junit.Assert.assertEquals
import org.junit.Test

class InputSessionTest {
    private val edits = mutableListOf<String>()
    private val editor = Proxy.newProxyInstance(
        InputConnection::class.java.classLoader,
        arrayOf(InputConnection::class.java)
    ) { _, method, args ->
        when (method.name) {
            "setComposingText", "commitText" -> edits.add("${method.name}:${args?.get(0)}")
            "finishComposingText" -> edits.add(method.name)
            else -> true
        }
    } as InputConnection

    private val session = InputSession { 100L }

    @Test fun replacesOldCompositionWhenFinalMoves() {
        session.consonant(editor, "ㄱㅋㄲ", 650)
        session.vowel(editor, 'ㅣ')
        session.vowel(editor, 'ㆍ')
        session.consonant(editor, "ㄴㄹ", 650)
        edits.clear()
        session.vowel(editor, 'ㅣ')
        assertEquals(listOf("commitText:가", "setComposingText:니"), edits)
    }

    @Test fun cursorMoveFinishesCompositionAndResetsMultiTap() {
        session.selection(editor, 4, 4, -1)
        session.consonant(editor, "ㄱㅋㄲ", 650)
        session.selection(editor, 5, 5, 5)
        edits.clear()
        session.selection(editor, 2, 2, -1)
        session.consonant(editor, "ㄱㅋㄲ", 650)
        assertEquals(listOf("finishComposingText", "setComposingText:ㄱ"), edits)
    }

    @Test fun cheonjiinSpaceFinishesCompositionBeforeInsertingASpace() {
        session.consonant(editor, "ㄱㅋㄲ", 650)
        session.vowel(editor, 'ㅣ')
        session.vowel(editor, 'ㆍ')
        edits.clear()

        session.space(editor, finishCompositionFirst = true)
        assertEquals(listOf("finishComposingText"), edits)

        session.space(editor, finishCompositionFirst = true)
        assertEquals(listOf("finishComposingText", "commitText: "), edits)
    }

    @Test fun cheonjiinSpaceLetsTheSameKeyStartANewCompositionWithoutWaiting() {
        session.consonant(editor, "ㄱㅋㄲ", 650)
        edits.clear()

        session.space(editor, finishCompositionFirst = true)
        session.consonant(editor, "ㄱㅋㄲ", 650)
        assertEquals(listOf("finishComposingText", "setComposingText:ㄱ"), edits)
    }

    @Test fun qwertySpaceInsertsASpaceOnTheFirstTap() {
        session.text(editor, "A")
        edits.clear()

        session.space(editor, finishCompositionFirst = false)
        assertEquals(listOf("commitText: "), edits)
    }

    @Test fun newEditorDoesNotInheritThePreviousComposition() {
        session.consonant(editor, "ㄱㅋㄲ", 650)
        session.finish(editor)
        session.start(null)
        edits.clear()
        session.consonant(editor, "ㄱㅋㄲ", 650)
        assertEquals(listOf("setComposingText:ㄱ"), edits)
    }
}

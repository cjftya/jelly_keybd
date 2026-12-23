package com.core.jellykeybd.ime

import android.view.inputmethod.InputConnection
import java.lang.reflect.Proxy
import org.junit.Assert.assertEquals
import org.junit.Test

class InputSessionTest {
    @Test fun deletesOneVisibleCharacterWithoutRemovingItsNeighbor() {
        val iterator = java.text.BreakIterator.getCharacterInstance(java.util.Locale.ROOT)
        for (item in listOf("❤️", "👨‍👩‍👧", "👍🏽", "🇰🇷", "가", "e\u0301", "a")) {
            assertEquals(item.length, lastCharacterLength("앞" + item, iterator))
        }
    }

    private val edits = mutableListOf<String>()
    private val calls = mutableListOf<String>()
    private val editor = Proxy.newProxyInstance(
        InputConnection::class.java.classLoader,
        arrayOf(InputConnection::class.java)
    ) { _, method, args ->
        calls.add(method.name)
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

    @Test fun punctuationReplacesOneComposingSymbolUntilSpaceConfirmsIt() {
        session.selection(editor, 3, 3, -1)
        session.punctuation(editor, ".,?!")
        session.selection(editor, 4, 4, 4)
        repeat(4) { session.punctuation(editor, ".,?!") }
        session.space(editor, finishCompositionFirst = false)
        session.space(editor, finishCompositionFirst = false)
        session.punctuation(editor, ".,?!")

        assertEquals(
            listOf(
                "setComposingText:.", "setComposingText:,", "setComposingText:?",
                "setComposingText:!", "setComposingText:.", "finishComposingText",
                "commitText: ", "setComposingText:."
            ),
            edits
        )
    }

    @Test fun punctuationStartsOverAfterCursorMovesOrAnotherKeyIsEntered() {
        session.selection(editor, 3, 3, -1)
        session.punctuation(editor, ".,?!")
        session.selection(editor, 4, 4, 4)
        session.selection(editor, 1, 1, -1)
        session.punctuation(editor, ".,?!")
        session.text(editor, "x")
        session.punctuation(editor, ".,?!")
        session.punctuation(editor, ".,-/")

        assertEquals(
            listOf(
                "setComposingText:.", "finishComposingText", "setComposingText:.",
                "finishComposingText", "commitText:x", "setComposingText:.",
                "finishComposingText", "setComposingText:."
            ),
            edits
        )
    }

    @Test fun punctuationFinishesHangulAndSpaceConfirmsTheSymbol() {
        session.consonant(editor, "ㄱㅋㄲ", 650)
        edits.clear()
        session.punctuation(editor, ".,?!")
        session.space(editor, finishCompositionFirst = true)

        assertEquals(listOf("finishComposingText", "setComposingText:.", "finishComposingText"), edits)
    }

    @Test fun firstPunctuationAfterGanadaStaysInTheSameEditorBatch() {
        session.selection(editor, 0, 0, -1)
        for (group in listOf("ㄱㅋㄲ", "ㄴㄹ", "ㄷㅌㄸ")) {
            session.consonant(editor, group, 650)
            session.vowel(editor, 'ㅣ')
            session.vowel(editor, 'ㆍ')
        }
        session.selection(editor, 3, 3, 3)
        calls.clear()
        edits.clear()
        session.punctuation(editor, ".,?!")
        assertEquals(listOf("beginBatchEdit", "finishComposingText", "setComposingText", "endBatchEdit"), calls)
        session.selection(editor, 4, 4, 4)
        repeat(4) { session.punctuation(editor, ".,?!") }
        assertEquals(listOf("finishComposingText", "setComposingText:.", "setComposingText:,",
            "setComposingText:?", "setComposingText:!", "setComposingText:."), edits)
    }

    @Test fun backspaceRemovesThePendingSymbolAndResetsTheCycle() {
        session.punctuation(editor, ".,?!")
        session.punctuation(editor, ".,?!")
        session.delete(editor)
        session.punctuation(editor, ".,?!")

        assertEquals(
            listOf("setComposingText:.", "setComposingText:,", "commitText:", "finishComposingText", "setComposingText:."),
            edits
        )
    }

    @Test fun newEditorDoesNotInheritThePreviousComposition() {
        session.consonant(editor, "ㄱㅋㄲ", 650)
        session.finish(editor)
        session.start(null)
        edits.clear()
        session.consonant(editor, "ㄱㅋㄲ", 650)
        assertEquals(listOf("setComposingText:ㄱ"), edits)
    }

    @Test fun tracksRepeatedJamoAcrossCheonjiinCompositionBoundaries() {
        session.learningEnabled = true
        repeat(3) {
            session.consonant(editor, "ㄱㅋㄲ", 650)
            session.consonant(editor, "ㄱㅋㄲ", 650)
            assertEquals(false, session.space(editor, finishCompositionFirst = true))
        }
        assertEquals("ㅋㅋㅋ", session.typedWord)
        assertEquals(true, session.space(editor, finishCompositionFirst = true))
    }

    @Test fun tracksQwertyWordsAndResetsOnEditorChange() {
        session.learningEnabled = true
        session.selection(editor, 0, 0, -1)
        session.text(editor, "G")
        session.selection(editor, 1, 1, -1)
        session.text(editor, "i")
        session.selection(editor, 2, 2, -1)
        session.text(editor, "t")
        assertEquals("Git", session.typedWord)
        session.start(null)
        assertEquals("", session.typedWord)
    }

    @Test fun disablesTrackingInPrivateFields() {
        session.learningEnabled = true
        session.text(editor, "test")
        session.learningEnabled = false
        session.text(editor, "secret")
        assertEquals("", session.typedWord)
    }

    @Test fun lateCallbacksDoNotDiscardRapidEnglishTyping() {
        session.selection(editor, 0, 0, -1)
        session.learningEnabled = true
        session.text(editor, "j")
        session.text(editor, "e")
        session.selection(editor, 1, 1, -1)
        session.selection(editor, 2, 2, -1)
        for (letter in "lly") session.text(editor, letter.toString())
        session.selection(editor, 5, 5, -1)
        assertEquals("jelly", session.typedWord)
        session.selection(editor, 2, 2, -1)
        assertEquals("", session.typedWord)
    }

    @Test fun intermediateCursorDoesNotFinishNewHangulComposition() {
        session.selection(editor, 4, 4, -1)
        session.learningEnabled = true
        for (letter in "ㄱㅏㄴㅏ") session.jamo(editor, letter)
        session.selection(editor, 5, 5, -1)
        session.selection(editor, 6, 6, 6)
        session.jamo(editor, 'ㄴ')
        assertEquals("가난", session.typedWord)
    }

    @Test fun selectingTextInvalidatesQueuedEdits() {
        session.selection(editor, 0, 0, -1)
        session.learningEnabled = true
        session.text(editor, "a")
        session.text(editor, "b")
        session.selection(editor, 0, 1, -1)
        assertEquals("", session.typedWord)
        assertEquals(true, session.hasSelection)
    }

    @Test fun movingBackToAnUnreportedOffsetClearsLearning() {
        session.selection(editor, 0, 0, -1)
        session.learningEnabled = true
        session.text(editor, "j")
        session.text(editor, "e")
        session.selection(editor, 1, 1, -1, previousEnd = 2)
        assertEquals("", session.typedWord)
    }

    @Test fun newEditorDoesNotInheritUnacknowledgedPositions() {
        session.selection(editor, 0, 0, -1)
        session.learningEnabled = true
        session.text(editor, "a")
        session.text(editor, "b")
        session.start(null)
        session.selection(editor, 1, 1, -1)
        session.text(editor, "ok")
        session.selection(editor, 3, 3, -1)
        assertEquals("ok", session.typedWord)
    }

    @Test fun delayedCheonjiinCallbacksKeepRepeatedJamoUntilSpace() {
        session.selection(editor, 0, 0, -1)
        session.learningEnabled = true
        repeat(3) {
            session.consonant(editor, "ㄱㅋㄲ", 650)
            session.consonant(editor, "ㄱㅋㄲ", 650)
            assertEquals(false, session.space(editor, true))
        }
        session.selection(editor, 1, 1, -1, previousEnd = 0)
        session.selection(editor, 3, 3, -1, previousEnd = 1)
        assertEquals("ㅋㅋㅋ", session.typedWord)
    }

    @Test fun deletingEmojiKeepsQueuedHangulAndLearningAligned() {
        val emoji = "👨‍👩‍👧"
        val connection = Proxy.newProxyInstance(
            InputConnection::class.java.classLoader, arrayOf(InputConnection::class.java)
        ) { _, method, args ->
            when (method.name) {
                "getTextBeforeCursor" -> "앞$emoji"
                "deleteSurroundingText" -> {
                    assertEquals(emoji.length, args!![0])
                    true
                }
                else -> true
            }
        } as InputConnection
        session.selection(connection, 1, 1, -1)
        session.learningEnabled = true
        session.text(connection, emoji)
        session.delete(connection)
        session.consonant(connection, "ㄱㅋㄲ", 650)
        session.selection(connection, 1, 1, -1)
        session.vowel(connection, 'ㅣ')
        assertEquals("기", session.typedWord)
    }

    @Test fun suggestionUsesAbsoluteOffsetOfPartialWindow() {
        val result = replacement("앞 hel!", 5, 5, 120, false)
        assertEquals(Replacement(SuggestionContext("hel", null), 125, false), result)
    }

    @Test fun suggestionRejectsSelectionOrMidWordCursor() {
        assertEquals(null, replacement("hello", 2, 4, 0, false))
        assertEquals(null, replacement("hello", 2, 2, 0, false))
        assertEquals(null, replacement("hello", 6, 6, 0, false))
    }

    @Test fun unknownOffsetsCannotBecomeAbsolutePositions() {
        assertEquals(null, replacement("한글", 2, 2, -1, true)!!.end)
        assertEquals(null, replacement("한글", 2, 2, Int.MAX_VALUE, true)!!.end)
    }
}

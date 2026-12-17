package com.core.jellykeybd.keyboard

import org.junit.Assert.assertEquals
import org.junit.Test

class KeyboardModeTest {
    @Test
    fun koreanNumbersLeadToThreeSymbolPagesAndBackToKorean() {
        val mode = KeyboardMode()
        val koreanPunctuation = keyboardRows(mode, ShiftState.OFF, "↵")[2].keys.last()
        assertEquals(KeyAction.PUNCTUATION, koreanPunctuation.action)
        assertEquals(".,?!", koreanPunctuation.value)
        mode.select(KeyAction.NUMBER)
        val numbers = keyboardRows(mode, ShiftState.OFF, "↵")
        assertEquals("!@#", numbers.last().keys.first().label)
        assertEquals(".,-/", numbers[2].keys.last().value)
        assertEquals(KeyAction.PUNCTUATION, numbers[2].keys.last().action)

        mode.select(KeyAction.SYMBOL)
        assertEquals(Board.SYMBOLS, mode.board)
        listOf("!?", "+×", "`|").forEachIndexed { index, prefix ->
            val rows = keyboardRows(mode, ShiftState.OFF, "↵")
            assertEquals(4, rows.size)
            assertEquals(prefix, rows.first().keys.take(2).joinToString("") { it.value })
            assertEquals("${index + 1}/3", rows.last().keys[2].label)
            assertEquals(KeyAction.DELETE, rows[0].keys.last().action)
            assertEquals(KeyAction.ENTER, rows[1].keys.last().action)
            assertEquals(koreanPunctuation, rows[2].keys.last())
            mode.select(KeyAction.NEXT_SYMBOL_PAGE)
        }
        assertEquals(0, mode.symbolPage)
        mode.select(KeyAction.RETURN_TO_LETTERS)
        assertEquals(Board.KOREAN, mode.board)
    }

    @Test
    fun qwertySymbolsKeepTheNumberRowAndReturnToTheActiveAlphabet() {
        val mode = KeyboardMode()
        mode.reset(Board.ENGLISH, Board.KOREAN)
        mode.select(KeyAction.SYMBOL)
        assertEquals(Board.QWERTY_SYMBOLS, mode.board)

        listOf("+×", "`~").forEachIndexed { index, prefix ->
            val rows = keyboardRows(mode, ShiftState.OFF, "검색")
            assertEquals(5, rows.size)
            assertEquals("1234567890", rows.first().keys.joinToString("") { it.value })
            assertEquals(prefix, rows[1].keys.take(2).joinToString("") { it.value })
            assertEquals("${index + 1}/2", rows[3].keys.first().label)
            assertEquals("검색", rows.last().keys.last().label)
            mode.select(KeyAction.NEXT_SYMBOL_PAGE)
        }
        assertEquals(0, mode.symbolPage)
        mode.select(KeyAction.RETURN_TO_LETTERS)
        assertEquals(Board.ENGLISH, mode.board)
    }

    @Test
    fun koreanQwertyUsesTheSelectedLayoutAfterLanguageAndSymbolSwitches() {
        val mode = KeyboardMode()
        mode.setKoreanBoard(Board.KOREAN_QWERTY)
        mode.reset(Board.KOREAN, Board.KOREAN)
        val rows = keyboardRows(mode, ShiftState.OFF, "↵")
        assertEquals("1234567890", rows[0].keys.joinToString("") { it.label })
        assertEquals("ㅂㅈㄷㄱㅅㅛㅕㅑㅐㅔ", rows[1].keys.joinToString("") { it.label })
        assertEquals("ㅁㄴㅇㄹㅎㅗㅓㅏㅣ", rows[2].keys.joinToString("") { it.label })
        assertEquals("ㅋㅌㅊㅍㅠㅜㅡ", rows[3].keys.drop(1).dropLast(1).joinToString("") { it.label })
        assertEquals(listOf("!#1", "한/영", "'", "⎵", ".", "↵"), rows.last().keys.map { it.label })
        assertEquals("ㅃㅉㄸㄲㅆㅛㅕㅑㅒㅖ", keyboardRows(mode, ShiftState.ONCE, "↵")[1].keys.joinToString("") { it.label })

        mode.select(KeyAction.LANGUAGE)
        assertEquals(Board.ENGLISH, mode.board)
        mode.select(KeyAction.LANGUAGE)
        assertEquals(Board.KOREAN_QWERTY, mode.board)
        mode.select(KeyAction.SYMBOL)
        assertEquals(Board.QWERTY_SYMBOLS, mode.board)
        assertEquals("가", keyboardRows(mode, ShiftState.OFF, "↵").last().keys.first().label)
        mode.select(KeyAction.RETURN_TO_LETTERS)
        assertEquals(Board.KOREAN_QWERTY, mode.board)

        mode.setKoreanBoard(Board.KOREAN)
        assertEquals(Board.KOREAN, mode.board)
    }
}

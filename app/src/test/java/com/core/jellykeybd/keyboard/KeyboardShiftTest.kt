package com.core.jellykeybd.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyboardShiftTest {
    private val mode = KeyboardMode().apply { reset(Board.ENGLISH, Board.ENGLISH) }
    private val shift = KeyboardShift()

    @Test
    fun singleTapCapitalizesJustTheNextLetter() {
        shift.tap(1000, 300)
        assertFalse(shift.consumeKey(Board.ENGLISH, Key("1")))
        assertEquals("Q", firstLetter().value)
        assertTrue(shift.consumeKey(Board.ENGLISH, firstLetter()))
        assertEquals("q", firstLetter().value)
    }

    @Test
    fun doubleTapLocksUntilTheNextShiftTap() {
        shift.tap(1000, 300)
        shift.tap(1300, 300)
        assertEquals(ShiftState.LOCKED, shift.state)
        val shiftKey = keyboardRows(mode, shift.state, "↵")[3].keys.first()
        assertEquals("⇪", shiftKey.label)
        repeat(2) {
            assertEquals("Q", firstLetter().value)
            assertFalse(shift.consumeKey(Board.ENGLISH, firstLetter()))
        }
        shift.tap(1400, 300)
        assertEquals("q", firstLetter().value)
    }

    @Test
    fun slowOrInterruptedTapsCancelOneShotShift() {
        shift.tap(1000, 300)
        shift.tap(1301, 300)
        assertEquals(ShiftState.OFF, shift.state)
        shift.tap(2000, 300)
        shift.cancelDoubleTap()
        shift.tap(2100, 300)
        assertEquals(ShiftState.OFF, shift.state)
    }

    @Test
    fun koreanShiftNeverLocks() {
        shift.tap(1000, null)
        shift.tap(1100, null)
        assertEquals(ShiftState.OFF, shift.state)
        shift.tap(1200, null)
        assertTrue(shift.consumeKey(Board.KOREAN_QWERTY, Key("ㅃ", KeyAction.HANGUL_JAMO)))
        assertEquals(ShiftState.OFF, shift.state)
    }

    private fun firstLetter() = keyboardRows(mode, shift.state, "↵")[1].keys.first()
}

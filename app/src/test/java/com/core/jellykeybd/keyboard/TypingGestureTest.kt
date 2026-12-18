package com.core.jellykeybd.keyboard

import org.junit.Assert.*
import org.junit.Test

class TypingGestureTest {
    @Test fun overlappingTapMarginIsSmallAndTimeLimited() {
        val tap = TypingGesture(0f, 0f, 0L, false)
        assertEquals(2f, tap.overlapMargin(8f, 1f, 80L, 40f), .01f)
        assertEquals(0f, tap.overlapMargin(8f, 1f, 200L, 40f), .01f)
        assertEquals(0f, tap.overlapMargin(16f, 0f, 80L, 40f), .01f)
    }

    private val space = TypingGesture(100f, 50f, 200L, true)

    @Test fun onlyQuickShortTapsGetExtraMargin() {
        assertEquals(11f, space.tapSlop(112f, 50f, 290L, 6f, 40f), .01f)
        assertEquals(6f, space.tapSlop(112f, 50f, 390L, 6f, 40f), .01f)
        assertEquals(6f, space.tapSlop(120f, 50f, 290L, 6f, 40f), .01f)
        assertEquals(7f, space.tapSlop(107f, 50f, 250L, 5f, 20f), .01f)
    }

    @Test fun smallAndDiagonalMotionsDoNotStartCursorMovement() {
        assertEquals(0, space.cursorSteps(117f, 50f))
        assertEquals(0, space.cursorSteps(120f, 62f))
        assertFalse(space.dragging)
    }

    @Test fun dragTracksDistanceAndCanReverseWithoutInsertingSpace() {
        assertEquals(1, space.cursorSteps(118f, 50f))
        assertEquals(0, space.cursorSteps(118f, 50f))
        assertEquals(2, space.cursorSteps(136f, 50f))
        assertEquals(-3, space.cursorSteps(100f, 50f))
        assertTrue(space.dragging)
    }

    @Test fun overlappingKeysDisableCursorMovement() {
        space.disableCursor()
        assertEquals(0, space.cursorSteps(50f, 50f))
        assertFalse(space.dragging)
        assertEquals(0, TypingGesture(0f, 0f, 0L, false).cursorSteps(55f, 0f))
    }

    @Test fun secondFingerStopsDragButKeepsSpaceConsumed() {
        assertEquals(-2, space.cursorSteps(76f, 50f))
        space.disableCursor()
        assertEquals(0, space.cursorSteps(100f, 50f))
        assertTrue(space.dragging)
    }

    @Test fun deletionAcceleratesInBoundedStages() {
        assertEquals(listOf(65L, 65L, 48L, 48L, 36L, 36L),
            listOf(0, 9, 10, 29, 30, 999).map(::deleteInterval))
    }
}

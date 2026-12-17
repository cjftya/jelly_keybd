package com.core.jellykeybd.geometry

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyboardGeometryTest {
    private val geometry = KeyboardGeometry(900, 800, 1f, 24)

    @Test fun leftResizeKeepsRightEdgeAndEnforcesMinimumWidth() {
        val initial = geometry.restore(null)
        val resized = geometry.drag(initial, Grip.LEFT, 1000, 0)
        assertEquals(initial.left + initial.width, resized.left + resized.width)
        assertEquals(260, resized.width)
    }

    @Test fun cornerMovesTwoEdgesIndependentlyAndPreservesBottom() {
        val initial = geometry.restore(null)
        val resized = geometry.drag(initial, Grip.TOP_RIGHT, 44, -37)
        assertEquals(initial.left, resized.left)
        assertEquals(initial.width + 44, resized.width)
        assertEquals(initial.height + 37, resized.height)
        assertEquals(initial.bottom, resized.bottom)
    }

    @Test fun savedHeightRecoversAfterTemporarySpaceConstraint() {
        val original = geometry.drag(geometry.restore(null), Grip.TOP, 0, -90)
        val saved = geometry.save(original)
        val constrained = KeyboardGeometry(900, 800, 1f, 24, viewHeightLimit = 252)
        val fitted = constrained.restore(saved)

        assertEquals(228, fitted.height)
        assertEquals(0, fitted.bottom)
        val narrower = constrained.drag(fitted, Grip.RIGHT, -50, 0)
        val updated = constrained.save(narrower, saved, heightChanged = false)
        assertEquals(original.copy(width = original.width - 50), geometry.restore(updated))
    }

    @Test fun availableSpaceBelowMinimumHeightAlsoLimitsDrag() {
        val constrained = KeyboardGeometry(900, 800, 1f, 24, viewHeightLimit = 150)
        val initial = constrained.restore(null)
        val resized = constrained.drag(initial, Grip.TOP, 0, -100)
        val moved = constrained.drag(initial, Grip.MOVE, 0, -100)

        assertEquals(126, initial.height)
        assertEquals(initial, resized)
        assertEquals(initial, moved)
    }

    @Test fun movementClampsToScreenAndRoundTripsByRatio() {
        val initial = geometry.restore(null)
        val moved = geometry.drag(initial, Grip.MOVE, -1000, -1000)
        assertEquals(0, moved.left)
        assertTrue(moved.bottom in 1..112)
        assertEquals(initial.height, moved.height)
        assertEquals(moved, geometry.restore(geometry.save(moved)))
    }
}

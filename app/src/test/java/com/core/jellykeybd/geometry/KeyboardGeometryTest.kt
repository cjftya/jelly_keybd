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

    @Test fun movementClampsToScreenAndRoundTripsByRatio() {
        val initial = geometry.restore(null)
        val moved = geometry.drag(initial, Grip.MOVE, -1000, -1000)
        assertEquals(0, moved.left)
        assertTrue(moved.bottom in 1..112)
        assertEquals(initial.height, moved.height)
        assertEquals(moved, geometry.restore(geometry.save(moved)))
    }
}

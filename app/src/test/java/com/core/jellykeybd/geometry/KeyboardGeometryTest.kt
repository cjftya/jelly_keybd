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

    @Test fun resizeContinuesAcrossMeasuredHeightChanges() {
        val original = geometry.restore(null)
        val first = geometry.drag(original, Grip.TOP, 0, -25)
        assertEquals(original.height, first.fitHeight(original.height).height)

        val second = geometry.drag(original, Grip.TOP, 0, -50)
        assertEquals(original.height + 50, second.fitHeight(original.height + 50).height)
        assertEquals(second, geometry.restore(geometry.save(second)))
    }

    @Test fun movingUpUsesAvailableSpaceWithoutChangingSavedOffset() {
        val original = geometry.restore(null)
        val moved = geometry.drag(original, Grip.MOVE, 0, -40)
        val limited = moved.fitHeight(original.height + 10)

        assertEquals(original.height, limited.height)
        assertEquals(10, limited.bottom)
        assertEquals(40, moved.fitHeight(original.height + 40).bottom)
        assertEquals(moved, geometry.restore(geometry.save(moved)))
    }

    @Test fun savedHeightRecoversAfterTemporarySpaceConstraint() {
        val original = geometry.drag(geometry.restore(null), Grip.TOP, 0, -90)
        val saved = geometry.save(original)
        val fitted = geometry.restore(saved).fitHeight(228)

        assertEquals(228, fitted.height)
        assertEquals(0, fitted.bottom)
        assertEquals(original, geometry.restore(saved).fitHeight(500))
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

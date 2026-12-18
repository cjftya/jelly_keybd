package com.core.jellykeybd.geometry

import org.junit.Assert.assertEquals
import org.junit.Test

class KeyboardGeometryTest {
    private val geometry = KeyboardGeometry(900, 800, 1f, 24)

    @Test fun portraitDefaultUsesMoreSpaceButRespectsHeightCap() {
        assertEquals(312, KeyboardGeometry(400, 800, 1f, 24).restore(null).height)
        assertEquals(324, KeyboardGeometry(400, 900, 1f, 24).restore(null).height)
    }

    @Test fun landscapeDefaultRetainsPreviousHeight() {
        assertEquals(280, geometry.restore(null).height)
    }

    @Test fun customHeightIsPreservedInsteadOfApplyingNewDefault() {
        val portrait = KeyboardGeometry(400, 800, 1f, 24)
        val saved = SavedPlacement(0f, 1f, .35f, 0f)
        assertEquals(280, portrait.restore(saved).height)
    }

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

    @Test fun topGripChangesOnlyHeightAndKeepsBottomAnchored() {
        val original = geometry.restore(null)
        val taller = geometry.drag(original, Grip.TOP, 80, -40)
        val shorter = geometry.drag(taller, Grip.TOP, -70, 60)

        assertEquals(original.copy(height = original.height + 40), taller)
        assertEquals(original.copy(height = original.height - 20), shorter)
        assertEquals(taller, geometry.restore(geometry.save(taller)))
    }

    @Test fun savedHeightRecoversAfterTemporarySpaceConstraint() {
        val original = geometry.drag(geometry.restore(null), Grip.TOP, 0, -90)
        val saved = geometry.save(original)
        val fitted = geometry.restore(saved).fitHeight(228)

        assertEquals(228, fitted.height)
        assertEquals(0, fitted.bottom)
        assertEquals(original, geometry.restore(saved).fitHeight(500))
    }

    @Test fun legacyVerticalOffsetIsIgnoredAndNotSavedAgain() {
        val original = geometry.restore(null)
        val legacy = geometry.save(original).copy(bottom = .12f)
        assertEquals(original, geometry.restore(legacy))
        assertEquals(0f, geometry.save(original).bottom, 0f)
    }

    @Test fun emptyToolbarDragMovesOnlyHorizontallyAndPersists() {
        val original = geometry.restore(null)
        val moved = geometry.drag(original, Grip.MOVE_HORIZONTAL, 52, -120)
        assertEquals(original.copy(left = original.left + 52), moved)
        assertEquals(moved, geometry.restore(geometry.save(moved, heightChanged = false)))
        assertEquals(original, geometry.drag(original, Grip.MOVE_HORIZONTAL, 0, 100))
    }

    @Test fun horizontalMoveClampsBothEdgesAndKeepsFullWidthKeyboardFixed() {
        val original = geometry.restore(null)
        assertEquals(original.copy(left = 0), geometry.drag(original, Grip.MOVE_HORIZONTAL, -1000, 100))
        assertEquals(original.copy(left = 900 - original.width),
            geometry.drag(original, Grip.MOVE_HORIZONTAL, 1000, -100))
        val full = original.copy(left = 0, width = 900)
        assertEquals(full, geometry.drag(full, Grip.MOVE_HORIZONTAL, 500, 100))
    }

    @Test fun horizontalMovePreservesPreviouslySavedHeight() {
        val original = geometry.drag(geometry.restore(null), Grip.TOP, 0, -75)
        val saved = geometry.save(original)
        val moved = geometry.drag(original, Grip.MOVE_HORIZONTAL, -50, 90)
        assertEquals(saved.height, geometry.save(moved, saved, heightChanged = false).height, 0f)
        assertEquals(moved, geometry.restore(geometry.save(moved, saved, heightChanged = false)))
    }

    @Test fun heightPreviewKeepsHostInsetStableForTopAndCornerDrags() {
        val start = geometry.restore(null)
        val initial = start.height + 24
        val preview = geometry.beginHeightPreview(initial)
        val measured = preview.extent + 24
        assertEquals(481, preview.extent)
        for (grip in listOf(Grip.TOP, Grip.TOP_LEFT, Grip.TOP_RIGHT)) {
            for (dy in listOf(-300, -20, 50, 300, 0)) {
                val next = geometry.drag(start, grip, 0, dy)
                assertEquals(next, next.fitHeight(preview.extent))
                assertEquals(initial, measured - preview.insetOffset(measured))
            }
        }
    }

    @Test fun previewUsesActualHeightsWhenParentConstrainsTheView() {
        val preview = geometry.beginHeightPreview(240)
        assertEquals(0, preview.insetOffset(240))
        assertEquals(80, preview.insetOffset(320))
        assertEquals(0, preview.insetOffset(200))
    }

    @Test fun topResizeClampsToHeightLimits() {
        val original = geometry.restore(null)
        assertEquals(original.copy(height = 180), geometry.drag(original, Grip.TOP, 0, 1000))
        assertEquals(original.copy(height = 481), geometry.drag(original, Grip.TOP, 0, -1000))
    }
}

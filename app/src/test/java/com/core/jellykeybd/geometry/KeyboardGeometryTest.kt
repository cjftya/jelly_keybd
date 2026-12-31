package com.core.jellykeybd.geometry

import org.junit.Assert.assertEquals
import org.junit.Test

class KeyboardGeometryTest {
    private val geometry = KeyboardGeometry(900, 800, 1f, 24)

    @Test fun portraitDefaultUsesStableHeight() {
        assertEquals(324, KeyboardGeometry(400, 800, 1f, 24).restore(null).height)
        assertEquals(324, KeyboardGeometry(400, 900, 1f, 24).restore(null).height)
    }

    @Test fun landscapeDefaultUsesStableHeight() {
        assertEquals(324, geometry.restore(null).height)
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

    @Test fun rightEdgeIgnoresVerticalDrift() {
        val initial = geometry.restore(null)
        val resized = geometry.drag(initial, Grip.RIGHT, 44, -37)
        assertEquals(initial.left, resized.left)
        assertEquals(initial.width + 44, resized.width)
        assertEquals(initial.height, resized.height)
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

    @Test fun heightPreviewKeepsHostInsetStableForTopDrags() {
        val start = geometry.restore(null)
        val initial = start.height + 24
        val preview = geometry.beginHeightPreview(initial)
        val measured = preview.extent + 24
        assertEquals(656, preview.extent)
        for (dy in listOf(-300, -20, 50, 300, 0)) {
            val next = geometry.drag(start, Grip.TOP, 0, dy)
            assertEquals(next, next.fitHeight(preview.extent))
            assertEquals(initial, measured - preview.insetOffset(measured))
        }
    }

    @Test fun previewUsesActualHeightsWhenParentConstrainsTheView() {
        val preview = geometry.beginHeightPreview(240)
        assertEquals(0, preview.insetOffset(240))
        assertEquals(80, preview.insetOffset(320))
        assertEquals(0, preview.insetOffset(200))
    }

    @Test fun requestedHeightStaysStableWhenViewportChanges() {
        val initial = KeyboardGeometry(400, 800, 1f, 24)
        val smaller = KeyboardGeometry(400, 650, 1f, 24)
        val saved = initial.save(initial.restore(null).copy(height = 320))
        assertEquals(320, smaller.restore(saved).height)
        assertEquals(320, initial.restore(saved).height)
        assertEquals(initial.restore(null).height, smaller.restore(null).height)
    }

    @Test fun migrationPreservesLegacyHeightAndDoesNotRecomputeItLater() {
        val initial = KeyboardGeometry(400, 1600, 2f, 48)
        val legacy = SavedPlacement(0f, 1f, .4f, 0f)
        val migrated = initial.migrate(legacy)
        assertEquals(320f, migrated.heightDp!!, 0f)
        assertEquals(initial.restore(legacy), initial.restore(migrated))
        assertEquals(migrated, initial.migrate(migrated))
        assertEquals(320, KeyboardGeometry(400, 650, 1f, 24).restore(migrated).height)
    }

    @Test fun constrainedHorizontalResizePreservesRequestedHeight() {
        val initial = KeyboardGeometry(400, 800, 1f, 24)
        val saved = initial.save(initial.restore(null).copy(height = 400))
        val smaller = KeyboardGeometry(400, 400, 1f, 24)
        val clamped = smaller.restore(saved)
        val resized = smaller.drag(clamped, Grip.RIGHT, -50, 0)
        val updated = smaller.save(resized, saved, heightChanged = false)
        assertEquals(400f, updated.heightDp!!, 0f)
        assertEquals(400, initial.restore(updated).height)
    }

    @Test fun defaultHeightRecoversAfterTemporaryViewportConstraint() {
        val small = KeyboardGeometry(400, 400, 1f, 24)
        val saved = small.save(small.restore(null), heightChanged = false)
        assertEquals(324, KeyboardGeometry(400, 800, 1f, 24).restore(saved).height)
    }

    @Test fun delayedStoreUpdatesCannotReplaceNewerGesture() {
        val overrides = PlacementOverrides()
        val first = geometry.save(geometry.restore(null))
        val latest = geometry.save(geometry.restore(null).copy(height = 400))
        val profile = "standard_portrait"
        overrides.reconcile(emptyMap(), 3)
        overrides.record(profile, first, 3)
        overrides.record(profile, latest, 3)
        assertEquals(latest, overrides.reconcile(mapOf(profile to first), 3)[profile])
        assertEquals(latest, overrides.reconcile(mapOf(profile to latest), 3)[profile])
        overrides.record(profile, null, 3)
        assertEquals(null, overrides.reconcile(mapOf(profile to latest), 3)[profile])
        assertEquals(emptyMap<String, SavedPlacement>(), overrides.reconcile(emptyMap(), 4))
        assertEquals(false, overrides.record(profile, latest, 3))
        assertEquals(emptyMap<String, SavedPlacement>(), overrides.reconcile(emptyMap(), 4))
    }

    @Test fun topResizeClampsToHeightLimits() {
        val original = geometry.restore(null)
        assertEquals(original.copy(height = 180), geometry.drag(original, Grip.TOP, 0, 1000))
        assertEquals(original.copy(height = 656), geometry.drag(original, Grip.TOP, 0, -1000))
    }

    @Test fun rotationAndFoldingShareHeightButKeepHorizontalPlacement() {
        val phone = KeyboardGeometry(360, 820, 1f, 20)
        val unfolded = KeyboardGeometry(1000, 800, 1f, 20)
        val saved = phone.save(phone.restore(null).copy(height = 350))
        val wide = SavedPlacement(.1f, .7f, .5f, 0f, 410f)
        assertEquals(Placement(100, 700, 350, 0), unfolded.restore(wide, saved.heightDp))
        assertEquals(350, unfolded.restore(null, saved.heightDp).height)
        val resized = unfolded.save(unfolded.restore(wide).copy(height = 380))
        assertEquals(380, phone.restore(saved, resized.heightDp).height)
    }

    @Test fun splitScreenWidthChangeCannotStoreClampedHeight() {
        val short = KeyboardGeometry(800, 400, 1f, 20)
        val shown = short.restore(null, 350f)
        assertEquals(260, shown.height)
        val moved = short.save(shown.copy(width = 550), heightChanged = false, sharedHeightDp = 350f)
        assertEquals(350, KeyboardGeometry(800, 490, 1f, 20).restore(moved).height)
        assertEquals(700, KeyboardGeometry(1600, 980, 2f, 40).restore(null, moved.heightDp).height)
    }

    @Test fun migrationPrefersCurrentProfileAndSkipsForeignFractions() {
        val old = SavedPlacement(0f, 1f, .4f, 0f)
        val profiles = mapOf("phone" to old, "tablet" to old.copy(heightDp = 410f))
        assertEquals(320f, geometry.migrationSource(profiles, "phone")!!.second.heightDp!!, 0f)
        assertEquals(410f, geometry.migrationSource(profiles, "other")!!.second.heightDp!!, 0f)
        assertEquals(null, geometry.migrationSource(mapOf("phone" to old), "other"))
    }

    @Test fun sharedHeightSurvivesLateProfileWritesAndClearsOnReset() {
        val session = PlacementOverrides()
        val saved = geometry.save(geometry.restore(null).copy(height = 355))
        session.record("phone", saved, 0)
        session.reconcile(emptyMap(), 0)
        assertEquals(355f, session.heightDp!!, 0f)
        session.record("tablet", null, 0)
        assertEquals(324f, session.heightDp!!, 0f)
        session.reconcile(emptyMap(), 1)
        assertEquals(null, session.heightDp)
        assertEquals(false, session.record("phone", saved, 0))
        assertEquals(null, session.heightDp)
    }
}

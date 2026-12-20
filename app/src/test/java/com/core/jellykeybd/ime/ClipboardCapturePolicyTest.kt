package com.core.jellykeybd.ime

import org.junit.Assert.*
import org.junit.Test

class ClipboardCapturePolicyTest {
    @Test fun hiddenKeyboardIgnoresStaleEditorButVisiblePrivateFieldStillBlocks() {
        assertTrue(shouldCaptureClipboardChange(false, false, false))
        assertTrue(shouldCaptureClipboardChange(false, true, false))
        assertTrue(shouldCaptureClipboardChange(true, true, false))
        assertFalse(shouldCaptureClipboardChange(true, false, false))
        assertFalse(shouldCaptureClipboardChange(false, false, true))
        assertFalse(shouldCaptureClipboardChange(true, false, true))
    }

    @Test fun distinctTextsWithSameTimestampAreBothCaptured() {
        val tracker = ClipboardTextTracker()
        assertTrue(tracker.observe(listOf("첫 번째"), 100))
        assertTrue(tracker.observe(listOf("두 번째"), 100))
        assertFalse(tracker.observe(listOf("두 번째"), 100))
    }

    @Test fun savedIdentityPreventsDeletedCurrentClipFromReappearingAfterRestart() {
        val tracker = ClipboardTextTracker()
        assertTrue(tracker.observe(listOf("A"), 100))
        val restored = ClipboardTextTracker()
        restored.restore(tracker.savedTimestamp, tracker.savedFingerprint)
        assertFalse(restored.observe(listOf("A"), 100))
        assertTrue(restored.observe(listOf("B"), 100))
        assertTrue(restored.observe(listOf("B"), 101))
    }

    @Test fun legacyTimestampIsMigratedWithoutDuplicatingCurrentClip() {
        val tracker = ClipboardTextTracker()
        tracker.restore(100, null)
        assertFalse(tracker.observe(listOf("A"), 100))
        assertNotNull(tracker.savedFingerprint)
        assertTrue(tracker.observe(listOf("B"), 100))
    }

    @Test fun zeroTimestampStillDeduplicatesRepeatedReadsButAllowsNewText() {
        val tracker = ClipboardTextTracker()
        assertTrue(tracker.observe(listOf("A"), 0))
        assertFalse(tracker.observe(listOf("A"), 0))
        assertTrue(tracker.observe(listOf("B"), 0))
        tracker.clearObservation()
        assertTrue(tracker.observe(listOf("B"), 0))
    }

    @Test fun pendingReadsKeepCopyOrderAndBoundMemory() {
        val reads = PendingClipboardReads<String>(3)
        listOf("A", "A", "B", "C", "D").forEach(reads::offer)
        assertEquals(listOf("B", "C", "D"), reads.drain())
        assertTrue(reads.drain().isEmpty())
    }

    @Test fun multipleItemsCannotCollideThroughConcatenation() {
        val tracker = ClipboardTextTracker()
        assertTrue(tracker.observe(listOf("ab", "c"), 100))
        assertTrue(tracker.observe(listOf("a", "bc"), 100))
    }
}

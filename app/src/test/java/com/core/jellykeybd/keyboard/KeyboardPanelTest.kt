package com.core.jellykeybd.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyboardPanelTest {
    @Test
    fun clipboardPageCountUsesTheNumberOfCardsThatFit() {
        assertEquals(1, clipboardPageCount(0, 6))
        assertEquals(1, clipboardPageCount(6, 6))
        assertEquals(2, clipboardPageCount(7, 6))
        assertEquals(3, clipboardPageCount(20, 8))
    }

    @Test
    fun clipboardNavigationHasNoKeyboardReturnButton() {
        val navigation = panelNavigation(0, 2)
        assertEquals(listOf(KeyAction.PANEL_PAGE, KeyAction.PANEL_STATUS, KeyAction.PANEL_PAGE),
            navigation.map { it.action })
    }

    @Test
    fun emojiWithVariationSelectorIsCommittedAsOneKey() {
        val keys = emojiRows(1).flatMap { it.keys }
        assertTrue(keys.any { it.action == KeyAction.TEXT && it.value == "❤️" })
    }

    @Test
    fun holdSelectsBeforeReleaseAndDoesNotPasteOrToggleAgain() {
        val events = mutableListOf<String>()
        val press = ClipboardPress<String>({ events.add("select $it") }, { events.add("tap $it") })
        press.start("image")
        press.hold()
        assertEquals(listOf("select image"), events)
        press.release(650)
        assertEquals(listOf("select image"), events)
    }

    @Test
    fun delayedHoldCallbackAndCanceledTouchesCannotPaste() {
        val events = mutableListOf<String>()
        val press = ClipboardPress<String>({ events.add("select $it") }, { events.add("tap $it") })
        press.start("text")
        press.release(ClipboardPress.HOLD_MS)
        press.hold()
        press.start("canceled")
        press.cancel()
        press.hold()
        press.release(500)
        press.start("short")
        press.release(100)
        assertEquals(listOf("select text", "tap short"), events)
    }
}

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
}

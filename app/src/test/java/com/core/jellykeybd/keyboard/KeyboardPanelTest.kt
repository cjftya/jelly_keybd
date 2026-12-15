package com.core.jellykeybd.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyboardPanelTest {
    @Test
    fun clipboardPreviewPreservesOriginalPasteText() {
        val text = "  첫 줄\n둘째 줄\t끝  "
        val item = panelRows(KeyboardPanel.CLIPBOARD, 0, listOf(text)).first().keys.single()

        assertEquals(KeyAction.PASTE_CLIP, item.action)
        assertEquals("첫 줄 둘째 줄 끝", item.label)
        assertEquals(text, item.value)
    }

    @Test
    fun clipboardPagesKeepEntriesAndEmptyStateSeparateFromNavigation() {
        val clips = List(5) { "클립 ${it + 1}" }
        assertEquals(2, panelPageCount(KeyboardPanel.CLIPBOARD, clips.size))
        val secondPage = panelRows(KeyboardPanel.CLIPBOARD, 1, clips)
        assertEquals(listOf("클립 5"), secondPage.dropLast(1).flatMap { row -> row.keys.map { it.value } })
        assertEquals(KeyAction.PANEL_STATUS, panelRows(KeyboardPanel.CLIPBOARD, 0, emptyList()).first().keys.single().action)
    }

    @Test
    fun emojiWithVariationSelectorIsCommittedAsOneKey() {
        val keys = panelRows(KeyboardPanel.EMOJI, 1, emptyList()).flatMap { it.keys }
        assertTrue(keys.any { it.action == KeyAction.TEXT && it.value == "❤️" })
    }
}

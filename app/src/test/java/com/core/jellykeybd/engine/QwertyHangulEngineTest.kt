package com.core.jellykeybd.engine

import org.junit.Assert.assertEquals
import org.junit.Test

class QwertyHangulEngineTest {
    @Test
    fun aVowelMovesOnlyTheLastConsonantOfACompoundFinal() {
        val engine = QwertyHangulEngine()
        "ㄱㅏㅂㅅ".forEach { engine.input(it) }
        assertEquals("값", engine.composing)
        assertEquals(CompositionUpdate("갑", "사"), engine.input('ㅏ'))
    }

    @Test
    fun backspaceUnwindsCompoundVowelsAndFinals() {
        val engine = QwertyHangulEngine()
        "ㄱㅗㅏㄴㅈ".forEach { engine.input(it) }
        assertEquals("괁", engine.composing)
        listOf("관", "과", "고", "ㄱ", "").forEach { expected ->
            assertEquals(CompositionUpdate("", expected), engine.backspace())
        }
    }

    @Test
    fun consecutiveConsonantsDoNotCycle() {
        val engine = QwertyHangulEngine()
        engine.input('ㄱ')
        assertEquals(CompositionUpdate("ㄱ", "ㄱ"), engine.input('ㄱ'))
    }
}

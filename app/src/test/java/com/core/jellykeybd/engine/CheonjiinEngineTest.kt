package com.core.jellykeybd.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CheonjiinEngineTest {
    private val engine = CheonjiinEngine()
    private var now = 0L

    private fun consonant(group: String, delay: Long = 80): CompositionUpdate {
        now += delay
        return engine.consonant(group, now, 650)
    }

    private fun vowels(strokes: String): CompositionUpdate = strokes.map(engine::vowel).last()

    @Test fun composesKoreanAndMovesFinalToNextSyllable() {
        consonant("ㄱㅋㄲ")
        vowels("ㅣㆍ")
        assertEquals("간", consonant("ㄴㄹ").composing)
        assertEquals(CompositionUpdate("가", "니"), vowels("ㅣ"))
    }

    @Test fun cyclesConsonantsAndSeparatesTapsOutsideInterval() {
        consonant("ㄱㅋㄲ")
        assertEquals("ㅋ", consonant("ㄱㅋㄲ").composing)
        assertEquals("ㄲ", consonant("ㄱㅋㄲ").composing)
        assertEquals(CompositionUpdate("ㄲ", "ㄱ"), consonant("ㄱㅋㄲ", 651))
    }

    @Test fun composesComplexVowelsAndDeletesEachStroke() {
        consonant("ㅇㅁ")
        assertEquals("왜", vowels("ㆍㅡㅣㆍㅣ").composing)
        assertEquals("와", engine.backspace()?.composing)
        assertEquals("외", engine.backspace()?.composing)
        assertEquals("오", engine.backspace()?.composing)
        assertEquals("ㅇㆍ", engine.backspace()?.composing)
        assertEquals("ㅇ", engine.backspace()?.composing)
        assertEquals("", engine.backspace()?.composing)
        assertNull(engine.backspace())
    }

    @Test fun combinesFinalsAndMovesSecondToNextSyllable() {
        consonant("ㅇㅁ")
        vowels("ㅣㆍ")
        consonant("ㄱㅋㄲ")
        assertEquals("앇", consonant("ㅅㅎㅆ").composing)
        assertEquals(CompositionUpdate("악", "시"), vowels("ㅣ"))
    }

    @Test fun recognizesFinalsWhoseSecondConsonantRequiresCycling() {
        consonant("ㅈㅊㅉ")
        vowels("ㅣ")
        consonant("ㄴㄹ")
        consonant("ㄴㄹ")
        assertEquals("질ㄷ", consonant("ㄷㅌㄸ").composing)
        assertEquals("짍", consonant("ㄷㅌㄸ").composing)
        assertEquals("질", engine.backspace()?.composing)
    }

    @Test fun deletesOrCarriesThePendingConsonant() {
        consonant("ㄱㅋㄲ")
        vowels("ㅣㆍ")
        consonant("ㄴㄹ")
        assertEquals("간ㅅ", consonant("ㅅㅎㅆ").composing)
        assertEquals("간", engine.backspace()?.composing)
        consonant("ㅅㅎㅆ")
        assertEquals(CompositionUpdate("간", "시"), vowels("ㅣ"))
    }

    @Test fun repeatedDotsCycleWithoutCommittingTheSyllable() {
        consonant("ㄱㅋㄲ")
        vowels("ㅣ")
        repeat(4) {
            assertEquals(CompositionUpdate("", "가"), vowels("ㆍ"))
            assertEquals(CompositionUpdate("", "갸"), vowels("ㆍ"))
        }
        assertEquals("걔", vowels("ㅣ").composing)
        engine.reset()
        vowels("ㅡ")
        repeat(4) {
            assertEquals(CompositionUpdate("", "ㅜ"), vowels("ㆍ"))
            assertEquals(CompositionUpdate("", "ㅠ"), vowels("ㆍ"))
        }
        assertEquals("ㅝ", vowels("ㅣ").composing)
    }

    @Test fun standaloneDotsCycleAndDeleteTogether() {
        repeat(4) {
            assertEquals(CompositionUpdate("", "ㆍ"), vowels("ㆍ"))
            assertEquals(CompositionUpdate("", "ㆍㆍ"), vowels("ㆍ"))
        }
        assertEquals(CompositionUpdate("", ""), engine.backspace())
        assertNull(engine.backspace())
        consonant("ㄱㅋㄲ")
        assertEquals("겨", vowels("ㆍㆍㆍㆍㅣ").composing)
    }

    @Test fun resetClearsCompositionAndTapTiming() {
        consonant("ㄱㅋㄲ")
        engine.reset()
        assertEquals(CompositionUpdate("", "ㄱ"), consonant("ㄱㅋㄲ"))
    }
}

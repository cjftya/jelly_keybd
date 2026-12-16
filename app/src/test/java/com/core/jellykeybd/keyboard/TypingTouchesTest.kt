package com.core.jellykeybd.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TypingTouchesTest {
    private val touches = TypingTouches<String>()

    @Test
    fun overlappingKeysCommitInPressOrderWhenReleasedInReverse() {
        touches.press(0, "ㄱ")
        touches.press(1, "ㅣ")
        touches.finish(1, accepted = true)
        assertNull(touches.nextReleased())

        touches.finish(0, accepted = true)
        assertEquals("ㄱ", touches.nextReleased())
        assertEquals("ㅣ", touches.nextReleased())
        assertNull(touches.nextReleased())
    }

    @Test
    fun reusingPointerIdPreservesAnEarlierReleasedKey() {
        touches.press(0, "ㄱ")
        touches.press(1, "ㅣ")
        touches.finish(1, accepted = true)
        touches.press(1, "ㆍ")
        touches.finish(1, accepted = true)
        touches.finish(0, accepted = true)

        assertEquals("ㄱ", touches.nextReleased())
        assertEquals("ㅣ", touches.nextReleased())
        assertEquals("ㆍ", touches.nextReleased())
        assertNull(touches.nextReleased())
    }

    @Test
    fun cancelingOneFingerLetsTheOtherKeyCommit() {
        touches.press(0, "ㄱ")
        touches.press(1, "ㅣ")
        touches.finish(1, accepted = true)
        touches.finish(0, accepted = false)

        assertEquals("ㅣ", touches.nextReleased())
        assertNull(touches.nextReleased())
    }

    @Test
    fun clearingGestureDropsHeldAndWaitingKeys() {
        touches.press(0, "ㄱ")
        touches.press(1, "ㅣ")
        touches.finish(1, accepted = true)
        touches.clear()
        touches.finish(0, accepted = true)

        assertNull(touches.nextReleased())
    }
}

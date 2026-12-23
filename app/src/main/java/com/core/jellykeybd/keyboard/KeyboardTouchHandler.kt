package com.core.jellykeybd.keyboard

import android.view.MotionEvent

internal class KeyboardTouchHandler(
    private val touchSlop: Float,
    private val dp: (Float) -> Float,
    private val moveCursor: (Int) -> Unit
) {
    private val letterActions = setOf(KeyAction.TEXT, KeyAction.HANGUL_JAMO, KeyAction.CONSONANT, KeyAction.VOWEL)
    fun insideTarget(target: Target, x: Float, y: Float): Boolean {
        val bounds = target.bounds
        if (target.clip == null) return bounds.contains(x, y)
        return x >= bounds.left - touchSlop && x < bounds.right + touchSlop &&
            y >= bounds.top - touchSlop && y < bounds.bottom + touchSlop
    }

    fun trackTyping(event: MotionEvent, index: Int, target: Target, gesture: TypingGesture?): Boolean {
        if (gesture == null) return false
        val x = event.getX(index)
        val y = event.getY(index)
        val density = dp(1f)
        val steps = gesture.cursorSteps(x / density, y / density)
        if (steps != 0) moveCursor(steps)
        if (gesture.dragging) return true
        val bounds = target.bounds
        val size = minOf(bounds.width(), bounds.height()) / density
        val base = minOf(touchSlop / density, 6f, size / 4f)
        val overlap = if (event.pointerCount > 1 && target.key.action in letterActions)
            gesture.overlapMargin(x / density, y / density, event.eventTime, size) else 0f
        val slop = if (target.key.action == KeyAction.DELETE) dp(base)
            else dp(gesture.tapSlop(x / density, y / density, event.eventTime, base, size) + overlap)
        return x >= bounds.left - slop && x < bounds.right + slop &&
            y >= bounds.top - slop && y < bounds.bottom + slop
    }
}

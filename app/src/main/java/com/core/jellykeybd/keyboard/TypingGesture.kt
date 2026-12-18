package com.core.jellykeybd.keyboard

import kotlin.math.abs

/** Coordinates and distances are in dp. Each pointer has its own tap clock. */
internal class TypingGesture(
    private val startX: Float,
    private val startY: Float,
    private val downTime: Long,
    private var allowCursor: Boolean
) {
    private var anchor = startX
    var dragging = false
        private set

    fun disableCursor() { allowCursor = false }

    fun cursorSteps(x: Float, y: Float): Int {
        if (!allowCursor) return 0
        val dx = x - anchor
        if (!dragging) {
            if (abs(dx) < 18f || abs(dx) < 2f * abs(y - startY)) return 0
            dragging = true
        }
        val steps = (dx / 12f).toInt().coerceIn(-8, 8)
        anchor += steps * 12f
        if (abs(steps) == 8) anchor = x
        return steps
    }

    // Allow a little more drift only for brief taps overlapping another finger.
    fun overlapMargin(x: Float, y: Float, time: Long, keySize: Float): Float {
        if (time - downTime !in 0L..125L) return 0f
        val dx = x - startX
        val dy = y - startY
        return if (dx * dx + dy * dy <= 14f * 14f) minOf(2f, keySize * .06f) else 0f
    }

    fun tapSlop(x: Float, y: Float, time: Long, base: Float, keySize: Float): Float {
        val dx = x - startX
        val dy = y - startY
        if (dx * dx + dy * dy > 18f * 18f) return base
        val bonus = ((180L - (time - downTime)) / 80f).coerceIn(0f, 1f)
        return maxOf(base, minOf(base + 5f * bonus, keySize * .35f))
    }
}

internal fun deleteInterval(repeats: Int): Long = when {
    repeats < 10 -> 65L
    repeats < 30 -> 48L
    else -> 36L
}

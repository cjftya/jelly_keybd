package com.core.jellykeybd.keyboard

internal enum class ShiftState {
    OFF, ONCE, LOCKED
}

internal class KeyboardShift {
    var state = ShiftState.OFF
        private set

    private var lastTapMillis: Long? = null

    fun tap(nowMillis: Long, doubleTapTimeoutMillis: Long?) {
        val previousTap = lastTapMillis
        state = when (state) {
            ShiftState.OFF -> ShiftState.ONCE
            ShiftState.ONCE -> if (
                previousTap != null && doubleTapTimeoutMillis != null &&
                nowMillis - previousTap in 0..doubleTapTimeoutMillis
            ) ShiftState.LOCKED else ShiftState.OFF
            ShiftState.LOCKED -> ShiftState.OFF
        }
        lastTapMillis = nowMillis.takeIf { state == ShiftState.ONCE && doubleTapTimeoutMillis != null }
    }

    fun consumeKey(board: Board, key: Key): Boolean {
        if (state != ShiftState.ONCE) return false
        if (board == Board.ENGLISH) {
            val letter = key.value.singleOrNull() ?: return false
            if (letter !in 'A'..'Z') return false
        }
        reset()
        return true
    }

    fun cancelDoubleTap() {
        lastTapMillis = null
    }

    fun reset() {
        state = ShiftState.OFF
        cancelDoubleTap()
    }
}

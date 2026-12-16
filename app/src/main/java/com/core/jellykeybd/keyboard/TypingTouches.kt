package com.core.jellykeybd.keyboard

/** Releases overlapping keys in the order their fingers landed. */
internal class TypingTouches<T : Any> {
    private enum class State { HELD, RELEASED, CANCELED }
    private data class Press<T>(val target: T, var state: State = State.HELD)

    private val held = mutableMapOf<Int, Press<T>>()
    private val presses = ArrayDeque<Press<T>>()

    val isEmpty: Boolean get() = held.isEmpty()

    fun press(id: Int, target: T) {
        val press = Press(target)
        held[id] = press
        presses.addLast(press)
    }

    fun heldTarget(id: Int): T? = held[id]?.target

    fun isHeld(target: T): Boolean = held.values.any { it.target == target }

    fun finish(id: Int, accepted: Boolean) {
        val press = held.remove(id) ?: return
        press.state = if (accepted) State.RELEASED else State.CANCELED
    }

    fun nextReleased(): T? {
        while (presses.isNotEmpty() && presses.first().state != State.HELD) {
            val press = presses.removeFirst()
            if (press.state == State.RELEASED) return press.target
        }
        return null
    }

    fun clear() {
        held.clear()
        presses.clear()
    }
}

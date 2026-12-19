package com.core.jellykeybd.ime

/**
 * Editors can report a selection after several subsequent IME edits or coalesce
 * updates. Keep only cursor offsets, never the characters being entered.
 */
internal class PendingCursorEdits {
    private val offsets = ArrayDeque<Int>()
    val latest: Int get() = offsets.lastOrNull() ?: -1

    fun expect(offset: Int) {
        if (offset < 0) return clear()
        if (latest == offset) return
        if (offsets.size == 96) offsets.removeFirst()
        offsets.addLast(offset)
    }

    /** Acknowledging the newest edit also acknowledges skipped callbacks. */
    fun consumeIntermediate(offset: Int): Boolean {
        if (offsets.isEmpty()) return false
        if (offset == latest) {
            clear()
            return false
        }
        val index = offsets.indexOf(offset)
        if (index < 0) return false
        repeat(index + 1) { offsets.removeFirst() }
        return true
    }

    fun clear() = offsets.clear()
}

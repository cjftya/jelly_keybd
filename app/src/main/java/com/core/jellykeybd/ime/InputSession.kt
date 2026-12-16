package com.core.jellykeybd.ime

import android.os.SystemClock
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import com.core.jellykeybd.engine.CheonjiinEngine
import com.core.jellykeybd.engine.CompositionUpdate

internal class InputSession(private val uptimeMillis: () -> Long = SystemClock::uptimeMillis) {
    private data class PunctuationTap(val symbols: String, val index: Int, val cursor: Int)

    private val engine = CheonjiinEngine()
    private var lastPunctuation: PunctuationTap? = null
    private var selectionStart = -1
    private var selectionEnd = -1
    private var pendingCursor = -1

    fun start(info: EditorInfo?) {
        engine.reset()
        lastPunctuation = null
        selectionStart = info?.initialSelStart ?: -1
        selectionEnd = info?.initialSelEnd ?: -1
        pendingCursor = -1
    }

    fun selection(connection: InputConnection?, start: Int, end: Int, composingEnd: Int) {
        if (engine.composing.isNotEmpty() && (start != end || (end != composingEnd && end != pendingCursor))) {
            finish(connection)
        }
        lastPunctuation?.let { tap ->
            when {
                start != end -> lastPunctuation = null
                tap.cursor < 0 -> lastPunctuation = tap.copy(cursor = end)
                end != selectionStart && (end < selectionStart || end > tap.cursor) -> lastPunctuation = null
            }
        }
        selectionStart = start
        selectionEnd = end
        if (end == pendingCursor) pendingCursor = -1
    }

    fun consonant(connection: InputConnection, group: String, interval: Long) {
        lastPunctuation = null
        val previous = engine.composing.length
        apply(connection, engine.consonant(group, uptimeMillis(), interval), previous)
    }

    fun vowel(connection: InputConnection, stroke: Char) {
        lastPunctuation = null
        val previous = engine.composing.length
        apply(connection, engine.vowel(stroke), previous)
    }

    fun delete(connection: InputConnection) {
        lastPunctuation = null
        val previous = engine.composing.length
        val update = engine.backspace()
        when {
            update != null -> apply(connection, update, previous)
            selectionStart >= 0 && selectionEnd >= 0 && selectionStart != selectionEnd ->
                connection.commitText("", 1)
            !connection.deleteSurroundingTextInCodePoints(1, 0) -> sendKey(connection, KeyEvent.KEYCODE_DEL)
        }
    }

    fun space(connection: InputConnection, finishCompositionFirst: Boolean) {
        if (finishCompositionFirst && engine.composing.isNotEmpty()) {
            finish(connection)
        } else {
            text(connection, " ")
        }
    }

    fun punctuation(connection: InputConnection, symbols: String) {
        if (symbols.isEmpty()) return
        val previous = lastPunctuation
        val index = if (previous?.symbols == symbols) (previous.index + 1) % symbols.length else 0
        val cursor = when {
            previous != null -> previous.cursor
            pendingCursor >= 0 -> pendingCursor
            else -> minOf(selectionStart, selectionEnd)
        }
        finish(connection)
        val symbol = symbols[index].toString()
        if (connection.commitText(symbol, 1)) {
            lastPunctuation = PunctuationTap(symbols, index, if (cursor < 0) -1 else cursor + symbol.length)
        }
    }

    fun text(connection: InputConnection, value: String) {
        finish(connection)
        connection.commitText(value, 1)
    }

    fun enter(connection: InputConnection, info: EditorInfo?) {
        finish(connection)
        if (info != null && info.imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION == 0) {
            if (info.actionLabel != null && connection.performEditorAction(info.actionId)) return
            val action = info.imeOptions and EditorInfo.IME_MASK_ACTION
            if (action != EditorInfo.IME_ACTION_NONE && action != EditorInfo.IME_ACTION_UNSPECIFIED &&
                connection.performEditorAction(action)) return
        }
        if (info?.inputType == 0) sendKey(connection, KeyEvent.KEYCODE_ENTER)
        else connection.commitText("\n", 1)
    }

    fun finish(connection: InputConnection?) {
        if (engine.composing.isNotEmpty()) connection?.finishComposingText()
        engine.reset()
        lastPunctuation = null
        pendingCursor = -1
    }

    private fun apply(connection: InputConnection, update: CompositionUpdate, previous: Int) {
        val current = if (pendingCursor >= 0) pendingCursor else minOf(selectionStart, selectionEnd)
        pendingCursor = if (current < 0) -1 else current - previous + update.committed.length + update.composing.length
        connection.beginBatchEdit()
        try {
            val committed = update.committed.isEmpty() || connection.commitText(update.committed, 1)
            val composed = when {
                update.composing.isNotEmpty() -> connection.setComposingText(update.composing, 1)
                update.committed.isEmpty() -> connection.commitText("", 1)
                else -> true
            }
            if (!committed || !composed) finish(connection)
        } finally {
            connection.endBatchEdit()
        }
    }

    private fun sendKey(connection: InputConnection, code: Int) {
        connection.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
        connection.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
    }
}

package com.core.jellykeybd.ime

import android.os.SystemClock
import java.text.BreakIterator
import java.util.Locale
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputConnection
import com.core.jellykeybd.engine.CheonjiinEngine
import com.core.jellykeybd.engine.CompositionUpdate
import com.core.jellykeybd.engine.QwertyHangulEngine

internal fun lastCharacterLength(text: String, iterator: BreakIterator): Int {
    if (text.isEmpty()) return 0
    iterator.setText(text)
    return try {
        val start = iterator.preceding(text.length)
        if (start < 0 || (start == 0 && text.first().isLowSurrogate())) 0 else text.length - start
    } finally {
        iterator.setText("")
    }
}

internal class InputSession(private val uptimeMillis: () -> Long = SystemClock::uptimeMillis) {
    private data class PunctuationComposition(val symbols: String, val index: Int)

    private val boundaries by lazy { BreakIterator.getCharacterInstance(Locale.ROOT) }

    private fun deleteCharacter(connection: InputConnection): Boolean {
        val before = connection.getTextBeforeCursor(128, 0)?.toString().orEmpty()
        if (before.isNotEmpty()) {
            val length = lastCharacterLength(before, boundaries)
            if (length > 0) return connection.deleteSurroundingText(length, 0)
        }
        return connection.deleteSurroundingTextInCodePoints(1, 0)
    }

    private val engine = CheonjiinEngine()
    private val qwertyEngine = QwertyHangulEngine()
    private var punctuationComposition: PunctuationComposition? = null
    private val composingLength: Int get() = engine.composing.length + qwertyEngine.composing.length
    private val hasComposition: Boolean get() = composingLength > 0 || punctuationComposition != null

    private var selectionStart = -1
    private var selectionEnd = -1
    private val cursorEdits = PendingCursorEdits()
    private val pendingCursor get() = cursorEdits.latest

    // Track only characters inserted by this IME, never pre-existing editor text.
    private var typed = ""
    var learningEnabled = false
        set(value) { field = value; if (!value) typed = "" }
    val typedWord: String get() = typed
    fun resetLearningToken() { typed = "" }

    private fun rememberEdit(previous: Int, value: String) {
        if (!learningEnabled) return
        if (previous > typed.length) { typed = ""; return }
        val next = typed.dropLast(previous) + value
        typed = if (next.length <= 96) next else ""
    }

    val hasSelection: Boolean get() = selectionStart != selectionEnd

    fun start(info: EditorInfo?) {
        resetLearningToken()
        engine.reset()
        qwertyEngine.reset()
        punctuationComposition = null
        selectionStart = info?.initialSelStart ?: -1
        selectionEnd = info?.initialSelEnd ?: -1
        cursorEdits.clear()
    }

    fun selection(
        connection: InputConnection?, start: Int, end: Int, composingEnd: Int,
        previousEnd: Int = -1
    ) {
        val expected = end == pendingCursor && end >= 0
        // A move away from an already observed final position is not a delayed edit.
        val movedFromLatest = previousEnd >= 0 && previousEnd == pendingCursor && end != previousEnd
        if (!movedFromLatest && start == end && cursorEdits.consumeIntermediate(end)) return
        if (movedFromLatest || start != end || (end != selectionEnd && !expected && end != composingEnd)) {
            cursorEdits.clear()
            resetLearningToken()
        }
        if (hasComposition && (movedFromLatest || start != end || (end != composingEnd && !expected))) {
            finish(connection)
        }
        selectionStart = start
        selectionEnd = end
    }

    fun consonant(connection: InputConnection, group: String, interval: Long) {
        if (punctuationComposition != null) finishComposition(connection)
        val previous = engine.composing.length
        apply(connection, engine.consonant(group, uptimeMillis(), interval), previous)
    }

    fun vowel(connection: InputConnection, stroke: Char) {
        if (punctuationComposition != null) finishComposition(connection)
        val previous = engine.composing.length
        apply(connection, engine.vowel(stroke), previous)
    }

    fun jamo(connection: InputConnection, jamo: Char) {
        if (punctuationComposition != null) finishComposition(connection)
        val previous = qwertyEngine.composing.length
        apply(connection, qwertyEngine.input(jamo), previous)
    }

    fun delete(connection: InputConnection) {
        if (punctuationComposition != null) {
            connection.commitText("", 1)
            finish(connection)
            return
        }
        val previous = composingLength
        val update = qwertyEngine.backspace() ?: engine.backspace()
        when {
            update != null -> apply(connection, update, previous)
            selectionStart >= 0 && selectionEnd >= 0 && selectionStart != selectionEnd -> {
                resetLearningToken()
                connection.commitText("", 1)
            }
            else -> {
                val cursor = if (pendingCursor >= 0) pendingCursor else selectionEnd
                cursorEdits.expect(if (cursor > 0) cursor - 1 else -1)
                if (deleteCharacter(connection)) {
                    if (typed.isNotEmpty()) typed = typed.dropLast(1)
                } else {
                    resetLearningToken()
                    cursorEdits.clear()
                    sendKey(connection, KeyEvent.KEYCODE_DEL)
                }
            }
        }
    }

    fun space(connection: InputConnection, finishCompositionFirst: Boolean): Boolean {
        if (punctuationComposition != null || (finishCompositionFirst && hasComposition)) {
            finishComposition(connection)
            return false
        }
        return text(connection, " ")
    }

    fun punctuation(connection: InputConnection, symbols: String): Boolean {
        if (symbols.isEmpty()) return false
        val previous = punctuationComposition
        val continuing = previous?.symbols == symbols
        val index = if (previous?.symbols == symbols) (previous.index + 1) % symbols.length else 0
        val cursor = if (pendingCursor >= 0) pendingCursor else minOf(selectionStart, selectionEnd)
        // Keep the editor from reporting the intermediate cursor between Hangul
        // finalization and the first punctuation mark as a separate selection change.
        connection.beginBatchEdit()
        try {
            if (!continuing) finishComposition(connection)
            val symbol = symbols[index].toString()
            punctuationComposition = PunctuationComposition(symbols, index)
            cursorEdits.expect(if (cursor < 0) -1 else cursor + if (continuing) 0 else symbol.length)
            val success = connection.setComposingText(symbol, 1)
            resetLearningToken()
            if (!success) finish(connection)
            return success
        } finally {
            connection.endBatchEdit()
        }
    }

    fun text(connection: InputConnection, value: String): Boolean {
        val cursor = if (pendingCursor >= 0) pendingCursor else minOf(selectionStart, selectionEnd)
        finishComposition(connection)
        cursorEdits.expect(if (cursor < 0) -1 else cursor + value.length)
        val success = connection.commitText(value, 1)
        if (success) rememberEdit(0, value) else {
            cursorEdits.clear()
            resetLearningToken()
        }
        return success
    }

    fun acceptSuggestion(connection: InputConnection, context: SuggestionContext, word: String, korean: Boolean): Boolean {
        connection.beginBatchEdit()
        try {
            val request = ExtractedTextRequest().apply {
                hintMaxChars = 96
                hintMaxLines = 1
            }
            val extracted = connection.getExtractedText(request, 0) ?: return false
            val text = extracted.text?.toString() ?: return false
            val cursor = extracted.selectionEnd
            if (extracted.startOffset < 0 || cursor != extracted.selectionStart || cursor !in 0..text.length) return false
            val before = text.substring((cursor - 96).coerceAtLeast(0), cursor)
            val after = text.getOrNull(cursor)?.toString().orEmpty()
            if (SuggestionContext.read(before, after, korean) != context) return false

            finish(connection)
            if (context.prefix.isNotEmpty()) {
                val end = extracted.startOffset + cursor
                if (!connection.setComposingRegion(end - context.prefix.length, end)) return false
            }
            val suffix = if (after.isEmpty()) " " else ""
            val success = connection.commitText(word + suffix, 1)
            resetLearningToken()
            if (!success) connection.finishComposingText()
            return success
        } finally {
            connection.endBatchEdit()
        }
    }

    fun enter(connection: InputConnection, info: EditorInfo?): Boolean {
        resetLearningToken()
        finish(connection)
        if (info != null && info.imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION == 0) {
            if (info.actionLabel != null && connection.performEditorAction(info.actionId)) return true
            val action = info.imeOptions and EditorInfo.IME_MASK_ACTION
            if (action != EditorInfo.IME_ACTION_NONE && action != EditorInfo.IME_ACTION_UNSPECIFIED &&
                connection.performEditorAction(action)) return true
        }
        if (info?.inputType == 0) { sendKey(connection, KeyEvent.KEYCODE_ENTER); return true }
        return connection.commitText("\n", 1)
    }

    fun finish(connection: InputConnection?) {
        cursorEdits.clear()
        finishComposition(connection)
    }

    private fun finishComposition(connection: InputConnection?) {
        if (hasComposition) connection?.finishComposingText()
        engine.reset()
        qwertyEngine.reset()
        punctuationComposition = null
    }

    private fun apply(connection: InputConnection, update: CompositionUpdate, previous: Int) {
        val current = if (pendingCursor >= 0) pendingCursor else minOf(selectionStart, selectionEnd)
        cursorEdits.expect(if (current < 0) -1 else current - previous + update.committed.length + update.composing.length)
        connection.beginBatchEdit()
        try {
            val committed = update.committed.isEmpty() || connection.commitText(update.committed, 1)
            val composed = when {
                update.composing.isNotEmpty() -> connection.setComposingText(update.composing, 1)
                update.committed.isEmpty() -> connection.commitText("", 1)
                else -> true
            }
            if (committed && composed) rememberEdit(previous, update.committed + update.composing)
            else { resetLearningToken(); finish(connection) }
        } finally {
            connection.endBatchEdit()
        }
    }

    private fun sendKey(connection: InputConnection, code: Int) {
        connection.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
        connection.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
    }
}

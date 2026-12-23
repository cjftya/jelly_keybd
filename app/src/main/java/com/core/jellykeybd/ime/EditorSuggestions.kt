package com.core.jellykeybd.ime

import android.os.Build
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputConnection

internal data class Replacement(val context: SuggestionContext, val end: Int?, val atEnd: Boolean)

internal fun replacement(text: CharSequence, start: Int, end: Int, offset: Int, korean: Boolean): Replacement? {
    if (start != end || end !in 0..text.length) return null
    val before = text.subSequence((end - 96).coerceAtLeast(0), end).toString()
    val after = text.getOrNull(end)?.toString().orEmpty()
    val context = SuggestionContext.read(before, after, korean) ?: return null
    val absolute = offset.takeIf { it in 0..(Int.MAX_VALUE - end) }?.plus(end)
    return Replacement(context, absolute, after.isEmpty())
}

private fun InputConnection.surrounding(korean: Boolean): Replacement? {
    if (Build.VERSION.SDK_INT >= 31) {
        getSurroundingText(96, 1, 0)?.let {
            return replacement(it.text, it.selectionStart, it.selectionEnd, it.offset, korean)
        }
    }
    val before = getTextBeforeCursor(96, 0)?.toString() ?: return null
    val after = getTextAfterCursor(1, 0)?.toString() ?: return null
    val context = SuggestionContext.read(before, after, korean) ?: return null
    return Replacement(context, null, after.isEmpty())
}

internal fun readSuggestionContext(connection: InputConnection, korean: Boolean) =
    connection.surrounding(korean)?.context

// Recheck the live prefix before changing the composing region. Never guess an
// absolute position from a truncated window when the editor omits its offset.
internal fun InputConnection.readReplacement(korean: Boolean): Replacement? {
    val current = surrounding(korean) ?: return null
    if (current.end != null) return current
    val request = ExtractedTextRequest().apply {
        hintMaxChars = 96
        hintMaxLines = 1
    }
    val extracted = getExtractedText(request, 0) ?: return null
    val verified = replacement(extracted.text ?: return null, extracted.selectionStart,
        extracted.selectionEnd, extracted.startOffset, korean) ?: return null
    return current.copy(end = verified.end).takeIf { verified.context == current.context && verified.end != null }
}

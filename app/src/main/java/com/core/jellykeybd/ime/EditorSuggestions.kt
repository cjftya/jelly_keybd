package com.core.jellykeybd.ime

import android.os.Build
import android.view.inputmethod.InputConnection

internal fun readSuggestionContext(connection: InputConnection, korean: Boolean): SuggestionContext? {
    if (Build.VERSION.SDK_INT >= 31) {
        connection.getSurroundingText(96, 1, 0)?.let {
            if (it.selectionStart != it.selectionEnd || it.selectionStart !in 0..it.text.length) return null
            return SuggestionContext.read(
                it.text.subSequence(0, it.selectionStart).toString(),
                it.text.subSequence(it.selectionEnd, it.text.length).toString(),
                korean
            )
        }
    }
    val before = connection.getTextBeforeCursor(96, 0)?.toString() ?: return null
    val after = connection.getTextAfterCursor(1, 0)?.toString() ?: return null
    return SuggestionContext.read(before, after, korean)
}

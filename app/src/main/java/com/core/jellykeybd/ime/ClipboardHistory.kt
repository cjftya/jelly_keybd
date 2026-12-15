package com.core.jellykeybd.ime

import android.content.ClipDescription
import android.content.ClipboardManager

internal class ClipboardHistory(private val clipboard: ClipboardManager) {
    private val clips = ArrayDeque<String>()

    fun capture(): List<String> {
        val text = readText()
        if (text != null) {
            clips.remove(text)
            clips.addFirst(text)
            if (clips.size > 20) clips.removeLast()
        }
        return clips.toList()
    }

    private fun readText(): String? {
        val description = clipboard.primaryClipDescription ?: return null
        if (description.isSensitive() ||
            (!description.hasMimeType(ClipDescription.MIMETYPE_TEXT_PLAIN) &&
                !description.hasMimeType(ClipDescription.MIMETYPE_TEXT_HTML))
        ) return null
        val clip = clipboard.primaryClip ?: return null
        if (clip.itemCount == 0 || clip.description.isSensitive()) return null
        return clip.getItemAt(0).text?.toString()?.takeUnless(String::isBlank)
    }

    private fun ClipDescription.isSensitive() = extras?.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE) == true
}

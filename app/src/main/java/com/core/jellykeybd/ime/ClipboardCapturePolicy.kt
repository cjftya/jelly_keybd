package com.core.jellykeybd.ime

import java.security.MessageDigest

// A hidden keyboard can retain stale EditorInfo from a previous field. While the
// input view is shown, continue to honor the editor's privacy restrictions.
internal fun shouldCaptureClipboardChange(
    inputViewActive: Boolean,
    editorAllowsClipboard: Boolean,
    editorPrivacyRestricted: Boolean
): Boolean = !editorPrivacyRestricted && (!inputViewActive || editorAllowsClipboard)

/** Bounded FIFO for callbacks arriving before persisted history has been restored. */
internal class PendingClipboardReads<T : Any>(private val limit: Int) {
    private val reads = ArrayDeque<T>()

    init { require(limit > 0) }

    fun offer(read: T) {
        if (reads.lastOrNull() == read) return
        if (reads.size == limit) reads.removeFirst()
        reads.addLast(read)
    }

    fun drain(): List<T> = reads.toList().also { reads.clear() }
}

/** A timestamp alone is not a unique clipboard identity. */
internal class ClipboardTextTracker {
    private data class Identity(val timestamp: Long, val fingerprint: String)

    private var lastSeen: Identity? = null
    var savedTimestamp = 0L
        private set
    var savedFingerprint: String? = null
        private set

    fun restore(timestamp: Long, fingerprint: String?) {
        savedTimestamp = timestamp
        savedFingerprint = fingerprint
        lastSeen = null
    }

    fun clearObservation() { lastSeen = null }

    fun observe(texts: List<String>, timestamp: Long): Boolean {
        if (texts.isEmpty()) {
            clearObservation()
            return false
        }
        val fingerprint = fingerprint(texts)
        val identity = Identity(timestamp, fingerprint)
        if (identity == lastSeen) return false
        lastSeen = identity
        if (timestamp != 0L && timestamp == savedTimestamp &&
            (savedFingerprint == null || savedFingerprint == fingerprint)
        ) {
            // Migrate old timestamp-only preferences without resurrecting a removed clip.
            savedFingerprint = fingerprint
            return false
        }
        savedTimestamp = timestamp
        savedFingerprint = fingerprint
        return true
    }

    private fun fingerprint(texts: List<String>): String {
        val digest = MessageDigest.getInstance("SHA-256")
        for (text in texts) {
            val bytes = text.toByteArray(Charsets.UTF_8)
            digest.update(bytes.size.toString().toByteArray(Charsets.US_ASCII))
            digest.update(0.toByte())
            digest.update(bytes)
        }
        return digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) }
    }
}

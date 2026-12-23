package com.core.jellykeybd.ime

import android.content.SharedPreferences
import java.util.concurrent.Executors
import kotlinx.coroutines.asCoroutineDispatcher
import org.json.JSONArray
import org.json.JSONObject

// Reads and writes share a FIFO across IME restarts. Queued work retains no
// View, service, or thumbnail, and finishes even if the IME scope is cancelled.
internal object ClipboardPersistence {
    private val worker = Executors.newSingleThreadExecutor()
    val dispatcher = worker.asCoroutineDispatcher()

    data class Entry(val text: String?, val file: String?, val mime: String?, val pinned: Boolean)

    fun save(store: SharedPreferences, entries: List<Entry>, textTimestamp: Long,
             fingerprint: String?, imageTimestamp: Long) {
        worker.execute {
            val records = JSONArray()
            entries.forEach { entry ->
                val record = JSONObject().put("pinned", entry.pinned)
                if (entry.text != null) record.put("text", entry.text)
                else record.put("file", entry.file).put("mime", entry.mime)
                records.put(record)
            }
            store.edit().putString("items", records.toString())
                .putLong("text_timestamp", textTimestamp)
                .putString("text_fingerprint", fingerprint)
                .putLong("image_timestamp", imageTimestamp).apply()
        }
    }
}

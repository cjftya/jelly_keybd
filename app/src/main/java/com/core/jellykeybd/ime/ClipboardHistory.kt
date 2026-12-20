package com.core.jellykeybd.ime

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import androidx.core.content.FileProvider
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

internal sealed interface ClipboardContent {
    data class Text(val value: String) : ClipboardContent
    data class Image(val file: File, val mimeType: String, val thumbnail: Bitmap) : ClipboardContent
}

internal enum class ClipboardReadState { READY, RESTORING, LOADING_IMAGES, UNREADABLE_IMAGES }

internal data class ClipboardSnapshot(
    val items: List<ClipboardContent> = emptyList(),
    val state: ClipboardReadState = ClipboardReadState.READY
)

internal class ClipboardHistory(
    private val context: Context,
    private val clipboard: ClipboardManager,
    private val scope: CoroutineScope,
    private val onChanged: (ClipboardSnapshot) -> Unit,
    private val onNewClip: (ClipboardContent?) -> Unit
) {
    private val clips = mutableListOf<ClipboardContent>()
    private val pinned = mutableSetOf<ClipboardContent>()
    private val sharedUntil = mutableMapOf<File, Long>()
    private val store = context.getSharedPreferences("clipboard_history", Context.MODE_PRIVATE)
    private val imageDirectory = File(context.filesDir, "clipboard")
    private val images = ClipboardImages(context, imageDirectory)
    private var restoring = true
    private val pendingReads = PendingClipboardReads<ClipboardRead>(MAX_ITEMS)
    private val textTracker = ClipboardTextTracker()
    private var savedImageTimestamp = 0L
    private var imageSource: Pair<List<Uri>, Long>? = null
    private val readUris = mutableSetOf<Uri>()
    private var captureJob: Job? = null
    private var readState = ClipboardReadState.RESTORING
    private val snapshot: ClipboardSnapshot
        get() = ClipboardSnapshot(clips.sortedByDescending { it in pinned }, readState)

    init {
        scope.launch {
            val records = withContext(Dispatchers.IO) { restoreHistory() }
            records.forEach { (item, isPinned) ->
                clips.add(item)
                if (isPinned) pinned.add(item)
            }
            textTracker.restore(store.getLong("text_timestamp", 0L), store.getString("text_fingerprint", null))
            savedImageTimestamp = store.getLong("image_timestamp", 0L)
            restoring = false
            changeReadState(ClipboardReadState.READY)
            val reads = pendingReads.drain()
            reads.forEachIndexed { index, read ->
                // Text is captured when the callback arrives. Image URI grants may
                // already have expired for older clips, so only read the latest image.
                processRead(read, retryImages = true, readImages = index == reads.lastIndex)
            }
        }
    }

    private data class ClipboardRead(val clip: ClipData?, val sensitive: Boolean)

    fun capture(retryImages: Boolean = false): ClipboardSnapshot {
        val clip = try {
            clipboard.primaryClip
        } catch (_: SecurityException) {
            null
        }
        val sensitive = clip?.description?.extras?.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE) == true
        // Never queue a sensitive payload, even transiently during restoration.
        val read = ClipboardRead(clip.takeUnless { sensitive }, sensitive)
        if (restoring) {
            pendingReads.offer(read)
            return snapshot
        }
        return processRead(read, retryImages)
    }

    private fun processRead(
        read: ClipboardRead,
        retryImages: Boolean,
        readImages: Boolean = true
    ): ClipboardSnapshot {
        pruneSharedFiles()
        val clip = read.clip
        if (clip == null) {
            textTracker.clearObservation()
            if (read.sensitive) onNewClip(null)
            if (readImages) resetImageSource()
            return snapshot
        }

        val entries = (0 until minOf(clip.itemCount, MAX_ITEMS)).map(clip::getItemAt)
        val timestamp = if (Build.VERSION.SDK_INT >= 26) clip.description.timestamp else 0L
        // The payload can contain text even when the clip-wide MIME type describes a URI.
        val texts = entries.mapNotNull { it.text?.toString()?.takeUnless(String::isBlank) }.distinct()
        if (textTracker.observe(texts, timestamp)) {
            texts.asReversed().forEach { add(ClipboardContent.Text(it)) }
            saveHistory()
            onChanged(snapshot)
            val newest = ClipboardContent.Text(texts.first())
            if (newest in clips) onNewClip(newest)
        }
        if (!readImages) return snapshot

        val uris = entries.mapNotNull { item ->
            item.uri?.takeIf { it.scheme == ContentResolver.SCHEME_CONTENT &&
                it.authority != "${context.packageName}.clipboard" }
        }.distinct()
        val mime = clip.description.filterMimeTypes("image/*")?.firstOrNull { '*' !in it }
        val identity = uris to timestamp
        if (uris.isEmpty() || (timestamp != 0L && timestamp == savedImageTimestamp)) {
            resetImageSource()
        } else if (identity != imageSource) {
            captureJob?.cancel()
            readUris.clear()
            imageSource = identity
            captureImages(uris, mime, identity)
        } else if (retryImages && readState == ClipboardReadState.UNREADABLE_IMAGES) {
            captureImages(uris.filterNot(readUris::contains), mime, identity)
        }
        return snapshot
    }

    private fun resetImageSource() {
        captureJob?.cancel()
        captureJob = null
        imageSource = null
        readUris.clear()
        changeReadState(ClipboardReadState.READY)
    }

    private fun captureImages(
        uris: List<Uri>,
        advertisedMime: String?,
        identity: Pair<List<Uri>, Long>
    ) {
        changeReadState(ClipboardReadState.LOADING_IMAGES)
        captureJob = scope.launch {
            var failed = false
            for (uri in uris.asReversed()) {
                val image = images.captureImage(uri, advertisedMime)
                if (image == null) {
                    failed = true
                } else {
                    if (imageSource == identity) readUris.add(uri)
                    add(image)
                    saveHistory()
                    onChanged(snapshot)
                    if (imageSource == identity && image in clips) onNewClip(image)
                }
            }
            if (imageSource == identity) {
                if (!failed) {
                    savedImageTimestamp = identity.second
                    saveHistory()
                }
                changeReadState(if (failed) ClipboardReadState.UNREADABLE_IMAGES else ClipboardReadState.READY)
            }
        }
    }

    private fun changeReadState(state: ClipboardReadState) {
        if (readState == state) return
        readState = state
        onChanged(snapshot)
    }

    suspend fun importScreenshot(candidate: ScreenshotClips.Candidate, canImport: () -> Boolean) {
        if (restoring || !canImport()) return
        val id = "${candidate.uri}:${candidate.addedMs}"
        if (id in store.getStringSet("screenshots_seen", emptySet()).orEmpty()) return
        // Let an already published system image finish first.
        capture(retryImages = true)
        captureJob?.join()
        if (!canImport()) return
        val image = images.captureImage(candidate.uri, candidate.mime) ?: return
        var retained = false
        try {
            // The exact same OS screenshot can arrive through both clipboard and MediaStore.
            val existing = clips.filterIsInstance<ClipboardContent.Image>().map { it.file }
            val duplicate = withContext(Dispatchers.IO) {
                val digest = java.security.MessageDigest.getInstance("SHA-256")
                fun hash(file: File): ByteArray {
                    digest.reset()
                    file.inputStream().use { input ->
                        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            digest.update(buffer, 0, count)
                        }
                    }
                    return digest.digest()
                }
                val expected = hash(image.file)
                existing.any { file ->
                    file.length() == image.file.length() &&
                        runCatching { hash(file).contentEquals(expected) }.getOrDefault(false)
                }
            }
            if (!canImport()) return
            val seen = store.getStringSet("screenshots_seen", emptySet()).orEmpty().toList()
            store.edit().putStringSet("screenshots_seen", (seen.takeLast(39) + id).toSet()).apply()
            if (duplicate) return
            add(image)
            retained = image in clips
            if (!retained) return
            saveHistory()
            onChanged(snapshot)
            val current = clipboard.primaryClipDescription
            val timestamp = if (Build.VERSION.SDK_INT >= 26) current?.timestamp ?: 0L else 0L
            // Never replace a copy made after this screenshot or a sensitive clip.
            if (current?.extras?.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE) != true &&
                (current == null || (timestamp > 0L && timestamp < candidate.addedMs))) {
                try {
                    clipboard.setPrimaryClip(android.content.ClipData("스크린샷",
                        arrayOf(image.mimeType), android.content.ClipData.Item(shareUri(image))))
                    val newTimestamp = if (Build.VERSION.SDK_INT >= 26)
                        clipboard.primaryClipDescription?.timestamp ?: 0L else 0L
                    savedImageTimestamp = newTimestamp
                    saveHistory()
                } catch (_: SecurityException) { /* Local history is still available. */ }
            }
            if (timestamp <= candidate.addedMs + 999) onNewClip(image)
        } finally {
            if (!retained) image.file.delete()
        }
    }

    fun isPinned(item: ClipboardContent): Boolean = item in pinned

    fun togglePin(items: Set<ClipboardContent>) {
        val current = items.intersect(clips.toSet())
        if (current.isEmpty()) return
        if (pinned.containsAll(current)) pinned.removeAll(current) else pinned.addAll(current)
        saveHistory()
        onChanged(snapshot)
    }

    fun remove(items: Set<ClipboardContent>) {
        if (items.isEmpty()) return
        val removed = clips.filter(items::contains)
        removed.forEach(::discard)
        saveHistory()
        onChanged(snapshot)
    }

    private fun discard(item: ClipboardContent) {
        clips.remove(item)
        pinned.remove(item)
        if (item is ClipboardContent.Image && item.file !in sharedUntil) item.file.delete()
    }

    fun shareUri(image: ClipboardContent.Image): Uri {
        sharedUntil[image.file] = SystemClock.elapsedRealtime() + SHARE_GRACE_MS
        image.file.setLastModified(System.currentTimeMillis())
        return FileProvider.getUriForFile(context, "${context.packageName}.clipboard", image.file)
    }

    fun close() {
        captureJob?.cancel()
        pendingReads.drain()
        pruneSharedFiles()
        clips.clear()
        pinned.clear()
    }

    private fun add(item: ClipboardContent) {
        if (clips.firstOrNull() == item) return
        clips.remove(item)
        clips.add(0, item)
        if (clips.size > MAX_ITEMS) discard(clips.last { it !in pinned })
    }

    private fun saveHistory() {
        val records = JSONArray()
        clips.forEach { item ->
            val record = JSONObject().put("pinned", item in pinned)
            when (item) {
                is ClipboardContent.Text -> record.put("text", item.value)
                is ClipboardContent.Image -> record.put("file", item.file.name).put("mime", item.mimeType)
            }
            records.put(record)
        }
        store.edit().putString("items", records.toString())
            .putLong("text_timestamp", textTracker.savedTimestamp)
            .putString("text_fingerprint", textTracker.savedFingerprint)
            .putLong("image_timestamp", savedImageTimestamp).apply()
    }

    private fun restoreHistory(): List<Pair<ClipboardContent, Boolean>> {
        val records = try {
            JSONArray(store.getString("items", "[]") ?: "[]")
        } catch (_: JSONException) {
            JSONArray()
        }
        val result = (0 until minOf(records.length(), MAX_ITEMS)).mapNotNull { index ->
            val record = records.optJSONObject(index) ?: return@mapNotNull null
            val item = if (record.has("text")) {
                ClipboardContent.Text(record.optString("text"))
            } else {
                val name = record.optString("file")
                val mime = record.optString("mime")
                if (!name.startsWith("clip-") || '/' in name || !mime.startsWith("image/")) return@mapNotNull null
                val file = File(imageDirectory, name)
                val thumbnail = images.decodeThumbnail(file) ?: return@mapNotNull null
                ClipboardContent.Image(file, mime, thumbnail)
            }
            item to record.optBoolean("pinned")
        }
        val retainedFiles = result.mapNotNull { (it.first as? ClipboardContent.Image)?.file }.toSet()
        val cutoff = System.currentTimeMillis() - SHARE_GRACE_MS
        imageDirectory.listFiles()?.filter { it !in retainedFiles && it.lastModified() < cutoff }?.forEach { it.delete() }
        return result
    }

    private fun pruneSharedFiles() {
        val now = SystemClock.elapsedRealtime()
        val activeFiles = clips.filterIsInstance<ClipboardContent.Image>().map { it.file }.toSet()
        val iterator = sharedUntil.iterator()
        while (iterator.hasNext()) {
            val (file, until) = iterator.next()
            if (now >= until) {
                if (file !in activeFiles) file.delete()
                iterator.remove()
            }
        }
    }

    private companion object {
        const val MAX_ITEMS = 20
        const val SHARE_GRACE_MS = 5 * 60 * 1000L
    }
}


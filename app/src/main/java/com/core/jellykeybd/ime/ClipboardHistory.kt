package com.core.jellykeybd.ime

import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal sealed interface ClipboardContent {
    data class Text(val value: String) : ClipboardContent
    data class Image(val file: File, val mimeType: String, val thumbnail: Bitmap) : ClipboardContent
}

internal class ClipboardHistory(
    private val context: Context,
    private val clipboard: ClipboardManager,
    private val scope: CoroutineScope,
    private val onChanged: (List<ClipboardContent>) -> Unit
) {
    private val clips = mutableListOf<ClipboardContent>()
    private val pinned = mutableSetOf<ClipboardContent>()
    private val sharedUntil = mutableMapOf<File, Long>()
    private val cache = File(context.cacheDir, "clipboard")
    private val sessionDirectory = File(cache, UUID.randomUUID().toString())
    private var lastText: Pair<String, Long>? = null
    private var lastImage: Pair<Uri, Long>? = null
    private var captureJob: Job? = null
    val items: List<ClipboardContent> get() = clips.sortedByDescending { it in pinned }

    init {
        scope.launch(Dispatchers.IO) {
            val cutoff = System.currentTimeMillis() - SHARE_GRACE_MS
            cache.listFiles()?.filter { it != sessionDirectory && it.lastModified() < cutoff }
                ?.forEach { it.deleteRecursively() }
        }
    }

    fun capture(): List<ClipboardContent> {
        pruneSharedFiles()
        val clip = clipboard.primaryClip ?: run {
            lastText = null
            lastImage = null
            return items
        }
        val description = clip.description
        if (clip.itemCount == 0 || description.extras
                ?.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE) == true
        ) {
            lastText = null
            lastImage = null
            return items
        }
        val item = clip.getItemAt(0)
        val uri = item.uri
        val timestamp = if (Build.VERSION.SDK_INT >= 26) description.timestamp else 0L
        if (description.hasMimeType("image/*") && uri?.scheme == ContentResolver.SCHEME_CONTENT) {
            lastText = null
            val identity = uri to timestamp
            if (identity != lastImage) {
                lastImage = identity
                captureJob?.cancel()
                val mime = description.filterMimeTypes("image/*")
                    ?.firstOrNull { '*' !in it }
                captureJob = scope.launch { captureImage(uri, mime) }
            }
        } else {
            lastImage = null
            val text = if (description.hasMimeType(ClipDescription.MIMETYPE_TEXT_PLAIN) ||
                description.hasMimeType(ClipDescription.MIMETYPE_TEXT_HTML)
            ) item.text?.toString()?.takeUnless(String::isBlank) else null
            val identity = text?.let { it to timestamp }
            if (text != null && identity != lastText) add(ClipboardContent.Text(text))
            lastText = identity
        }
        return items
    }

    fun isPinned(item: ClipboardContent): Boolean = item in pinned

    fun togglePin(item: ClipboardContent) {
        if (item !in clips) return
        if (!pinned.remove(item)) pinned.add(item)
        onChanged(items)
    }

    fun remove(item: ClipboardContent) {
        if (!clips.remove(item)) return
        pinned.remove(item)
        if (item is ClipboardContent.Image && item.file !in sharedUntil) item.file.delete()
        onChanged(items)
    }

    fun shareUri(image: ClipboardContent.Image): Uri {
        sharedUntil[image.file] = SystemClock.elapsedRealtime() + SHARE_GRACE_MS
        sessionDirectory.setLastModified(System.currentTimeMillis())
        return FileProvider.getUriForFile(context, "${context.packageName}.clipboard", image.file)
    }

    fun close() {
        captureJob?.cancel()
        clips.filterIsInstance<ClipboardContent.Image>()
            .filter { it.file !in sharedUntil }
            .forEach { it.file.delete() }
        if (sharedUntil.isEmpty()) sessionDirectory.delete()
        clips.clear()
        pinned.clear()
    }

    private fun add(item: ClipboardContent) {
        if (clips.firstOrNull() == item) return
        clips.remove(item)
        clips.add(0, item)
        if (clips.size > MAX_ITEMS) {
            val evicted = clips.last { it !in pinned }
            remove(evicted)
        } else {
            onChanged(items)
        }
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

    private suspend fun captureImage(uri: Uri, advertisedMime: String?) {
        val resolver = context.contentResolver
        var file: File? = null
        var retained = false
        try {
            val image = withContext(Dispatchers.IO) {
                val mime = resolver.getType(uri)?.takeIf { it.startsWith("image/") && '*' !in it }
                    ?: advertisedMime ?: return@withContext null
                val extension = MimeTypeMap.getSingleton().getExtensionFromMimeType(mime) ?: return@withContext null
                sessionDirectory.mkdirs()
                val copy = File.createTempFile("clip-", ".$extension", sessionDirectory)
                file = copy
                val input = resolver.openInputStream(uri) ?: return@withContext null
                input.use {
                    copy.outputStream().use { output ->
                        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                        var total = 0
                        while (true) {
                            ensureActive()
                            val count = input.read(buffer)
                            if (count < 0) break
                            total += count
                            if (total > MAX_IMAGE_BYTES) return@withContext null
                            output.write(buffer, 0, count)
                        }
                    }
                }
                val thumbnail = decodeThumbnail(copy) ?: return@withContext null
                ClipboardContent.Image(copy, mime, thumbnail)
            } ?: return
            retained = true
            add(image)
        } catch (_: IOException) {
            // The source app can revoke access or the cache can run out of space.
        } catch (_: SecurityException) {
            // Clipboard URI access depends on the source app and the clipboard lifetime.
        } catch (_: IllegalArgumentException) {
            // The source provider may no longer recognize the URI.
        } finally {
            if (!retained) file?.delete()
        }
    }

    private fun decodeThumbnail(file: File): Bitmap? {
        val path = file.absolutePath
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val longestSide = maxOf(bounds.outWidth, bounds.outHeight)
        val sample = Integer.highestOneBit((longestSide / 320).coerceAtLeast(1))
        return BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })
    }

    private companion object {
        const val MAX_ITEMS = 20
        const val MAX_IMAGE_BYTES = 10 * 1024 * 1024
        const val SHARE_GRACE_MS = 5 * 60 * 1000L
    }
}

package com.core.jellykeybd.ime

import android.content.ClipDescription
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.webkit.MimeTypeMap
import java.io.File
import java.io.IOException
import java.io.InputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

internal class ClipboardImages(private val context: Context, private val imageDirectory: File) {
    suspend fun captureImage(uri: Uri, advertisedMime: String?): ClipboardContent.Image? {
        var pendingFile: File? = null
        var delivered = false
        try {
            val image = withContext(Dispatchers.IO) {
                val resolver = context.contentResolver
                val providerMime = resolver.getType(uri)
                val imageMime = providerMime?.takeIf { it.startsWith("image/") } ?: advertisedMime
                val streamMime = resolver.getStreamTypes(uri, "image/*")?.firstOrNull()
                val canSniff = providerMime == null || providerMime == "application/octet-stream" ||
                    providerMime == ClipDescription.MIMETYPE_TEXT_URILIST
                if (imageMime == null && streamMime == null && !canSniff) return@withContext null
                imageDirectory.mkdirs()
                val copy = File.createTempFile("clip-", ".tmp", imageDirectory)
                pendingFile = copy
                val input = openImage(uri, streamMime ?: imageMime) ?: return@withContext null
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
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(copy.absolutePath, bounds)
                val mime = bounds.outMimeType ?: imageMime ?: streamMime ?: return@withContext null
                val extension = MimeTypeMap.getSingleton().getExtensionFromMimeType(mime) ?: return@withContext null
                val thumbnail = decodeThumbnail(copy, bounds) ?: return@withContext null
                val imageFile = File(imageDirectory, "${copy.nameWithoutExtension}.$extension")
                if (!copy.renameTo(imageFile)) return@withContext null
                pendingFile = imageFile
                ClipboardContent.Image(imageFile, mime, thumbnail)
            }
            delivered = image != null
            return image
        } catch (_: IOException) {
            return null
        } catch (_: SecurityException) {
            return null
        } catch (_: IllegalArgumentException) {
            return null
        } finally {
            if (!delivered) pendingFile?.delete()
        }
    }

    fun decodeThumbnail(file: File, knownBounds: BitmapFactory.Options? = null): Bitmap? {
        if (!file.isFile) return null
        val bounds = knownBounds ?: BitmapFactory.Options().apply {
            inJustDecodeBounds = true
            BitmapFactory.decodeFile(file.absolutePath, this)
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val side = maxOf(bounds.outWidth, bounds.outHeight)
        val sample = Integer.highestOneBit((side / 320).coerceAtLeast(1))
        return BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })
    }

    private fun openImage(uri: Uri, mime: String?): InputStream? {
        val resolver = context.contentResolver
        if (mime != null) {
            try {
                val asset = resolver.openTypedAssetFileDescriptor(uri, mime, null)
                if (asset != null) {
                    try {
                        return asset.createInputStream()
                    } catch (error: IOException) {
                        asset.close()
                        throw error
                    }
                }
            } catch (_: IOException) {
                // Some providers offer the original content only through openInputStream.
            } catch (_: IllegalArgumentException) {
                // The provider can reject typed reads for individual URIs.
            } catch (_: SecurityException) {
                // A provider can grant access to the original stream without typed reads.
            }
        }
        return resolver.openInputStream(uri)
    }

    private companion object {
        const val MAX_IMAGE_BYTES = 10 * 1024 * 1024
    }
}

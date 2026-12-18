package com.core.jellykeybd.ime

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Finds only new screenshots saved by the OS, never scans image contents or old albums. */
internal object ScreenshotClips {
    data class Candidate(val uri: Uri, val mime: String, val addedMs: Long)

    fun permissions(): Array<String> = when {
        Build.VERSION.SDK_INT >= 34 -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES,
            Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
        Build.VERSION.SDK_INT >= 33 -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES)
        else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    }

    fun hasFullAccess(context: Context): Boolean =
        context.checkSelfPermission(permissions().first()) == PackageManager.PERMISSION_GRANTED

    val collection: Uri get() = MediaStore.Images.Media.EXTERNAL_CONTENT_URI

    @Suppress("DEPRECATION")
    suspend fun recent(context: Context, enabledSince: Long): List<Candidate> = withContext(Dispatchers.IO) {
        if (enabledSince == 0L || !hasFullAccess(context)) return@withContext emptyList()
        val now = System.currentTimeMillis()
        val cutoff = maxOf(enabledSince, now - 120_000)
        val location = if (Build.VERSION.SDK_INT >= 29) MediaStore.Images.Media.RELATIVE_PATH
            else MediaStore.Images.Media.DATA
        val columns = arrayOf(MediaStore.Images.Media._ID, MediaStore.Images.Media.MIME_TYPE,
            MediaStore.Images.Media.DATE_ADDED, location)
        val selection = "${MediaStore.Images.Media.DATE_ADDED} >= ? AND LOWER($location) LIKE ?" +
            if (Build.VERSION.SDK_INT >= 29) " AND ${MediaStore.Images.Media.IS_PENDING} = 0" else ""
        try {
            context.contentResolver.query(collection, columns, selection,
                arrayOf((cutoff / 1000L).toString(), "%/screenshots/%"),
                "${MediaStore.Images.Media.DATE_ADDED} DESC, ${MediaStore.Images.Media._ID} DESC")?.use { cursor ->
                buildList {
                    while (size < 10 && cursor.moveToNext()) {
                        val mime = cursor.getString(1) ?: continue
                        if (!mime.startsWith("image/")) continue
                        val added = cursor.getLong(2) * 1000L
                        if (added + 999 < cutoff || added > now + 1000) continue
                        add(Candidate(ContentUris.withAppendedId(collection, cursor.getLong(0)), mime, added))
                    }
                }
            }.orEmpty().asReversed()
        } catch (_: SecurityException) { emptyList() }
        catch (_: IllegalArgumentException) { emptyList() }
    }
}

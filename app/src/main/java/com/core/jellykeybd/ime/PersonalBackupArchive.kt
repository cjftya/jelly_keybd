package com.core.jellykeybd.ime

import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** Versioned binary SQLite archive. ZIP validates the payload CRC on extraction. */
internal object PersonalBackupArchive {
    private const val ENTRY = "jelly-personal-v1.db"
    private const val MAX_BYTES = 64L * 1024 * 1024

    fun write(database: InputStream, destination: OutputStream) {
        ZipOutputStream(destination).use { zip ->
            zip.putNextEntry(ZipEntry(ENTRY))
            copyBounded(database, zip)
            zip.closeEntry()
        }
    }

    fun read(archive: InputStream, database: OutputStream) {
        ZipInputStream(archive).use { zip ->
            val entry = zip.nextEntry
            require(entry != null && !entry.isDirectory && entry.name == ENTRY)
            require(entry.size <= MAX_BYTES)
            copyBounded(zip, database)
            zip.closeEntry() // Checks CRC and the declared uncompressed size.
            require(zip.nextEntry == null)
        }
    }

    private fun copyBounded(source: InputStream, destination: OutputStream) {
        val buffer = ByteArray(32 * 1024)
        var total = 0L
        while (true) {
            val count = source.read(buffer)
            if (count == -1) break
            total += count
            require(total <= MAX_BYTES) { "Personal backup exceeds size limit" }
            destination.write(buffer, 0, count)
        }
    }
}

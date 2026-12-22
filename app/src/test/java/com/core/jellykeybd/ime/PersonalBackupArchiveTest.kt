package com.core.jellykeybd.ime

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class PersonalBackupArchiveTest {
    private fun pack(bytes: ByteArray): ByteArray = ByteArrayOutputStream().also {
        PersonalBackupArchive.write(ByteArrayInputStream(bytes), it)
    }.toByteArray()

    private fun unpack(bytes: ByteArray): ByteArray = ByteArrayOutputStream().also {
        PersonalBackupArchive.read(ByteArrayInputStream(bytes), it)
    }.toByteArray()

    @Test fun binaryRoundTrip() {
        val original = ByteArray(1024 * 1024) { (it * 47).toByte() }
        assertArrayEquals(original, unpack(pack(original)))
    }

    @Test fun invalidFormatRejected() {
        assertThrows(IllegalArgumentException::class.java) { unpack(byteArrayOf(1, 2, 3)) }
    }

    @Test fun truncatedPayloadRejected() {
        val packed = pack(ByteArray(65536) { it.toByte() })
        assertThrows(Exception::class.java) { unpack(packed.copyOf(packed.size / 2)) }
    }

    @Test fun unexpectedEntryRejected() {
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use {
            it.putNextEntry(ZipEntry("../personal-words.db"))
            it.write(byteArrayOf(1, 2, 3))
            it.closeEntry()
        }
        assertThrows(IllegalArgumentException::class.java) { unpack(output.toByteArray()) }
    }

    @Test fun extraEntryRejected() {
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use {
            for (name in listOf("jelly-personal-v1.db", "extra")) {
                it.putNextEntry(ZipEntry(name))
                it.write(byteArrayOf(1, 2, 3))
                it.closeEntry()
            }
        }
        assertThrows(IllegalArgumentException::class.java) { unpack(output.toByteArray()) }
    }
}

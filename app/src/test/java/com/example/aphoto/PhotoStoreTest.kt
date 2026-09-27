package com.example.aphoto

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException

/** The single-photo storage rules, including the pick failure that shipped on the phone. */
class PhotoStoreTest {

    @get:Rule
    val tmp = TemporaryFolder()

    // --------------------------------------------------------- the pick itself

    @Test
    fun `a picked photo is stored under its own extension, bytes untouched`() {
        val dir = tmp.newFolder()
        val bytes = byteArrayOf(1, 2, 3, 4)
        val stored = PhotoStore.copyInto(dir, ByteArrayInputStream(bytes), "png")
        assertEquals("photo.png", stored.name)
        assertArrayEquals(bytes, stored.readBytes())
        assertEquals(stored.absolutePath, PhotoStore.storedIn(dir)?.absolutePath)
    }

    /** The bug that reached the phone: replacing a photo deleted the copy being written. */
    @Test
    fun `replacing a photo keeps the new one`() {
        val dir = tmp.newFolder()
        PhotoStore.copyInto(dir, ByteArrayInputStream(byteArrayOf(9, 9, 9)), "jpg")
        val second = byteArrayOf(1, 2, 3, 4)
        val stored = PhotoStore.copyInto(dir, ByteArrayInputStream(second), "jpg")
        assertArrayEquals(second, stored.readBytes())
        assertEquals(1, dir.listFiles()!!.count { it.name.startsWith("photo.") })
    }

    @Test
    fun `changing the extension leaves only the new file`() {
        val dir = tmp.newFolder()
        PhotoStore.copyInto(dir, ByteArrayInputStream(byteArrayOf(1)), "jpg")
        val stored = PhotoStore.copyInto(dir, ByteArrayInputStream(byteArrayOf(2)), "png")
        assertEquals("photo.png", stored.name)
        assertEquals(1, dir.listFiles()!!.count { it.name.startsWith("photo.") })
    }

    @Test
    fun `the staging file is never mistaken for the stored photo`() {
        val dir = tmp.newFolder()
        File(dir, "import.staging").writeBytes(byteArrayOf(7, 7))
        assertNull(PhotoStore.storedIn(dir))
    }

    @Test
    fun `an empty pick fails instead of storing nothing`() {
        val dir = tmp.newFolder()
        try {
            PhotoStore.copyInto(dir, ByteArrayInputStream(ByteArray(0)), "jpg")
            fail("an empty image must not be accepted")
        } catch (expected: IOException) {
            // as intended
        }
        assertNull(PhotoStore.storedIn(dir))
        assertEquals(0, dir.listFiles()!!.size)
    }

    /** The clean-up a running import must not trip over. */
    @Test
    fun `clearing keeps a staging file the import is holding`() {
        val dir = tmp.newFolder()
        File(dir, "import.staging").writeBytes(byteArrayOf(5, 5))
        PhotoStore.clearIn(dir)
        assertEquals(1, dir.listFiles()!!.size)
    }

    @Test
    fun `clearing forgets the photo and any stray staging file`() {
        val dir = tmp.newFolder()
        PhotoStore.copyInto(dir, ByteArrayInputStream(byteArrayOf(1, 2)), "jpg")
        File(dir, "import.staging").writeBytes(byteArrayOf(3))
        PhotoStore.clearAllIn(dir)
        assertNull(PhotoStore.storedIn(dir))
        assertEquals(0, dir.listFiles()!!.size)
    }

    // --------------------------------------------------------- naming

    @Test
    fun `real image types keep their extension`() {
        assertEquals("jpg", PhotoStore.extFor("image/jpeg"))
        assertEquals("png", PhotoStore.extFor("image/png"))
        assertEquals("webp", PhotoStore.extFor("image/webp"))
        assertEquals("heic", PhotoStore.extFor("image/heic"))
        assertEquals("heif", PhotoStore.extFor("image/heif"))
        assertEquals("gif", PhotoStore.extFor("image/gif"))
        assertEquals("bmp", PhotoStore.extFor("image/x-ms-bmp"))
    }

    @Test
    fun `case and parameters do not matter`() {
        assertEquals("png", PhotoStore.extFor("IMAGE/PNG; charset=binary"))
    }

    @Test
    fun `anything unknown falls back to jpg`() {
        assertEquals("jpg", PhotoStore.extFor(null))
        assertEquals("jpg", PhotoStore.extFor("image/*"))
        assertEquals("jpg", PhotoStore.extFor("application/octet-stream"))
    }
}

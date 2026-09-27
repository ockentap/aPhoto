package com.example.aphoto

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException

/** The photo-set storage rules, including the pick failure that shipped on the phone. */
class PhotoStoreTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun source(bytes: ByteArray, ext: String = "jpg") =
        PhotoStore.Source(ext) { ByteArrayInputStream(bytes) }

    private fun broken() = PhotoStore.Source("jpg") { throw IOException("unreadable") }

    /** Replace the whole set, which is what a fresh pick does. */
    private fun store(dir: File, sources: List<PhotoStore.Source>) =
        PhotoStore.commit(dir, keep = emptyList(), add = sources)

    // --------------------------------------------------------- the pick itself

    @Test
    fun `a picked set is stored in order, bytes untouched`() {
        val dir = tmp.newFolder()
        val first = byteArrayOf(1, 1, 1)
        val second = byteArrayOf(2, 2)
        val stored = store(dir, listOf(source(first), source(second, "png")))

        assertEquals(listOf("photo.0.jpg", "photo.1.png"), stored.map { it.name })
        assertArrayEquals(first, stored[0].readBytes())
        assertArrayEquals(second, stored[1].readBytes())
        assertEquals(stored.map { it.name }, PhotoStore.filesIn(dir).map { it.name })
    }

    /** The bug that reached the phone: the clean-up deleted the copy being written. */
    @Test
    fun `replacing a set keeps the new one`() {
        val dir = tmp.newFolder()
        store(dir, listOf(source(byteArrayOf(9, 9, 9))))
        val fresh = byteArrayOf(1, 2, 3, 4)
        val stored = store(dir, listOf(source(fresh)))
        assertArrayEquals(fresh, stored[0].readBytes())
        assertEquals(1, PhotoStore.filesIn(dir).size)
    }

    @Test
    fun `a smaller set does not leave the old photos behind`() {
        val dir = tmp.newFolder()
        store(dir, listOf(source(byteArrayOf(1)), source(byteArrayOf(2)), source(byteArrayOf(3))))
        val stored = store(dir, listOf(source(byteArrayOf(7))))
        assertEquals(1, PhotoStore.filesIn(dir).size)
        assertEquals("photo.0.jpg", stored[0].name)
    }

    /** Order is the pick order, and `photo.10` must not sort as if it were `photo.1`. */
    @Test
    fun `the set keeps its order past nine photos`() {
        val dir = tmp.newFolder()
        val stored = store(dir, (0 until 12).map { source(byteArrayOf(it.toByte())) })
        assertEquals(12, stored.size)
        assertEquals("photo.0.jpg", stored.first().name)
        assertEquals("photo.11.jpg", stored.last().name)
        assertEquals("photo.10.jpg", PhotoStore.filesIn(dir)[10].name)
        assertEquals(byteArrayOf(10).first(), PhotoStore.filesIn(dir)[10].readBytes().first())
    }

    /** A half-finished pick must not be able to damage what the app is already showing. */
    @Test
    fun `a pick that fails halfway leaves the previous set alone`() {
        val dir = tmp.newFolder()
        store(dir, listOf(source(byteArrayOf(5, 5))))
        try {
            store(dir, listOf(source(byteArrayOf(1)), broken()))
            fail("an unreadable image must not be accepted")
        } catch (expected: IOException) {
            // as intended
        }
        assertEquals(listOf("photo.0.jpg"), PhotoStore.filesIn(dir).map { it.name })
        assertArrayEquals(byteArrayOf(5, 5), PhotoStore.filesIn(dir)[0].readBytes())
        assertNull(dir.listFiles()!!.firstOrNull { it.name == "import.staging" && it.isFile })
    }

    @Test
    fun `an empty selection or an empty image fails instead of storing nothing`() {
        val dir = tmp.newFolder()
        try {
            store(dir, emptyList())
            fail("an empty selection must not be accepted")
        } catch (expected: IOException) {
        }
        try {
            store(dir, listOf(source(ByteArray(0))))
            fail("an empty image must not be accepted")
        } catch (expected: IOException) {
        }
        assertTrue(PhotoStore.filesIn(dir).isEmpty())
        assertEquals(0, dir.listFiles()!!.size)
    }

    @Test
    fun `the staging directory is never mistaken for the stored set`() {
        val dir = tmp.newFolder()
        val staging = File(dir, "import.staging")
        staging.mkdirs()
        File(staging, "photo.0.jpg").writeBytes(byteArrayOf(7, 7))
        assertTrue(PhotoStore.filesIn(dir).isEmpty())
    }

    @Test
    fun `clearing keeps a staging directory the import is holding`() {
        val dir = tmp.newFolder()
        val staging = File(dir, "import.staging")
        staging.mkdirs()
        File(staging, "photo.0.jpg").writeBytes(byteArrayOf(5, 5))
        PhotoStore.clearIn(dir)
        assertTrue(staging.exists())
    }

    @Test
    fun `clearing forgets the photos and any stray staging`() {
        val dir = tmp.newFolder()
        store(dir, listOf(source(byteArrayOf(1, 2))))
        val staging = File(dir, "import.staging")
        staging.mkdirs()
        File(staging, "photo.0.jpg").writeBytes(byteArrayOf(3))
        PhotoStore.clearAllIn(dir)
        assertTrue(PhotoStore.filesIn(dir).isEmpty())
        assertEquals(0, dir.listFiles()!!.size)
    }

    /** Installs from before the set existed ("photo.jpg") must still be shown, not ignored. */
    @Test
    fun `a pre-set install is still listed`() {
        val dir = tmp.newFolder()
        File(dir, "photo.jpg").writeBytes(byteArrayOf(4))
        assertEquals(listOf("photo.jpg"), PhotoStore.filesIn(dir).map { it.name })
    }

    // --------------------------------------------------------- the editor (keep / drop / add)

    @Test
    fun `dropping one photo renumbers the rest and deletes it`() {
        val dir = tmp.newFolder()
        val stored = store(
            dir,
            listOf(source(byteArrayOf(1)), source(byteArrayOf(2)), source(byteArrayOf(3)))
        )
        val kept = PhotoStore.commit(dir, keep = listOf(stored[0], stored[2]), add = emptyList())

        assertEquals(listOf("photo.0.jpg", "photo.1.jpg"), kept.map { it.name })
        assertArrayEquals(byteArrayOf(1), kept[0].readBytes())
        assertArrayEquals(byteArrayOf(3), kept[1].readBytes())
        assertEquals(2, PhotoStore.filesIn(dir).size)
    }

    @Test
    fun `adding appends after the kept photos without disturbing them`() {
        val dir = tmp.newFolder()
        val stored = store(dir, listOf(source(byteArrayOf(1)), source(byteArrayOf(2))))
        val grown = PhotoStore.commit(dir, keep = stored, add = listOf(source(byteArrayOf(7), "png")))

        assertEquals(listOf("photo.0.jpg", "photo.1.jpg", "photo.2.png"), grown.map { it.name })
        assertArrayEquals(byteArrayOf(1), grown[0].readBytes())
        assertArrayEquals(byteArrayOf(2), grown[1].readBytes())
        assertArrayEquals(byteArrayOf(7), grown[2].readBytes())
    }

    @Test
    fun `dropping and adding at once keeps the order the editor showed`() {
        val dir = tmp.newFolder()
        val stored = store(
            dir,
            listOf(source(byteArrayOf(1)), source(byteArrayOf(2)), source(byteArrayOf(3)))
        )
        val result = PhotoStore.commit(dir, keep = listOf(stored[2], stored[0]), add = listOf(source(byteArrayOf(9))))

        assertEquals(3, result.size)
        assertArrayEquals(byteArrayOf(3), result[0].readBytes())
        assertArrayEquals(byteArrayOf(1), result[1].readBytes())
        assertArrayEquals(byteArrayOf(9), result[2].readBytes())
    }

    /** Unchecking photos must not be able to damage the ones being kept. */
    @Test
    fun `an unreadable addition leaves the kept photos exactly as they were`() {
        val dir = tmp.newFolder()
        val stored = store(dir, listOf(source(byteArrayOf(1)), source(byteArrayOf(2))))
        try {
            PhotoStore.commit(dir, keep = stored, add = listOf(broken()))
            fail("an unreadable image must not be accepted")
        } catch (expected: IOException) {
        }
        assertEquals(listOf("photo.0.jpg", "photo.1.jpg"), PhotoStore.filesIn(dir).map { it.name })
        assertArrayEquals(byteArrayOf(1), PhotoStore.filesIn(dir)[0].readBytes())
        assertArrayEquals(byteArrayOf(2), PhotoStore.filesIn(dir)[1].readBytes())
    }

    @Test
    fun `keeping everything with nothing added is the same set`() {
        val dir = tmp.newFolder()
        val stored = store(dir, listOf(source(byteArrayOf(1)), source(byteArrayOf(2), "png")))
        val same = PhotoStore.commit(dir, keep = stored, add = emptyList())
        assertEquals(stored.map { it.name }, same.map { it.name })
    }

    @Test
    fun `an empty commit is refused`() {
        val dir = tmp.newFolder()
        try {
            PhotoStore.commit(dir, keep = emptyList(), add = emptyList())
            fail("a set cannot be emptied through commit")
        } catch (expected: IOException) {
        }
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

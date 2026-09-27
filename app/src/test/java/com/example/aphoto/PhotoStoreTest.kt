package com.example.aphoto

import org.junit.Assert.assertEquals
import org.junit.Test

/** Only naming of the private copy; the bytes themselves are copied verbatim. */
class PhotoStoreTest {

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

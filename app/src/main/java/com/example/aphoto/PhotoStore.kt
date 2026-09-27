package com.example.aphoto

import android.content.Context
import android.net.Uri
import java.io.File
import java.io.IOException
import java.io.InputStream

/**
 * Exactly one photo, in the app's own private storage.
 *
 * The bytes are copied out of the gallery instead of keeping the picker's read grant: that is what
 * lets aPhoto declare zero storage permissions, keep working after the original is deleted or the
 * grant expires, and never care about what else is in the album.
 *
 * The whole of the file work lives in `copyInto`, which takes no Android types, so it can be tested
 * on a box with no phone (it has a regression test: the first version staged the copy as
 * `photo.jpg.tmp`, which the clean-up step below then deleted as an old photo, so every pick failed).
 */
object PhotoStore {

    private const val STEM = "photo"

    /** Staging name deliberately does NOT start with STEM: the clean-up must never touch it. */
    private const val STAGING = "import.staging"

    /** The stored photo, or null when nothing has been chosen yet / it was removed. */
    fun file(ctx: Context): File? = storedIn(ctx.filesDir)

    /** Copies the picked image into private storage and returns the copy. */
    fun import(ctx: Context, src: Uri): File {
        val ext = extFor(ctx.contentResolver.getType(src))
        val input: InputStream = ctx.contentResolver.openInputStream(src)
            ?: throw IOException("the picker handed back an unreadable image")
        return input.use { copyInto(ctx.filesDir, it, ext) }
    }

    /**
     * Reads the picked image into `dir` as the single stored photo: write it aside, then swap it in.
     *
     * The staging file must survive the clean-up step below, which is exactly what the first shipped
     * version got wrong (it staged as `photo.jpg.tmp`, the clean-up treated that as an old photo and
     * deleted it, and every pick ended as "that photo could not be read"). Note the order: never let
     * the staging name match the clean-up prefix, and never clear the staging file here.
     */
    fun copyInto(dir: File, input: InputStream, ext: String): File {
        val staging = File(dir, STAGING)
        staging.delete() // a leftover from an interrupted import
        staging.outputStream().use { out -> input.copyTo(out) }
        if (staging.length() == 0L) {
            staging.delete()
            throw IOException("the picked photo was empty")
        }
        clearIn(dir)
        val dest = File(dir, STEM + "." + ext)
        if (!staging.renameTo(dest)) {
            staging.copyTo(dest, overwrite = true)
            staging.delete()
        }
        return dest
    }

    /** Forget the photo (the Remove action): no stored photo and no staging left behind. */
    fun clear(ctx: Context) = clearAllIn(ctx.filesDir)

    /** Only the stored photo — used by `copyInto` while it is holding a staging file. */
    internal fun clearIn(dir: File) {
        dir.listFiles()
            ?.filter { it.isFile && it.name.startsWith(STEM + ".") }
            ?.forEach { it.delete() }
    }

    internal fun clearAllIn(dir: File) {
        clearIn(dir)
        File(dir, STAGING).delete()
    }

    internal fun storedIn(dir: File): File? =
        dir.listFiles()?.firstOrNull { it.isFile && it.name.startsWith(STEM + ".") }

    /**
     * Mime type -> file extension. Only used to name the private copy (the bytes are never
     * re-encoded); any decoder sniffs the real format regardless.
     */
    fun extFor(mime: String?): String =
        when (mime?.lowercase()?.substringBefore(';')?.trim()) {
            "image/png" -> "png"
            "image/webp" -> "webp"
            "image/heic" -> "heic"
            "image/heif" -> "heif"
            "image/gif" -> "gif"
            "image/bmp", "image/x-ms-bmp" -> "bmp"
            "image/avif" -> "avif"
            else -> "jpg" // what almost every camera writes, and the picker's own default
        }
}

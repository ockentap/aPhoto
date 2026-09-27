package com.example.aphoto

import android.content.Context
import android.net.Uri
import java.io.File
import java.io.IOException

/**
 * Exactly one photo, in the app's own private storage.
 *
 * The bytes are copied out of the gallery instead of keeping the picker's read grant: that is what
 * lets aPhoto declare zero permissions, keep working after the original is deleted or the grant
 * expires, and never care about what else is in the album.
 */
object PhotoStore {

    private const val STEM = "photo"

    /** The stored photo, or null when nothing has been chosen yet / it was removed. */
    fun file(ctx: Context): File? =
        ctx.filesDir.listFiles()?.firstOrNull { it.isFile && it.name.startsWith(STEM + ".") }

    /** Copies the picked image into private storage and returns the copy. */
    fun import(ctx: Context, src: Uri): File {
        val ext = extFor(ctx.contentResolver.getType(src))
        val tmp = File(ctx.filesDir, STEM + "." + ext + ".tmp")
        ctx.contentResolver.openInputStream(src)?.use { input ->
            tmp.outputStream().use { out -> input.copyTo(out) }
        } ?: throw IOException("the picker handed back an unreadable image")
        clear(ctx)
        val dest = File(ctx.filesDir, STEM + "." + ext)
        if (!tmp.renameTo(dest)) {
            tmp.copyTo(dest, overwrite = true)
            tmp.delete()
        }
        return dest
    }

    fun clear(ctx: Context) {
        ctx.filesDir.listFiles()
            ?.filter { it.name.startsWith(STEM + ".") }
            ?.forEach { it.delete() }
    }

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

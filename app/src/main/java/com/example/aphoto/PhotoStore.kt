package com.example.aphoto

import android.content.Context
import android.net.Uri
import java.io.File
import java.io.IOException
import java.io.InputStream

/**
 * The chosen photos, in the app's own private storage - and nothing else.
 *
 * The bytes are copied out of the gallery instead of keeping the picker's read grant: that is what
 * lets aPhoto declare zero storage permissions, keep working after the originals are deleted or the
 * grant expires, and never care about what else is in the album.
 *
 * The whole of the file work lives in `copyInto`, which takes no Android types, so it can be tested
 * on a box with no phone. The set is staged completely before the old one is touched, so a pick that
 * fails halfway leaves the photos already in the app exactly as they were.
 */
object PhotoStore {

    private const val STEM = "photo"

    /** Staging lives in its own directory: the clean-up below must never reach into it. */
    private const val STAGING = "import.staging"

    /** One picked image: where its bytes come from, and the extension to file it under. */
    class Source(val ext: String, val open: () -> InputStream)

    /** The stored set, in the order it was picked. */
    fun files(ctx: Context): List<File> = filesIn(ctx.filesDir)

    /** Copies the picked images into private storage and returns the new set. */
    fun import(ctx: Context, uris: List<Uri>): List<File> {
        val resolver = ctx.contentResolver
        val sources = uris.map { uri ->
            Source(extFor(resolver.getType(uri))) {
                resolver.openInputStream(uri)
                    ?: throw IOException("the picker handed back an unreadable image")
            }
        }
        return copyInto(ctx.filesDir, sources)
    }

    /**
     * Reads every picked image into `dir` as the stored set: stage the whole set, then swap it in.
     *
     * Order matters here. The first shipped version staged into the very namespace its clean-up
     * deletes (`photo.jpg.tmp`), so every pick destroyed the copy it was holding and failed with
     * "that photo could not be read". Staging is therefore a separate directory, and `clearIn` only
     * ever removes `photo.*` files.
     */
    fun copyInto(dir: File, sources: List<Source>): List<File> {
        if (sources.isEmpty()) throw IOException("nothing was selected")

        val staging = File(dir, STAGING)
        staging.deleteRecursively()
        if (!staging.mkdirs()) throw IOException("cannot stage the picked photos")

        val staged = ArrayList<Pair<File, String>>(sources.size)
        try {
            sources.forEachIndexed { index, source ->
                val file = File(staging, name(index, source.ext))
                source.open().use { input -> file.outputStream().use { out -> input.copyTo(out) } }
                if (file.length() == 0L) throw IOException("the picked photo was empty")
                staged += file to source.ext
            }
        } catch (t: Throwable) {
            staging.deleteRecursively() // whatever is already in the app stays untouched
            throw t
        }

        clearIn(dir)
        val stored = staged.mapIndexed { index, (file, ext) ->
            val dest = File(dir, name(index, ext))
            if (!file.renameTo(dest)) {
                file.copyTo(dest, overwrite = true)
                file.delete()
            }
            dest
        }
        staging.deleteRecursively()
        return stored
    }

    /** Forget the photos (the Remove action): no stored set and no staging left behind. */
    fun clear(ctx: Context) = clearAllIn(ctx.filesDir)

    /** Only the stored set - used while a staging directory is being held. */
    internal fun clearIn(dir: File) {
        dir.listFiles()
            ?.filter { it.isFile && it.name.startsWith(STEM + ".") }
            ?.forEach { it.delete() }
    }

    internal fun clearAllIn(dir: File) {
        clearIn(dir)
        File(dir, STAGING).deleteRecursively()
    }

    internal fun filesIn(dir: File): List<File> =
        dir.listFiles()
            ?.filter { it.isFile && it.name.startsWith(STEM + ".") }
            ?.sortedBy { index(it.name) }
            ?: emptyList()

    private fun name(index: Int, ext: String) = STEM + "." + index + "." + ext

    /** Sorts `photo.2.jpg` before `photo.10.png`; anything unnumbered (a pre-set install) last. */
    private fun index(name: String): Int =
        name.removePrefix(STEM + ".").substringBefore('.').toIntOrNull() ?: Int.MAX_VALUE

    /**
     * Mime type -> file extension. Only used to name the private copies (the bytes are never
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

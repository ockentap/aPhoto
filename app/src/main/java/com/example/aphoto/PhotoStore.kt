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
 * The whole of the file work lives in `commit`, which takes no Android types, so it can be tested on
 * a box with no phone. New bytes are staged completely before anything already stored is touched, so
 * a pick that fails halfway leaves the photos already in the app exactly as they were; photos that
 * are kept are only renamed (never re-encoded or copied).
 */
object PhotoStore {

    private const val STEM = "photo"

    /** Staging lives in its own directory: the clean-up below must never reach into it. */
    private const val STAGING = "import.staging"

    /** One picked image: where its bytes come from, and the extension to file it under. */
    class Source(val ext: String, val open: () -> InputStream)

    /** The stored set, in the order it was picked and kept. */
    fun files(ctx: Context): List<File> = filesIn(ctx.filesDir)

    /** Replace the whole set with a fresh pick. */
    fun import(ctx: Context, uris: List<Uri>): List<File> =
        commit(ctx.filesDir, keep = emptyList(), add = sources(ctx, uris))

    /** Add to the existing set: the kept photos stay, in their order, and the new ones follow. */
    fun append(ctx: Context, keep: List<File>, uris: List<Uri>): List<File> =
        commit(ctx.filesDir, keep = keep, add = sources(ctx, uris))

    /** Drop everything the editor unchecked, keeping the rest in their order. */
    fun keepOnly(ctx: Context, keep: List<File>): List<File> =
        commit(ctx.filesDir, keep = keep, add = emptyList())

    private fun sources(ctx: Context, uris: List<Uri>): List<Source> {
        val resolver = ctx.contentResolver
        return uris.map { uri ->
            Source(extFor(resolver.getType(uri))) {
                resolver.openInputStream(uri)
                    ?: throw IOException("the picker handed back an unreadable image")
            }
        }
    }

    /**
     * Writes exactly this set into `dir`: the kept photos, in order, then the new ones.
     *
     * Order of work matters. The first shipped version staged into the very namespace its clean-up
     * deletes (`photo.jpg.tmp`), so every pick destroyed the copy it was holding and failed with
     * "that photo could not be read". Staging is therefore a separate directory, never matching the
     * `photo.` prefix, and the new bytes are read before a single stored file is moved.
     */
    fun commit(dir: File, keep: List<File>, add: List<Source>): List<File> {
        if (keep.isEmpty() && add.isEmpty()) throw IOException("nothing was selected")

        val staging = File(dir, STAGING)
        staging.deleteRecursively()
        if (!staging.mkdirs()) throw IOException("cannot stage the photos")

        // 1. the new bytes, first: if one cannot be read, what is stored stays untouched.
        val fresh = ArrayList<Pair<File, String>>(add.size)
        try {
            add.forEachIndexed { index, source ->
                val file = File(staging, "new." + index + "." + source.ext)
                source.open().use { input -> file.outputStream().use { out -> input.copyTo(out) } }
                if (file.length() == 0L) throw IOException("the picked photo was empty")
                fresh += file to source.ext
            }
        } catch (t: Throwable) {
            staging.deleteRecursively()
            throw t
        }

        // 2. the kept photos, moved aside by rename - 4 MB photos are never rewritten.
        val kept = ArrayList<Pair<File, String>>(keep.size)
        keep.forEachIndexed { index, file ->
            val ext = file.name.substringAfterLast('.', "jpg")
            val moved = File(staging, "keep." + index + "." + ext)
            if (!file.renameTo(moved)) {
                file.copyTo(moved, overwrite = true)
                file.delete()
            }
            kept += moved to ext
        }

        // 3. the set as it should look, then the old files (the unchecked ones) go away.
        val wanted = kept + fresh
        clearIn(dir)
        val stored = wanted.mapIndexed { index, (file, ext) ->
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

package it.uvd.app

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import android.provider.OpenableColumns
import it.uvd.app.core.galleryTarget
import it.uvd.app.core.sanitizeFileName
import it.uvd.app.ui.convert.MediaInfo
import it.uvd.app.ui.convert.parseFfmpegHeader
import java.io.File

/** Gallery (MediaStore) and content-URI helpers. A path that starts with `content://` is a gallery file; anything else is a plain file. */
class MediaStorage(private val ctx: Context) {
    private val resolver get() = ctx.contentResolver
    val convertDir get() = File(ctx.cacheDir, "convert").apply { mkdirs() }

    fun isUri(path: String) = path.startsWith("content://")

    /** Copies [file] into the gallery (video: Movies, audio: Music) and returns its content URI; the source file is deleted. */
    fun publish(file: File, name: String = file.name): String {
        val t = galleryTarget(name)
        val collection = if (t.audio) MediaStore.Audio.Media.EXTERNAL_CONTENT_URI else if (t.image) MediaStore.Images.Media.EXTERNAL_CONTENT_URI else MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, t.mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, t.relativePath)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = resolver.insert(collection, values) ?: error("MediaStore refused the file")
        try {
            resolver.openOutputStream(uri)!!.use { out -> file.inputStream().use { it.copyTo(out) } }
            resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            throw e
        }
        file.delete()
        return uri.toString()
    }

    fun exists(uri: String) = try { resolver.openFileDescriptor(Uri.parse(uri), "r")?.use { true } ?: false } catch (e: Exception) { false }

    fun size(path: String): Long =
        if (!isUri(path)) File(path).length()
        else query(Uri.parse(path), OpenableColumns.SIZE)?.toLongOrNull() ?: 0L

    fun displayName(uri: Uri): String? = query(uri, OpenableColumns.DISPLAY_NAME)

    private fun query(uri: Uri, column: String): String? = try {
        resolver.query(uri, arrayOf(column), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
    } catch (e: Exception) { null }

    /** Display names already in our gallery folders (to spot a video that was downloaded before). */
    fun galleryNames(): List<String> = listOf(MediaStore.Video.Media.EXTERNAL_CONTENT_URI to "Movies/", MediaStore.Audio.Media.EXTERNAL_CONTENT_URI to "Music/", MediaStore.Images.Media.EXTERNAL_CONTENT_URI to "Pictures/").flatMap { (c, p) ->
        try {
            resolver.query(c, arrayOf(MediaStore.MediaColumns.DISPLAY_NAME), "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ?", arrayOf("$p${galleryTarget("x.mp4").relativePath.substringAfter('/')}%"), null)
                ?.use { cur -> generateSequence { if (cur.moveToNext()) cur.getString(0) else null }.toList() }.orEmpty()
        } catch (e: Exception) { emptyList() }
    }

    /** A plain file for [path]: a content URI is copied into a unique cache folder under its own name (ffmpeg needs a file), a file path is returned as it is. */
    fun localize(path: String): File {
        if (!isUri(path)) return File(path)
        val uri = Uri.parse(path)
        val dest = tempCopyFile(convertDir, displayName(uri))
        try {
            (resolver.openInputStream(uri) ?: throw java.io.IOException("cannot open")).use { input -> dest.outputStream().use { input.copyTo(it) } }
        } catch (e: Exception) {
            dest.parentFile?.deleteRecursively()
            throw e
        }
        return dest
    }
    fun localize(uri: Uri): File = localize(uri.toString())

    /** Deletes [f] when it is one of our temporary copies (never a user file), and its folder once empty. */
    fun release(f: File) { if (isInside(convertDir, f)) { f.delete(); f.parentFile?.takeIf { isInside(convertDir, it) }?.delete() } }

    /** App start: gallery files saved under the old folder name move to the new one (same URIs). Files we do not own are skipped. */
    fun migrateLegacyGallery(): Int {
        if (android.os.Build.VERSION.SDK_INT < 29) return 0
        var moved = 0
        for (c in listOf(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, MediaStore.Audio.Media.EXTERNAL_CONTENT_URI)) try {
            val rows = resolver.query(c, arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.RELATIVE_PATH), "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ?", arrayOf("%/$LEGACY_GALLERY_FOLDER%"), null)
                ?.use { cur -> generateSequence { if (cur.moveToNext()) cur.getLong(0) to cur.getString(1) else null }.toList() }.orEmpty()
            for ((id, rel) in rows) {
                val target = migratedGalleryPath(rel ?: continue) ?: continue
                try {
                    if (resolver.update(android.content.ContentUris.withAppendedId(c, id), ContentValues().apply { put(MediaStore.MediaColumns.RELATIVE_PATH, target) }, null, null) > 0) moved++
                } catch (e: Exception) { android.util.Log.w("UVD", "gallery move skipped: ${e.javaClass.simpleName}") }
            }
        } catch (e: Exception) { android.util.Log.w("UVD", "gallery migration failed: ${e.javaClass.simpleName}") }
        if (moved > 0) android.util.Log.i("UVD", "moved $moved gallery files to the new folder")
        return moved
    }

    /** App start: copies left behind by a crash are removed once they are a day old. */
    fun clearCache() { purgeOlderThan(convertDir, DAY_MS) }
}

private const val LEGACY_GALLERY_FOLDER = "Universal Video Downloader"

/** `Movies/Universal Video Downloader/x` -> `Movies/AllDown/x` (same for Music); null for any other folder. */
fun migratedGalleryPath(rel: String): String? {
    for (top in listOf("Movies", "Music")) {
        val old = "$top/$LEGACY_GALLERY_FOLDER"
        if (rel == old || rel.startsWith("$old/")) return "$top/AllDown" + rel.removePrefix(old)
    }
    return null
}

private const val DAY_MS = 24 * 3600_000L

/** A unique folder per copy keeps the original name, so the converted file is named like the source (not "in-123…").
 *  No numeric id from the URI: picker URIs end in "video:123", which ContentUris.parseId cannot read. */
internal fun tempCopyFile(convertDir: File, displayName: String?): File =
    File(java.nio.file.Files.createTempDirectory(convertDir.toPath(), "in-").toFile(), sanitizeFileName(displayName ?: "media"))

internal fun isInside(dir: File, f: File) = f.canonicalPath.startsWith(dir.canonicalPath + File.separator)

/** Deletes the entries (files or copy folders) in [dir] last modified more than [maxAgeMs] before [now]; returns how many. */
internal fun purgeOlderThan(dir: File, maxAgeMs: Long, now: Long = System.currentTimeMillis()): Int =
    dir.listFiles()?.count { now - it.lastModified() > maxAgeMs && it.deleteRecursively() } ?: 0

/** The ffmpeg that youtubedl-android ships as `libffmpeg.so`, started with the libraries it needs (spike 10.3). */
class FfmpegBin(private val ctx: Context) {
    private val bin get() = File(ctx.applicationInfo.nativeLibraryDir, "libffmpeg.so")
    fun available() = bin.exists()

    fun builder(args: List<String>): ProcessBuilder {
        val pkg = File(ctx.noBackupFilesDir, "youtubedl-android/packages")
        return ProcessBuilder(listOf(bin.absolutePath) + args).apply {
            environment()["LD_LIBRARY_PATH"] = listOf(File(pkg, "ffmpeg/usr/lib"), File(pkg, "python/usr/lib"), File(ctx.applicationInfo.nativeLibraryDir)).joinToString(":")
        }
    }

    /** `ffmpeg -i` fails for lack of an output, but still prints the header we need on stderr. */
    fun probe(path: String): MediaInfo? = try {
        val p = builder(listOf("-hide_banner", "-i", path)).redirectErrorStream(true).start()
        p.outputStream.close()
        val text = p.inputStream.bufferedReader().readText()
        p.waitFor()
        parseFfmpegHeader(text, File(path).length())
    } catch (e: java.io.IOException) {
        android.util.Log.w("UVD", "probe failed: ${e.message}")
        null
    }
}

/** At most [max] bytes (InputStream.readNBytes needs Android 13). */
fun java.io.InputStream.readUpTo(max: Int): ByteArray {
    val out = java.io.ByteArrayOutputStream()
    val buf = ByteArray(8192)
    while (out.size() < max) {
        val k = read(buf, 0, minOf(buf.size, max - out.size()))
        if (k < 0) break
        out.write(buf, 0, k)
    }
    return out.toByteArray()
}

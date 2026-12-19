package it.uvd.app.core

/** Where a finished file goes in the phone gallery (MediaStore). */
data class GalleryTarget(val audio: Boolean, val relativePath: String, val mime: String, val image: Boolean = false)

private const val GALLERY_FOLDER = "AllDown"
private val AUDIO_MIME = mapOf(
    "mp3" to "audio/mpeg", "m4a" to "audio/mp4", "aac" to "audio/aac", "flac" to "audio/flac", "wav" to "audio/wav",
    "ogg" to "audio/ogg", "opus" to "audio/ogg", "weba" to "audio/webm", "mka" to "audio/x-matroska", "m4b" to "audio/mp4",
)
private val VIDEO_MIME = mapOf(
    "mp4" to "video/mp4", "m4v" to "video/mp4", "mkv" to "video/x-matroska", "webm" to "video/webm", "mov" to "video/quicktime",
    "3gp" to "video/3gpp", "avi" to "video/x-msvideo", "flv" to "video/x-flv", "ts" to "video/mp2t",
)

/** Audio goes to Music, video to Movies, both inside "AllDown". */
fun galleryTarget(fileName: String): GalleryTarget {
    val ext = fileName.substringAfterLast('.', "").lowercase()
    if (ext == "gif") return GalleryTarget(false, "Pictures/$GALLERY_FOLDER", "image/gif", image = true) // an image, not a video
    val audio = ext in AUDIO_MIME
    return GalleryTarget(audio, (if (audio) "Music/" else "Movies/") + GALLERY_FOLDER, AUDIO_MIME[ext] ?: VIDEO_MIME[ext] ?: "video/mp4")
}

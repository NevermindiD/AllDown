package it.uvd.app.core

val AUDIO_FORMATS = listOf("mp3", "wav", "aac", "m4a", "flac", "ogg", "opus")
val VIDEO_FORMATS = listOf("mp4", "mkv", "webm", "avi", "mov", "gif")

private val H264_CRF = mapOf("high" to "18", "medium" to "23", "low" to "28")
private val VP9_CRF = mapOf("high" to "28", "medium" to "32", "low" to "38")

const val GIF_FPS = 10
const val GIF_WIDTH = 480

// One pass: palette built from the clip itself (stats_mode=diff favours moving parts), 128 colours keep the file light.
private const val GIF_FILTER = "fps=$GIF_FPS,scale=$GIF_WIDTH:-2:flags=lanczos,split[a][b];[a]palettegen=max_colors=128:stats_mode=diff[p];" +
    "[b][p]paletteuse=dither=bayer:bayer_scale=5:diff_mode=rectangle"

/**
 * Codec/quality arguments for FFmpeg (everything between the input and the output file).
 * Audio bitrate applies to lossy audio and to the audio track of video containers; quality (CRF) to mp4/mkv/mov/webm.
 */
fun buildFfmpegArgs(targetFormat: String, audioBitrate: String = "192k", videoQuality: String = "medium", removeAudio: Boolean = false): List<String> {
    val fmt = targetFormat.lowercase().trimStart('.')
    val abr = audioBitrate.ifEmpty { "192k" }
    // removeAudio only matters for video formats; audio formats already drop the picture and keep the sound
    fun audio(codec: String) = if (removeAudio) listOf("-an") else listOf("-c:a", codec, "-b:a", abr)
    return when (fmt) {
        "wav" -> listOf("-vn", "-c:a", "pcm_s16le")
        "flac" -> listOf("-vn", "-c:a", "flac")
        "mp3", "aac", "m4a", "ogg", "opus" -> {
            val codec = mapOf("mp3" to "libmp3lame", "aac" to "aac", "m4a" to "aac", "ogg" to "libvorbis", "opus" to "libopus").getValue(fmt)
            listOf("-vn", "-c:a", codec, "-b:a", abr)
        }
        "gif" -> listOf("-an", "-vf", GIF_FILTER)
        "webm" -> listOf("-c:v", "libvpx-vp9", "-crf", VP9_CRF[videoQuality] ?: "32", "-b:v", "0") + audio("libopus")
        "avi" -> listOf("-c:v", "mpeg4", "-q:v", "4") + audio("libmp3lame")
        else -> {
            val args = listOf("-c:v", "libx264", "-preset", "fast", "-crf", H264_CRF[videoQuality] ?: "23") + audio("aac")
            if (fmt == "mp4") args + listOf("-movflags", "+faststart") else args
        }
    }
}

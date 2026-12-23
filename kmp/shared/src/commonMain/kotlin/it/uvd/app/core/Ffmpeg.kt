package it.uvd.app.core

val AUDIO_FORMATS = listOf("mp3", "wav", "aac", "m4a", "flac", "ogg", "opus")
val VIDEO_FORMATS = listOf("mp4", "mkv", "webm", "avi", "mov", "gif")

private val H264_CRF = mapOf("high" to "18", "medium" to "23", "low" to "28")
private val VP9_CRF = mapOf("high" to "28", "medium" to "32", "low" to "38")

const val GIF_FPS = 10
const val GIF_WIDTH = 480

// One pass: palette built from the clip itself (stats_mode=diff favours moving parts), 128 colours keep the file light.
// Never wider than the source: enlarging a small video only makes the GIF heavier.
private const val GIF_FILTER = "fps=$GIF_FPS,scale='min($GIF_WIDTH,iw)':-2:flags=lanczos,split[a][b];[a]palettegen=max_colors=128:stats_mode=diff[p];" +
    "[b][p]paletteuse=dither=bayer:bayer_scale=5:diff_mode=rectangle"

/** libopus and libvorbis refuse some inputs at some bitrates: convert the sound to something they accept, without probing. */
private fun audioFilter(codec: String, bitrate: String): List<String> {
    val kbps = bitrate.trimEnd('k').toIntOrNull() ?: 192
    return when (codec) {
        // "5.1(side)" is refused; mono stops at 256k per channel
        "libopus" -> listOf("-af", "aformat=channel_layouts=7.1|5.1|stereo" + if (kbps > 256) "" else "|mono")
        // fails at low or 96k rates; mono fails above 192k, 7.1 at or below it
        "libvorbis" -> listOf("-af", "aformat=sample_rates=44100|48000:channel_layouts=" +
            if (kbps > 192) "7.1|5.1|5.1(side)|stereo" else "5.1|5.1(side)|stereo|mono")
        else -> emptyList()
    }
}

/**
 * Codec/quality arguments for FFmpeg (everything between the input and the output file).
 * Audio bitrate applies to lossy audio and to the audio track of video containers; quality (CRF) to mp4/mkv/mov/webm.
 */
fun buildFfmpegArgs(targetFormat: String, audioBitrate: String = "192k", videoQuality: String = "medium", removeAudio: Boolean = false): List<String> {
    val fmt = targetFormat.lowercase().trimStart('.')
    val abr = audioBitrate.ifEmpty { "192k" }
    // removeAudio only matters for video formats; audio formats already drop the picture and keep the sound
    fun audio(codec: String) = if (removeAudio) listOf("-an") else listOf("-c:a", codec, "-b:a", abr) + audioFilter(codec, abr)
    return when (fmt) {
        "wav" -> listOf("-vn", "-c:a", "pcm_s16le")
        "flac" -> listOf("-vn", "-c:a", "flac")
        "mp3", "aac", "m4a", "ogg", "opus" -> {
            val codec = mapOf("mp3" to "libmp3lame", "aac" to "aac", "m4a" to "aac", "ogg" to "libvorbis", "opus" to "libopus").getValue(fmt)
            listOf("-vn", "-c:a", codec, "-b:a", abr) + audioFilter(codec, abr)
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

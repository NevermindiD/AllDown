package it.uvd.app.core

/** yt-dlp `--progress-template` decided in spike 10.2; launch with `--newline --progress`. */
const val YTDLP_PROGRESS_TEMPLATE =
    "download:%(progress._percent_str)s|%(progress._speed_str)s|%(progress._eta_str)s"

/** One parsed progress line; [speed] and [eta] are yt-dlp's own text, null when it says NA/Unknown. */
data class DownloadProgress(val percent: Double, val speed: String?, val eta: String?)

private val YTDLP_LINE = Regex("^\\s*(\\d+(?:\\.\\d+)?)%\\|([^|]*)\\|(.*)$")

/** Null when the line is not progress: the last such line that is an existing file is the final path. */
fun parseYtDlpProgress(line: String): DownloadProgress? {
    val m = YTDLP_LINE.find(line) ?: return null
    fun text(s: String) = s.trim().takeIf { it.isNotEmpty() && it != "NA" && !it.startsWith("Unknown") }
    return DownloadProgress(m.groupValues[1].toDouble().coerceIn(0.0, 100.0), text(m.groupValues[2]), text(m.groupValues[3]))
}

/** One line of `ffmpeg -progress pipe:1`. */
sealed interface FfmpegProgressLine {
    /** Position in the output, in microseconds (`out_time_ms` also holds microseconds, not milliseconds). */
    data class OutTime(val micros: Long) : FfmpegProgressLine
    data object End : FfmpegProgressLine
}

fun parseFfmpegProgress(line: String): FfmpegProgressLine? {
    val (key, value) = line.trim().split('=', limit = 2).takeIf { it.size == 2 } ?: return null
    return when (key) {
        "out_time_us", "out_time_ms" -> value.trim().toLongOrNull()?.takeIf { it >= 0 }?.let { FfmpegProgressLine.OutTime(it) }
        "progress" -> if (value.trim() == "end") FfmpegProgressLine.End else null
        else -> null
    }
}

/** Percent 0..100, or null (indeterminate) when the duration is unknown. */
fun ffmpegPercent(outTimeMicros: Long, durationSeconds: Double?): Double? {
    if (durationSeconds == null || durationSeconds <= 0) return null
    return (outTimeMicros / (durationSeconds * 1_000_000) * 100).coerceIn(0.0, 100.0)
}

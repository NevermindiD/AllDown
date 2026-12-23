package it.uvd.app.engine

private val STREAM_FILE = Regex("""^\[download] (?:Destination: (.+)|(.+) has already been downloaded.*)$""")
private val SUBTITLE_FILE = Regex("""\.(srt|vtt|ass|ttml|srv[123]|json3)$""", RegexOption.IGNORE_CASE)

/** Which stream (video, then audio) yt-dlp is on: one per file it names. Subtitle files are not streams. */
class StreamPhase {
    private val files = mutableSetOf<String>()
    private var subtitle = false

    fun see(line: String) {
        val m = STREAM_FILE.find(line.trimEnd()) ?: return
        val name = m.groupValues[1].ifEmpty { m.groupValues[2] }
        subtitle = SUBTITLE_FILE.containsMatchIn(name)
        if (!subtitle) files += name
    }

    /** 1 or more; null while a subtitle is downloading (its progress is not the video's). */
    val current: Int? get() = if (subtitle) null else maxOf(1, files.size)
}

/**
 * Turns yt-dlp's own output lines (`[download]  62.2% of ~ 10.00MiB at 1.20MiB/s ETA 00:05`) into events; the stream
 * phase comes from [StreamPhase]. youtubedl-android hands the lines over one by one.
 */
class DownloadLines {
    private val phase = StreamPhase()
    private var merging = false

    fun map(line: String): DownloadEvent? {
        phase.see(line)
        val m = PROGRESS.find(line)
        if (m != null) {
            val percent = m.groupValues[1].toDouble().coerceIn(0.0, 100.0)
            return phase.current?.let { DownloadEvent.Progress(percent, field(SPEED, line), field(ETA, line), it) }
        }
        if ((line.startsWith("[Merger]") || line.startsWith("[ExtractAudio]")) && !merging) {
            merging = true
            return DownloadEvent.Merging
        }
        return null
    }

    private fun field(r: Regex, line: String) = r.find(line)?.groupValues?.get(1)?.takeIf { !it.startsWith("Unknown") && it != "NA" }

    private companion object {
        val PROGRESS = Regex("""^\[download]\s+(\d+(?:\.\d+)?)%""")
        val SPEED = Regex("""\bat\s+(\S+)""")
        val ETA = Regex("""\bETA\s+(\S+)""")
    }
}

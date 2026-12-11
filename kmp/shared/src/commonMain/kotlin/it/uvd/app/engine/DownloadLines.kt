package it.uvd.app.engine

/**
 * Turns yt-dlp's own output lines (`[download]  62.2% of ~ 10.00MiB at 1.20MiB/s ETA 00:05`) into events; the stream
 * phase counts up each time the percentage drops (video, then audio). youtubedl-android hands the lines over one by one.
 */
class DownloadLines {
    private var phase = 0
    private var last = -1.0
    private var merging = false

    fun map(line: String): DownloadEvent? {
        val m = PROGRESS.find(line)
        if (m != null) {
            val percent = m.groupValues[1].toDouble().coerceIn(0.0, 100.0)
            if (percent < last) phase++
            last = percent
            return DownloadEvent.Progress(percent, field(SPEED, line), field(ETA, line), phase + 1)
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

package it.uvd.app.ui.convert

private val DURATION = Regex("""Duration: (\d+):(\d+):(\d+(?:\.\d+)?)""")
private val STREAM = Regex("""^\s*Stream #""")
private val PICTURE_SIZE = Regex("""[ ,](\d{2,5})x(\d{2,5})[ ,\[]""")

/**
 * Reads what `ffmpeg -i file` prints on stderr: duration, whether there is a real video track (a cover picture
 * inside an mp3 is not one) and an audio track, and the picture size.
 */
fun parseFfmpegHeader(text: String, sizeBytes: Long): MediaInfo? {
    val dur = DURATION.find(text)?.destructured?.let { (h, m, s) -> h.toInt() * 3600 + m.toInt() * 60 + s.toDouble() }
    val streams = text.lines().filter { STREAM.containsMatchIn(it) }
    val video = streams.firstOrNull { ": Video:" in it && "attached pic" !in it }
    val hasAudio = streams.any { ": Audio:" in it }
    if (dur == null && video == null && !hasAudio) return null
    val size = video?.let { PICTURE_SIZE.find("$it,")?.destructured }
    return MediaInfo(sizeBytes, dur, size?.component1()?.toInt(), size?.component2()?.toInt(), video != null, hasAudio)
}

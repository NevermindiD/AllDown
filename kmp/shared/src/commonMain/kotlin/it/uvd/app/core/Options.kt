package it.uvd.app.core

/** Target of "Solo audio": the yt-dlp `--audio-format` value is [ext]. */
enum class AudioFormat(val ext: String, val label: String) {
    MP3("mp3", "MP3"), M4A("m4a", "M4A"), OPUS("opus", "Opus"), FLAC("flac", "FLAC");

    companion object { fun of(ext: String?) = entries.firstOrNull { it.ext == ext } ?: MP3 }
}

/** Speed limits offered, in MB/s (null = no limit). */
val SPEED_LIMITS = listOf(1, 2, 5, 10)

/**
 * The "Opzioni" of one download. [subLang], [startSec], [endSec] and [maxHeight] belong to one video;
 * the rest is remembered between runs.
 */
data class DownloadOptions(
    val subLang: String? = null,
    val embedInfo: Boolean = true,
    /** False after yt-dlp refused the cover's file extension: metadata is still embedded. */
    val embedThumbnail: Boolean = true,
    val audioFormat: AudioFormat = AudioFormat.MP3,
    val startSec: Long? = null,
    val endSec: Long? = null,
    val limitMBps: Int? = null,
) {
    val hasSection: Boolean get() = startSec != null || endSec != null

    /** Without FFmpeg nothing can be embedded or cut. */
    fun withoutFfmpeg() = copy(subLang = null, embedInfo = false, startSec = null, endSec = null)

    companion object { val NONE = DownloadOptions(embedInfo = false) }
}

/** "Best video up to [height] p, plus best audio": the playlist preset. */
fun heightSelector(height: Int) = "bv*[height<=$height]+ba/b[height<=$height]"

/** Extension of the file a download ends up as. [sourceExt] counts only for streams kept as they are (MUXED, AUDIO). */
fun outputExt(kind: FormatKind, sourceExt: String, o: DownloadOptions): String = when (kind) {
    FormatKind.AUTO_BEST, FormatKind.VIDEO -> "mp4"
    FormatKind.AUDIO_EXTRACT -> o.audioFormat.ext
    else -> sourceExt
}

// Subtitles go into containers that carry them; yt-dlp may fail to put a cover into webm/opus/flac, so those get no cover (metadata still goes in).
private val SUB_CONTAINERS = setOf("mp4", "mkv", "webm")
private val THUMB_CONTAINERS = setOf("mp4", "m4a", "mp3", "mkv")

/** Pure builder of the yt-dlp arguments for a chosen format and the options. */
fun ytDlpFormatArgs(kind: FormatKind, formatId: String, o: DownloadOptions = DownloadOptions.NONE, sourceExt: String = "mp4"): List<String> = buildList {
    add("-f"); add(formatId)
    if (kind == FormatKind.AUTO_BEST || kind == FormatKind.VIDEO) { add("-S"); add(MP4_FORMAT_SORT) }
    add("--merge-output-format"); add("mp4")
    if (kind == FormatKind.AUDIO_EXTRACT) { add("-x"); add("--audio-format"); add(o.audioFormat.ext); add("--audio-quality"); add("0") }
    val ext = outputExt(kind, sourceExt, o)
    val audioOnly = kind == FormatKind.AUDIO_EXTRACT || kind == FormatKind.AUDIO
    if (o.subLang != null && !audioOnly && ext in SUB_CONTAINERS) {
        // --write-auto-subs: the chosen language may exist only as an automatic caption (a real subtitle still wins)
        addAll(listOf("--embed-subs", "--write-auto-subs", "--sub-langs", o.subLang, "--convert-subs", "srt"))
    }
    if (o.embedInfo) {
        add("--embed-metadata")
        // video: no upload date inside the file, or galleries file it under that year (e.g. 2005) instead of the download day
        if (!audioOnly) { add("--parse-metadata"); add(":(?P<meta_date>)") }
        if (o.embedThumbnail && ext in THUMB_CONTAINERS) add("--embed-thumbnail")
    }
    if (o.hasSection) {
        add("--download-sections"); add("*${o.startSec ?: 0}-${o.endSec ?: "inf"}"); add("--force-keyframes-at-cuts")
    }
    o.limitMBps?.let { add("-r"); add("${it}M") }
}

/**
 * Rough size of the finished download, or null when unknown. MP3 is taken as 190 kbit/s and FLAC as 1000 kbit/s of [durationSeconds];
 * a valid section scales the result by its share of the duration.
 */
fun estimateDownloadBytes(f: VideoFormat, durationSeconds: Long?, o: DownloadOptions): Long? {
    val dur = durationSeconds?.takeIf { it > 0 }
    var bytes = f.filesize?.takeIf { it > 0 }
    if (f.kind == FormatKind.AUDIO_EXTRACT && dur != null) {
        val kbps = when (o.audioFormat) { AudioFormat.MP3 -> 190L; AudioFormat.FLAC -> 1000L; else -> null }
        if (kbps != null) bytes = kbps * 125 * dur
    }
    if (bytes == null) return null
    if (o.hasSection && dur != null) {
        val start = o.startSec ?: 0L
        val end = minOf(o.endSec ?: dur, dur)
        if (start in 0 until end) bytes = (bytes.toDouble() * (end - start) / dur).toLong()
    }
    return bytes
}

/** "90", "1:30" or "1:02:03" as seconds; null when it is not a time. */
fun parseClock(text: String): Long? {
    val parts = text.trim().split(':')
    if (parts.size > 3 || parts.any { it.isEmpty() || !it.all(Char::isDigit) || it.length > 6 }) return null
    return parts.fold(0L) { acc, p -> acc * 60 + p.toLong() }
}

/** Result of checking the two time fields: [error] is an Italian message, or both fields are fine. */
data class SectionCheck(val startSec: Long? = null, val endSec: Long? = null, val error: String? = null)

const val MSG_BAD_CLOCK = "Scrivi il tempo come minuti:secondi (1:30) o ore:minuti:secondi (1:02:03)."
const val MSG_RANGE_ORDER = "L'inizio deve venire prima della fine."

fun checkSection(from: String, to: String, durationSeconds: Long?): SectionCheck {
    if (from.isBlank() && to.isBlank()) return SectionCheck()
    val s = if (from.isBlank()) 0L else parseClock(from) ?: return SectionCheck(error = MSG_BAD_CLOCK)
    val e = if (to.isBlank()) null else parseClock(to) ?: return SectionCheck(error = MSG_BAD_CLOCK)
    if (e != null && s >= e) return SectionCheck(error = MSG_RANGE_ORDER)
    if (durationSeconds != null && durationSeconds > 0) {
        if (s >= durationSeconds) return SectionCheck(error = "L'inizio è oltre la durata del video (${formatDuration(durationSeconds.toDouble())}).")
        if (e != null && e > durationSeconds) return SectionCheck(error = "La fine è oltre la durata del video (${formatDuration(durationSeconds.toDouble())}).")
    }
    return SectionCheck(s, e)
}

/** Subtitle language to use: the remembered [pref] if the video has it, else Italian, else English, else none. */
fun resolveSubLang(pref: String?, available: List<String>): String? =
    if (pref == null) null else listOf(pref, "it", "en").firstOrNull { it in available }

/** Subtitle languages worth offering, in display priority (automatic captions list every language: only these are kept). */
val SUB_LANG_NAMES: Map<String, String> = linkedMapOf(
    "it" to "Italiano", "en" to "Inglese", "es" to "Spagnolo", "fr" to "Francese", "de" to "Tedesco", "pt" to "Portoghese", "ru" to "Russo",
    "ja" to "Giapponese", "ko" to "Coreano", "zh" to "Cinese", "ar" to "Arabo", "hi" to "Hindi", "nl" to "Olandese", "pl" to "Polacco",
    "tr" to "Turco", "uk" to "Ucraino", "el" to "Greco", "sv" to "Svedese", "ro" to "Rumeno",
)

/** Short names for the commonest subtitle codes; others show their code. */
fun subLangLabel(code: String): String = SUB_LANG_NAMES[code]?.let { "$it ($code)" } ?: code

/** One video of a playlist, as listed (not yet analysed). */
data class PlaylistEntry(val url: String, val id: String, val title: String, val durationSeconds: Long?, /** yt-dlp `ie_key` of this entry: its own site check. */ val extractor: String? = null)

/** A playlist: at most [MAX_PLAYLIST_SHOWN] entries are listed; [total] is how many it has when yt-dlp says. */
data class PlaylistInfo(val title: String, val webpageUrl: String, val entries: List<PlaylistEntry>, val total: Int?, val extractor: String?) {
    /** More pages to load: known total not reached, or (unknown total) the last page came back full. */
    val hasMore: Boolean get() = total?.let { entries.size < it } ?: (entries.isNotEmpty() && entries.size % MAX_PLAYLIST_SHOWN == 0)
}

const val MAX_PLAYLIST_SHOWN = 50

/** Thrown by [buildMetadata] for a playlist link; carries the list so no second request is needed. */
class PlaylistException(val playlist: PlaylistInfo) : AnalyzerException(MSG_PLAYLIST)

const val MSG_PLAYLIST = "È una playlist: scegli i video da scaricare."

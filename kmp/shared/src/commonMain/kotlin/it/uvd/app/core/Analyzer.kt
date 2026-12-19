package it.uvd.app.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull

open class AnalyzerException(message: String) : Exception(message)

/**
 * What a choice means for the downloader: AUTO_BEST (best video+audio), AUDIO_EXTRACT (best audio converted to MP3),
 * VIDEO (video-only stream + separate audio), AUDIO (audio stream as-is), MUXED (single file as-is).
 */
enum class FormatKind { AUTO_BEST, AUDIO_EXTRACT, VIDEO, AUDIO, MUXED }

data class VideoFormat(
    val formatId: String,
    val ext: String,
    val resolution: String = "N/A",
    val height: Int? = null,
    val width: Int? = null,
    val filesize: Long? = null,
    val vcodec: String = "none",
    val acodec: String = "none",
    val fps: Double? = null,
    val tbr: Double? = null,
    val note: String = "",
    val isVideo: Boolean = true,
    val isAudio: Boolean = false,
    val isMuxed: Boolean = false,
    val kind: FormatKind = FormatKind.VIDEO,
) {
    /** Short name of the video codec (empty when unknown). */
    val codecLabel: String
        get() {
            val v = vcodec.lowercase()
            return CODEC_LABELS.firstOrNull { v.startsWith(it.first) }?.second ?: ""
        }

    val filesizeFormatted: String get() = if (filesize == null || filesize <= 0) "~dimensione non nota" else formatSize(filesize)

    /** User-facing label for the quality list. */
    val displayName: String
        get() {
            val parts = mutableListOf<String>()
            if (isAudio && !isVideo) {
                parts += "Solo Audio (${ext.uppercase()})"
                tbr?.let { if (it > 0) parts += "${it.toInt()}kbps" }
            } else {
                parts += when {
                    resolution.isNotEmpty() && resolution != "N/A" -> resolution
                    height != null -> "${height}p"
                    else -> "Video"
                }
                parts += "(${ext.uppercase()})"
                if (codecLabel.isNotEmpty() && (kind == FormatKind.VIDEO || kind == FormatKind.MUXED)) parts += "· $codecLabel"
                if (fps != null && fps > 30) parts += "${fps.toInt()}fps"
                if (!isMuxed && acodec == "none") parts += "[Richiede fusione audio]"
            }
            if (filesize != null && filesize > 0) parts += "- circa $filesizeFormatted"
            return parts.joinToString(" ")
        }

    private companion object {
        val CODEC_LABELS = listOf(
            "avc" to "H.264", "h264" to "H.264", "vp09" to "VP9", "vp9" to "VP9",
            "av01" to "AV1", "hev" to "H.265", "hvc" to "H.265",
        )
    }
}

data class VideoMetadata(
    val id: String,
    val title: String,
    val webpageUrl: String,
    val platform: String,
    val durationSeconds: Long?,
    val uploader: String?,
    val thumbnailUrl: String?,
    val description: String?,
    val formats: List<VideoFormat>,
    /** yt-dlp's extractor name ("Generic" = a site it has no dedicated support for). */
    val extractor: String? = null,
    /** yt-dlp's `webpage_url`: where the link ended up after redirects. */
    val finalUrl: String? = null,
    /** File extensions yt-dlp reported (the item and each stream), for the safety check. */
    val extensions: List<String> = emptyList(),
    /** Subtitle languages: all real subtitles first, then the automatic captions in [SUB_LANG_NAMES] (by its priority). */
    val subtitleLangs: List<String> = emptyList(),
) {
    val durationFormatted: String
        get() = if (durationSeconds == null || durationSeconds <= 0) "Durata sconosciuta" else formatDuration(durationSeconds.toDouble())
}

/** Selector that takes the best video and audio, or the best single file. */
const val BEST_SELECTOR = "bv*+ba/b"

/** Among equally sized streams prefer H.264/AAC so the merged mp4 plays everywhere (yt-dlp `-S`). */
const val MP4_FORMAT_SORT = "res,vcodec:h264,acodec:aac"

private val json = Json { isLenient = true }

private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.contentOrNull
private fun JsonObject.num(key: String): Double? = (this[key] as? JsonPrimitive)?.doubleOrNull
private fun JsonObject.flag(key: String): Boolean = (this[key] as? JsonPrimitive)?.booleanOrNull == true

/** Parses the stdout of `yt-dlp -J --no-playlist <link>` and builds the metadata, or throws [AnalyzerException]. */
fun analyzeJson(text: String, url: String, ffmpegAvailable: Boolean, knownSizes: Map<String, Long> = emptyMap()): VideoMetadata {
    val root: JsonElement = try {
        json.parseToJsonElement(text)
    } catch (e: Exception) {
        throw AnalyzerException("Nessuna informazione estratta dal link indicato.")
    }
    val info = root as? JsonObject ?: throw AnalyzerException("Nessuna informazione estratta dal link indicato.")
    return buildMetadata(info, url, ffmpegAvailable, knownSizes)
}

/**
 * format_id -> direct https url of the formats whose size yt-dlp could not tell (no filesize and no tbr x duration),
 * so the engine can ask the server for it (HEAD). Empty for playlists or invalid JSON; never throws.
 */
fun unsizedLinks(text: String, max: Int = 12): Map<String, String> {
    val info = try { json.parseToJsonElement(text) as? JsonObject } catch (e: Exception) { null } ?: return emptyMap()
    if (info.str("_type") == "playlist" || "entries" in info) return emptyMap()
    val noDuration = (info.num("duration") ?: 0.0) <= 0
    val out = LinkedHashMap<String, String>()
    for (f in (info["formats"] as? JsonArray)?.mapNotNull { it as? JsonObject } ?: emptyList()) {
        val id = f.str("format_id") ?: continue
        val link = f.str("url") ?: continue
        val unsized = (f.num("filesize") ?: 0.0) <= 0 && (f.num("filesize_approx") ?: 0.0) <= 0 && ((f.num("tbr") ?: 0.0) <= 0 || noDuration)
        if (unsized && !f.flag("has_drm") && f.str("protocol") == "https" && link.startsWith("https://")) out[id] = link
        if (out.size >= max) break
    }
    return out
}

private fun JsonObject.keys(key: String): List<String> = ((this[key] as? JsonObject)?.keys ?: emptySet()).filter { it != "live_chat" }

private fun playlistEntries(info: JsonObject): List<PlaylistEntry> =
    (info["entries"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }.filter { it.str("_type") != "playlist" }.mapNotNull {
        val u = it.str("url") ?: it.str("webpage_url") ?: return@mapNotNull null
        PlaylistEntry(u, it.str("id") ?: u, it.str("title") ?: "Video senza titolo", it.num("duration")?.toLong(), it.str("ie_key"))
    }

/** Entries of a later page of a playlist (stdout of `yt-dlp -J --flat-playlist --playlist-items a-b`); empty when unreadable. */
fun parsePlaylistPage(text: String): List<PlaylistEntry> =
    try { (json.parseToJsonElement(text) as? JsonObject)?.let(::playlistEntries).orEmpty() } catch (e: Exception) { emptyList() }

private fun buildPlaylist(info: JsonObject, url: String): PlaylistInfo {
    val entries = playlistEntries(info)
    return PlaylistInfo(
        info.str("title") ?: "Playlist", url, entries.take(MAX_PLAYLIST_SHOWN),
        info.num("playlist_count")?.toInt() ?: entries.size.takeIf { it > MAX_PLAYLIST_SHOWN }, info.str("extractor_key"),
    )
}

fun buildMetadata(info: JsonObject, url: String, ffmpegAvailable: Boolean, knownSizes: Map<String, Long> = emptyMap()): VideoMetadata {
    if (info.isEmpty()) throw AnalyzerException("Nessuna informazione estratta dal link indicato.")
    if (info.str("_type") == "playlist" || "entries" in info) throw PlaylistException(buildPlaylist(info, url))
    if (info.flag("is_live") || info.str("live_status") in listOf("is_live", "is_upcoming")) {
        throw AnalyzerException("È una diretta (o non ancora iniziata): non si può scaricare finché è in corso.")
    }
    val raw = (info["formats"] as? JsonArray)?.mapNotNull { it as? JsonObject } ?: emptyList()
    val usable = raw.filter { !it.flag("has_drm") }
    if (raw.isNotEmpty() && usable.isEmpty()) throw AnalyzerException("Il contenuto è protetto da DRM e non si può scaricare.")

    val detected = detectPlatform(url)
    return VideoMetadata(
        id = info.str("id") ?: "unknown_id",
        title = info.str("title") ?: "Video senza titolo",
        webpageUrl = url,
        platform = if (detected != GENERIC_PLATFORM) detected else info.str("extractor_key") ?: detected,
        durationSeconds = info.num("duration")?.toLong(),
        uploader = info.str("uploader") ?: info.str("channel") ?: info.str("creator"),
        thumbnailUrl = info.str("thumbnail"),
        description = info.str("description"),
        formats = parseFormats(usable, ffmpegAvailable, info.num("duration"), knownSizes),
        extractor = info.str("extractor_key") ?: info.str("extractor"),
        finalUrl = info.str("webpage_url"),
        extensions = listOfNotNull(info.str("ext")) + raw.mapNotNull { it.str("ext") },
        subtitleLangs = (info.keys("subtitles") + SUB_LANG_NAMES.keys.filter { it in info.keys("automatic_captions") }).distinct(),
    )
}

private fun autoEntries(ffmpegAvailable: Boolean): List<VideoFormat> =
    if (ffmpegAvailable) listOf(
        VideoFormat(BEST_SELECTOR, "mp4", "Migliore Qualità (Automatica)", note = "Consigliata: seleziona la massima risoluzione video e audio disponibile",
            isVideo = true, isAudio = true, isMuxed = true, kind = FormatKind.AUTO_BEST),
        VideoFormat("bestaudio/best", "mp3", "Solo Audio (Migliore qualità)", note = "Estrae solo la traccia audio",
            isVideo = false, isAudio = true, isMuxed = false, kind = FormatKind.AUDIO_EXTRACT),
    ) else listOf(
        VideoFormat("b", "mp4", "Migliore Qualità (file unico, senza FFmpeg)", note = "FFmpeg non trovato: solo formati che non richiedono unione",
            isVideo = true, isAudio = true, isMuxed = true, kind = FormatKind.AUTO_BEST),
        VideoFormat("bestaudio/best", "originale", "Solo Audio (formato originale)", note = "FFmpeg non trovato: nessuna conversione in MP3",
            isVideo = false, isAudio = true, isMuxed = false, kind = FormatKind.AUDIO),
    )

/**
 * Filters, deduplicates (best bitrate per kind/height/codec) and orders the streams of a `-J` formats array.
 * Without FFmpeg, choices that need merging or conversion are not offered.
 */
fun parseFormats(raw: List<JsonObject>, ffmpegAvailable: Boolean, durationSeconds: Double? = null, knownSizes: Map<String, Long> = emptyMap()): List<VideoFormat> {
    // Declared size, else bitrate x duration, else a size the engine measured; null when none is known.
    fun sizeOf(f: JsonObject): Long? =
        (f.num("filesize")?.takeIf { it > 0 } ?: f.num("filesize_approx")?.takeIf { it > 0 }
            ?: f.num("tbr")?.takeIf { it > 0 && durationSeconds != null && durationSeconds > 0 }?.let { it * 1000 / 8 * durationSeconds!! })?.toLong()
            ?: f.str("format_id")?.let { knownSizes[it] }
    // The audio a video-only stream gets merged with: best m4a, else best audio.
    val audioOnly = raw.filter { (it.str("vcodec") ?: "none") == "none" && (it.str("acodec") ?: "none") != "none" }
    val bestAudio = audioOnly.filter { it.str("ext") == "m4a" }.maxByOrNull { it.num("tbr") ?: 0.0 } ?: audioOnly.maxByOrNull { it.num("tbr") ?: 0.0 }
    val bestAudioSize = bestAudio?.let(::sizeOf)
    val anyAudioSize = audioOnly.maxByOrNull { it.num("tbr") ?: 0.0 }?.let(::sizeOf)
    val bestByKey = LinkedHashMap<String, VideoFormat>()
    for (f in raw) {
        val vcodec = f.str("vcodec") ?: "none"
        val acodec = f.str("acodec") ?: "none"
        // storyboards / image slices
        if (f.str("format_note") == "storyboard" || (vcodec == "none" && acodec == "none")) continue

        val height = f.num("height")?.toInt()?.takeIf { it > 0 }
        val width = f.num("width")?.toInt()?.takeIf { it > 0 }
        val filesize = sizeOf(f)
        val fps = f.num("fps")
        val tbr = f.num("tbr")
        val ext = f.str("ext") ?: "mp4"
        val id = f.str("format_id") ?: "None"
        val isVideo = vcodec != "none"
        val isAudio = acodec != "none"
        val isMuxed = isVideo && isAudio
        val res = when {
            height != null -> "${height}p"
            width != null -> "${width}w"
            !f.str("resolution").isNullOrEmpty() -> f.str("resolution")!!
            isAudio && !isVideo -> "Audio"
            else -> "Standard"
        }
        val (kind, selector) = when {
            isMuxed -> FormatKind.MUXED to id
            isVideo -> {
                if (!ffmpegAvailable) continue // video-only streams need FFmpeg to be merged with audio
                // explicit audio pairing: no silent "/best" fallback to a different quality
                FormatKind.VIDEO to "$id+bestaudio[ext=m4a]/$id+bestaudio"
            }
            else -> FormatKind.AUDIO to id
        }
        val fmt = VideoFormat(selector, ext, res, height, width,
            if (kind == FormatKind.VIDEO) filesize?.let { it + (bestAudioSize ?: 0L) } else filesize, vcodec, acodec, fps, tbr, f.str("format_note") ?: "",
            isVideo, isAudio, isMuxed, kind)
        val key = if (kind == FormatKind.AUDIO) "$kind|$ext"
        else "$kind|$height|${fps != null && fps > 30}|${fmt.codecLabel.ifEmpty { vcodec.substringBefore('.') }}"
        val current = bestByKey[key]
        if (current == null || (tbr ?: 0.0) >= (current.tbr ?: 0.0)) bestByKey[key] = fmt
    }

    // automatic entries first, then video by height descending, then audio; stable among equals
    fun rank(f: VideoFormat): Triple<Int, Int, Double> = when {
        f.kind == FormatKind.AUTO_BEST -> Triple(100, 99999, 0.0)
        f.kind == FormatKind.AUDIO_EXTRACT -> Triple(90, 0, 0.0)
        f.isVideo && f.height != null -> Triple(50, f.height, f.tbr ?: 0.0)
        f.isVideo -> Triple(40, 0, f.tbr ?: 0.0)
        else -> Triple(10, 0, f.tbr ?: 0.0)
    }
    val sorted = (autoEntries(ffmpegAvailable) + bestByKey.values).sortedWith(
        compareByDescending<VideoFormat> { rank(it).first }.thenByDescending { rank(it).second }.thenByDescending { rank(it).third },
    )
    // what `-S res,vcodec:h264,acodec:aac` picks: tallest, then H.264, then yt-dlp's codec order, then fps, then bitrate
    fun codecRank(f: VideoFormat) = listOf("H.264", "AV1", "VP9", "H.265").indexOf(f.codecLabel).let { if (it < 0) 9 else it }
    val top = sorted.filter { it.kind == FormatKind.VIDEO || it.kind == FormatKind.MUXED }
        .minWithOrNull(compareByDescending<VideoFormat> { it.height ?: 0 }.thenBy { codecRank(it) }.thenByDescending { it.fps ?: 0.0 }.thenByDescending { it.tbr ?: 0.0 })
    return sorted.map {
        when {
            it.kind == FormatKind.AUTO_BEST -> it.copy(filesize = top?.filesize)
            it.kind == FormatKind.AUDIO_EXTRACT || (it.kind == FormatKind.AUDIO && it.formatId == "bestaudio/best") -> it.copy(filesize = anyAudioSize)
            else -> it
        }
    }
}

package it.uvd.app.core

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private fun fmt(id: String, ext: String, vcodec: String, acodec: String, height: Int? = null, tbr: Int? = null, note: String? = null, drm: Boolean = false) =
    buildJsonObject {
        put("format_id", id); put("ext", ext); put("vcodec", vcodec); put("acodec", acodec)
        height?.let { put("height", it) }; tbr?.let { put("tbr", it) }; note?.let { put("format_note", it) }
        if (drm) put("has_drm", true)
    }

// yt-dlp lists formats from worst to best
private val RAW = listOf(
    fmt("139", "m4a", "none", "mp4a.40.5", tbr = 48),
    fmt("140", "m4a", "none", "mp4a.40.2", tbr = 129),
    fmt("18", "mp4", "avc1.42001E", "mp4a.40.2", 360, 500),
    fmt("135", "mp4", "avc1.4d401f", "none", 480, 600),
    fmt("136", "mp4", "avc1.4d401f", "none", 720, 1000),
    fmt("398", "mp4", "av01.0.05M.08", "none", 720, 1500),
    fmt("sb0", "mhtml", "none", "none", note = "storyboard"),
)

private fun info(formats: List<JsonObject>, vararg extra: Pair<String, Any>) = buildJsonObject {
    put("id", "x"); put("title", "T")
    extra.forEach { (k, v) -> if (v is Boolean) put(k, v) else put(k, v.toString()) }
    put("formats", buildJsonArray { formats.forEach { add(it) } })
}

class AnalyzerTest {
    private val formats = parseFormats(RAW, ffmpegAvailable = true)
    private fun of(kind: FormatKind) = formats.filter { it.kind == kind }

    @Test fun automaticEntriesComeFirst() {
        assertEquals(FormatKind.AUTO_BEST, formats[0].kind)
        assertEquals(FormatKind.AUDIO_EXTRACT, formats[1].kind)
        assertEquals("bv*+ba/b", formats[0].formatId)
    }

    @Test fun autoEstimateFollowsWhatTheSorterPicks() {
        // same height: yt-dlp's -S prefers H.264 over the bigger AV1; taller still wins over codec
        val f = parseFormats(RAW, true, durationSeconds = 100.0)
        val h264 = f.first { it.formatId == "136+bestaudio[ext=m4a]/136+bestaudio" }
        assertEquals(h264.filesize, f[0].filesize)
        val tall = parseFormats(RAW + fmt("313", "webm", "vp9", "none", 2160, 4000), true, durationSeconds = 100.0)
        assertEquals(tall.first { it.height == 2160 }.filesize, tall[0].filesize)
    }

    @Test fun videoOnlyIsNotAudioExtraction() {
        assertTrue(of(FormatKind.VIDEO).isNotEmpty())
        assertTrue(of(FormatKind.VIDEO).all { it.isVideo })
    }

    @Test fun audioKeepsBestVariant() {
        val audio = of(FormatKind.AUDIO)
        assertEquals(1, audio.size)
        assertEquals(129.0, audio[0].tbr)
        assertEquals("140", audio[0].formatId)
    }

    @Test fun videoDedupKeepsBestBitratePerCodec() {
        val v720 = of(FormatKind.VIDEO).filter { it.height == 720 }
        assertEquals(setOf(1000.0, 1500.0), v720.map { it.tbr }.toSet())
        assertEquals(2, v720.map { it.codecLabel }.toSet().size)
    }

    @Test fun sameCodecAndHeightKeepsOnlyBest() {
        val f = parseFormats(listOf(fmt("a", "mp4", "avc1", "none", 720, 900), fmt("b", "mp4", "avc1", "none", 720, 1100)), true)
        assertEquals(listOf("b+bestaudio[ext=m4a]/b+bestaudio"), of0(f, FormatKind.VIDEO))
    }

    private fun of0(f: List<VideoFormat>, k: FormatKind) = f.filter { it.kind == k }.map { it.formatId }

    @Test fun videoSelectorHasNoSilentBestFallback() {
        for (f in of(FormatKind.VIDEO)) {
            assertTrue(f.formatId.startsWith("136+") || f.formatId.startsWith("398+") || f.formatId.startsWith("135+"))
            assertFalse("/best" in f.formatId)
            assertTrue("bestaudio[ext=m4a]" in f.formatId)
        }
    }

    @Test fun mutedFormatDownloadedAsIs() = assertEquals(listOf("18"), of(FormatKind.MUXED).map { it.formatId })

    @Test fun storyboardsAreSkipped() = assertTrue(formats.none { it.formatId == "sb0" })

    @Test fun orderIsHeightDescendingThenAudio() {
        val heights = formats.filter { it.kind == FormatKind.VIDEO || it.kind == FormatKind.MUXED }.map { it.height }
        assertEquals(heights.sortedByDescending { it }, heights)
        assertEquals(FormatKind.AUDIO, formats.last().kind)
    }

    @Test fun withoutFfmpegOnlySingleFileChoices() {
        val f = parseFormats(RAW, ffmpegAvailable = false)
        assertTrue(f.none { it.kind == FormatKind.VIDEO || it.kind == FormatKind.AUDIO_EXTRACT })
        assertEquals("b", f[0].formatId)
        assertTrue("senza FFmpeg" in f[0].displayName)
        assertEquals(listOf("18"), f.filter { it.kind == FormatKind.MUXED }.map { it.formatId })
        assertTrue(f.any { it.kind == FormatKind.AUDIO && "originale" in it.resolution })
    }

    @Test fun withFfmpegMergeAndConversionOffered() {
        assertTrue(of(FormatKind.VIDEO).isNotEmpty() && of(FormatKind.AUDIO_EXTRACT).isNotEmpty())
    }

    @Test fun labelsShowCodecAndFilesize() {
        val v = of(FormatKind.VIDEO).first { it.formatId.startsWith("398") }
        assertEquals("720p (MP4) · AV1 [Richiede fusione audio]", v.displayName)
        assertTrue(VideoFormat("1", "mp4", "1080p", filesize = 1048576, isAudio = true, isMuxed = true, kind = FormatKind.MUXED).displayName.endsWith("- circa 1.0 MB"))
        assertEquals("Solo Audio (M4A) 129kbps", of(FormatKind.AUDIO)[0].displayName)
    }

    @Test fun ytDlpArguments() {
        assertEquals(listOf("-f", "bv*+ba/b", "-S", "res,vcodec:h264,acodec:aac", "--merge-output-format", "mp4"), ytDlpFormatArgs(FormatKind.AUTO_BEST, BEST_SELECTOR))
        assertEquals(listOf("-f", "bestaudio/best", "--merge-output-format", "mp4", "-x", "--audio-format", "mp3", "--audio-quality", "0"), ytDlpFormatArgs(FormatKind.AUDIO_EXTRACT, "bestaudio/best"))
    }

    @Test fun playlistCarriesItsEntries() {
        val info = buildJsonObject {
            put("_type", "playlist"); put("title", "Mix"); put("extractor_key", "YoutubeTab"); put("playlist_count", 120)
            put("entries", buildJsonArray {
                add(buildJsonObject { put("id", "a"); put("title", "Uno"); put("url", "https://youtu.be/a"); put("duration", 61.0) })
                add(buildJsonObject { put("id", "no-url"); put("title", "Senza link") })
                add(buildJsonObject { put("_type", "playlist"); put("id", "tab"); put("url", "https://example.com/tab") })
            })
        }
        val e = assertFailsWith<PlaylistException> { buildMetadata(info, "https://example.com/pl", true) }
        assertTrue("playlist" in e.message!!)
        assertEquals(listOf(PlaylistEntry("https://youtu.be/a", "a", "Uno", 61)), e.playlist.entries)
        assertEquals(120, e.playlist.total)
        assertEquals("YoutubeTab", e.playlist.extractor)
    }

    @Test fun subtitleLanguagesListManualThenAutomaticWithoutChat() {
        val info = info(RAW).let {
            JsonObject(it + mapOf(
                "subtitles" to buildJsonObject { put("it", JsonObject(emptyMap())); put("eo", JsonObject(emptyMap())) },
                "automatic_captions" to buildJsonObject { put("aa", JsonObject(emptyMap())); put("fr", JsonObject(emptyMap())); put("af", JsonObject(emptyMap())); put("en", JsonObject(emptyMap())); put("it", JsonObject(emptyMap())); put("live_chat", JsonObject(emptyMap())) },
            ))
        }
        // manual codes all kept (even unnamed "eo"); automatic ones: unnamed "aa"/"af" dropped, rest by priority (en before fr)
        assertEquals(listOf("it", "eo", "en", "fr"), buildMetadata(info, "https://example.com/v", true).subtitleLangs)
    }

    @Test fun liveIsRejected() {
        val e = assertFailsWith<AnalyzerException> { buildMetadata(info(RAW, "is_live" to true), "https://example.com/v", true) }
        assertTrue("diretta" in e.message!!)
        assertFailsWith<AnalyzerException> { buildMetadata(info(RAW, "live_status" to "is_upcoming"), "https://example.com/v", true) }
    }

    @Test fun drmOnlyIsRejected() {
        val drm = RAW.map { JsonObject(it + ("has_drm" to JsonPrimitive(true))) }
        val e = assertFailsWith<AnalyzerException> { buildMetadata(info(drm), "https://example.com/v", true) }
        assertTrue("DRM" in e.message!!)
    }

    @Test fun drmFormatsFilteredWhenOthersExist() {
        val mixed = listOf(fmt("18", "mp4", "avc1", "mp4a", 360, 500, drm = true)) + RAW.take(2)
        assertTrue(buildMetadata(info(mixed), "https://example.com/v", true).formats.none { it.formatId == "18" })
    }

    @Test fun hasDrmNullIsNotBlocked() {
        val f = JsonObject(RAW[1] + ("has_drm" to kotlinx.serialization.json.JsonNull))
        assertTrue(buildMetadata(info(listOf(f)), "https://example.com/v", true).formats.any { it.formatId == "140" })
    }

    @Test fun platformFromUrlOrExtractor() {
        assertEquals("YouTube", buildMetadata(info(RAW, "extractor_key" to "Youtube"), "https://www.youtube.com/watch?v=x", true).platform)
        assertEquals("SomeTube", buildMetadata(info(RAW, "extractor_key" to "SomeTube"), "https://example.com/v", true).platform)
    }

    @Test fun parsesRealJsonText() {
        val m = analyzeJson("""{"id":"abc","title":"Ciao","duration":634.69,"has_drm":null,"formats":[{"format_id":"18","ext":"mp4","vcodec":"avc1","acodec":"mp4a","height":360,"filesize":null,"filesize_approx":1000}]}""",
            "https://example.com/v", true)
        assertEquals("abc", m.id); assertEquals(634L, m.durationSeconds); assertEquals("10:34", m.durationFormatted)
        assertEquals(1000L, m.formats.first { it.kind == FormatKind.MUXED }.filesize)
        assertFailsWith<AnalyzerException> { analyzeJson("not json", "https://example.com/v", true) }
        assertFailsWith<AnalyzerException> { analyzeJson("[]", "https://example.com/v", true) }
    }

    @Test
    fun `sizes are estimated from bitrate and duration, video includes audio, auto takes the top entry`() {
        val f = parseFormats(RAW, ffmpegAvailable = true, durationSeconds = 100.0)
        val audio = 129L * 125 * 100
        assertEquals(audio, f.first { it.kind == FormatKind.AUDIO }.filesize)
        assertEquals(500L * 125 * 100, f.first { it.kind == FormatKind.MUXED }.filesize) // no audio added: it already has it
        assertEquals(1500L * 125 * 100 + audio, f.first { it.formatId.startsWith("398") }.filesize)
        assertEquals(1000L * 125 * 100 + audio, f.first { it.kind == FormatKind.AUTO_BEST }.filesize) // H.264 beats the bigger AV1 at the same height
        assertEquals(audio, f.first { it.kind == FormatKind.AUDIO_EXTRACT }.filesize)
        assertTrue(f.first { it.kind == FormatKind.AUTO_BEST }.displayName.contains("- circa "))
    }

    @Test
    fun `without a duration only declared sizes are known`() {
        assertEquals(null, parseFormats(RAW, ffmpegAvailable = true).first { it.kind == FormatKind.AUTO_BEST }.filesize)
    }

    private val IG = """{"id":"r","title":"t","formats":[
        {"format_id":"v1","ext":"mp4","vcodec":"avc1","acodec":"none","height":720,"tbr":900,"protocol":"https","url":"https://cdn.example/v1"},
        {"format_id":"a1","ext":"m4a","vcodec":"none","acodec":"mp4a","tbr":100,"protocol":"https","url":"https://cdn.example/a1"},
        {"format_id":"v2","ext":"mp4","vcodec":"avc1","acodec":"none","height":480,"filesize":5,"protocol":"https","url":"https://cdn.example/v2"},
        {"format_id":"v3","ext":"mp4","vcodec":"avc1","acodec":"none","height":360,"tbr":300,"protocol":"http","url":"http://cdn.example/v3"}]}"""

    @Test fun unsizedLinksPicksOnlyUnsizedHttps() {
        assertEquals(mapOf("v1" to "https://cdn.example/v1", "a1" to "https://cdn.example/a1"), unsizedLinks(IG))
        assertEquals(emptyMap(), unsizedLinks("not json"))
    }

    @Test fun knownSizesFillMissingSizes() {
        fun video(m: VideoMetadata) = m.formats.first { it.formatId.startsWith("v1") }
        assertEquals(null, video(analyzeJson(IG, "https://example.com/v", true)).filesize)
        assertEquals(1_100_000L, video(analyzeJson(IG, "https://example.com/v", true, mapOf("v1" to 1_000_000L, "a1" to 100_000L))).filesize)
    }
}

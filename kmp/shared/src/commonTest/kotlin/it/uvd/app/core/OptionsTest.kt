package it.uvd.app.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OptionsTest {
    private val on = DownloadOptions()
    private fun args(kind: FormatKind, o: DownloadOptions, ext: String = "mp4", id: String = "f") = ytDlpFormatArgs(kind, id, o, ext)

    @Test fun noOptionsKeepsTheBasicArguments() {
        val a = args(FormatKind.MUXED, DownloadOptions.NONE)
        assertEquals(listOf("-f", "f", "--merge-output-format", "mp4"), a)
    }

    @Test fun audioFormatsMapToExtractionArguments() {
        for (f in AudioFormat.entries) {
            val a = args(FormatKind.AUDIO_EXTRACT, DownloadOptions.NONE.copy(audioFormat = f))
            assertEquals(listOf("-x", "--audio-format", f.ext, "--audio-quality", "0"), a.drop(a.indexOf("-x")))
        }
        assertEquals(AudioFormat.MP3, AudioFormat.of(null)); assertEquals(AudioFormat.FLAC, AudioFormat.of("flac"))
    }

    @Test fun coverAndInfoDependOnTheContainer() {
        fun has(kind: FormatKind, ext: String, f: AudioFormat = AudioFormat.MP3) = args(kind, on.copy(audioFormat = f), ext).let { ("--embed-thumbnail" in it) to ("--embed-metadata" in it) }
        assertEquals(true to true, has(FormatKind.AUTO_BEST, "webm")) // merged into mp4
        assertEquals(true to true, has(FormatKind.AUDIO_EXTRACT, "m4a", AudioFormat.MP3))
        assertEquals(true to true, has(FormatKind.AUDIO_EXTRACT, "m4a", AudioFormat.M4A))
        assertEquals(false to true, has(FormatKind.AUDIO_EXTRACT, "m4a", AudioFormat.OPUS))
        assertEquals(false to true, has(FormatKind.AUDIO_EXTRACT, "m4a", AudioFormat.FLAC))
        assertEquals(false to true, has(FormatKind.MUXED, "webm"))
        assertEquals(true to true, has(FormatKind.MUXED, "mkv"))
        assertEquals(false to false, args(FormatKind.AUTO_BEST, on.copy(embedInfo = false)).let { ("--embed-thumbnail" in it) to ("--embed-metadata" in it) })
    }

    @Test fun coverCanBeDroppedAlone() {
        val a = args(FormatKind.AUTO_BEST, on.copy(embedThumbnail = false))
        assertFalse("--embed-thumbnail" in a); assertTrue("--embed-metadata" in a)
    }

    @Test fun videoDropsTheUploadDateAudioKeepsIt() {
        val drop = listOf("--parse-metadata", ":(?P<meta_date>)")
        assertTrue(args(FormatKind.AUTO_BEST, on).windowed(2).contains(drop))
        assertFalse(args(FormatKind.AUDIO_EXTRACT, on, "m4a").windowed(2).contains(drop))
    }

    @Test fun subtitlesOnlyForVideoContainers() {
        val o = on.copy(subLang = "it")
        val expected = listOf("--embed-subs", "--write-auto-subs", "--sub-langs", "it", "--convert-subs", "srt")
        for ((kind, ext) in listOf(FormatKind.AUTO_BEST to "mp4", FormatKind.VIDEO to "mp4", FormatKind.MUXED to "webm", FormatKind.MUXED to "mkv", FormatKind.MUXED to "mp4")) {
            assertTrue(args(kind, o, ext).windowed(expected.size).contains(expected), "$kind $ext")
        }
        assertFalse("--embed-subs" in args(FormatKind.AUDIO_EXTRACT, o))
        assertFalse("--embed-subs" in args(FormatKind.AUDIO, o, "m4a"))
        assertFalse("--embed-subs" in args(FormatKind.MUXED, o, "flv"))
        assertFalse("--embed-subs" in args(FormatKind.MUXED, on))
    }

    @Test fun sectionAndSpeedLimit() {
        val a = args(FormatKind.AUTO_BEST, DownloadOptions.NONE.copy(startSec = 10, endSec = 20, limitMBps = 5))
        assertEquals(listOf("--download-sections", "*10-20", "--force-keyframes-at-cuts", "-r", "5M"), a.takeLast(5))
        assertEquals("*90-inf", args(FormatKind.MUXED, DownloadOptions.NONE.copy(startSec = 90)).let { it[it.indexOf("--download-sections") + 1] })
        assertEquals("*0-30", args(FormatKind.MUXED, DownloadOptions.NONE.copy(endSec = 30)).let { it[it.indexOf("--download-sections") + 1] })
        assertFalse("-r" in args(FormatKind.MUXED, on))
    }

    @Test fun withoutFfmpegNothingIsEmbeddedOrCut() {
        val a = args(FormatKind.AUTO_BEST, on.copy(subLang = "it", startSec = 1, endSec = 2, limitMBps = 2).withoutFfmpeg())
        assertEquals(listOf("-f", "f", "-S", MP4_FORMAT_SORT, "--merge-output-format", "mp4", "-r", "2M"), a)
    }

    @Test fun outputExtensionFollowsKindAndOptions() {
        assertEquals("mp4", outputExt(FormatKind.AUTO_BEST, "webm", on))
        assertEquals("opus", outputExt(FormatKind.AUDIO_EXTRACT, "x", on.copy(audioFormat = AudioFormat.OPUS)))
        assertEquals("webm", outputExt(FormatKind.MUXED, "webm", on))
    }

    @Test fun clockParsing() {
        assertEquals(90L, parseClock("1:30")); assertEquals(3723L, parseClock("1:02:03")); assertEquals(45L, parseClock(" 45 "))
        for (bad in listOf("", "a", "1:", ":30", "1:2:3:4", "-5", "1.5", "1:3x")) assertNull(parseClock(bad), bad)
    }

    @Test fun sectionValidation() {
        assertEquals(SectionCheck(), checkSection("", "  ", 100))
        assertEquals(SectionCheck(10, 20), checkSection("0:10", "0:20", 100))
        assertEquals(SectionCheck(0, 30), checkSection("", "30", 100))
        assertEquals(SectionCheck(90, null), checkSection("1:30", "", 100))
        assertEquals(MSG_BAD_CLOCK, checkSection("x", "", 100).error)
        assertEquals(MSG_BAD_CLOCK, checkSection("", "9:", 100).error)
        assertEquals(MSG_RANGE_ORDER, checkSection("20", "10", 100).error)
        assertEquals(MSG_RANGE_ORDER, checkSection("10", "10", 100).error)
        assertTrue(checkSection("2:00", "", 100).error!!.contains("inizio"))
        assertTrue(checkSection("10", "2:00", 100).error!!.contains("fine"))
        assertNull(checkSection("10", "2:00", null).error) // unknown duration: yt-dlp decides
        assertNull(checkSection("10", "100", 100).error)
    }

    @Test fun subtitleLanguagePicksPreferenceThenItalianThenEnglish() {
        assertNull(resolveSubLang(null, listOf("it")))
        assertEquals("fr", resolveSubLang("fr", listOf("it", "fr")))
        assertEquals("it", resolveSubLang("fr", listOf("en", "it")))
        assertEquals("en", resolveSubLang("de", listOf("en", "fr")))
        assertNull(resolveSubLang("de", listOf("fr")))
        assertEquals("bv*[height<=720]+ba/b[height<=720]", heightSelector(720))
    }

    @Test
    fun `download size estimate scales with the section and depends on the audio format`() {
        val video = VideoFormat("f", "mp4", filesize = 1000, kind = FormatKind.MUXED)
        assertEquals(1000L, estimateDownloadBytes(video, 100, on))
        assertEquals(500L, estimateDownloadBytes(video, 100, on.copy(startSec = 0, endSec = 50)))
        assertEquals(250L, estimateDownloadBytes(video, 100, on.copy(startSec = 75))) // open end = to the end
        assertEquals(500L, estimateDownloadBytes(video, 100, on.copy(startSec = 50, endSec = 500))) // end clamped to the duration
        assertNull(estimateDownloadBytes(VideoFormat("f", "mp4"), 100, on))
        val extract = VideoFormat("bestaudio/best", "mp3", filesize = 5000, kind = FormatKind.AUDIO_EXTRACT)
        assertEquals(190L * 125 * 100, estimateDownloadBytes(extract, 100, on))
        assertEquals(1000L * 125 * 100, estimateDownloadBytes(extract, 100, on.copy(audioFormat = AudioFormat.FLAC)))
        assertEquals(5000L, estimateDownloadBytes(extract, 100, on.copy(audioFormat = AudioFormat.M4A)))
    }
}

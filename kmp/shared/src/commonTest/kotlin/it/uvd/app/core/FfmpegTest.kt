package it.uvd.app.core

import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

private fun List<String>.after(flag: String) = this[indexOf(flag) + 1]

class FfmpegTest {
    @Test fun lossyAudioUsesChosenBitrate() {
        for (f in listOf("mp3", "aac", "m4a", "ogg", "opus")) {
            val a = buildFfmpegArgs(f, "256k")
            assertEquals("256k", a.after("-b:a")); assertContains(a, "-vn")
        }
    }

    @Test fun losslessAudioHasNoBitrate() = listOf("wav", "flac").forEach { assertFalse("-b:a" in buildFfmpegArgs(it, "256k")) }

    @Test fun webmQualityAndBitrate() {
        val high = buildFfmpegArgs("webm", "128k", "high"); val low = buildFfmpegArgs("webm", "128k", "low")
        assertTrue(high.after("-crf").toInt() < low.after("-crf").toInt())
        assertEquals("128k", high.after("-b:a"))
    }

    @Test fun h264ContainersUseQualityCrf() {
        for (f in listOf("mp4", "mkv", "mov")) {
            assertEquals("18", buildFfmpegArgs(f, "192k", "high").after("-crf"))
            assertEquals("28", buildFfmpegArgs(f, "192k", "low").after("-crf"))
        }
    }

    @Test fun mp4FaststartAndGifNoAudio() {
        assertContains(buildFfmpegArgs("mp4"), "+faststart")
        val gif = buildFfmpegArgs(".GIF"); assertContains(gif, "-an"); assertContains(gif, "-vf")
    }

    @Test fun removeAudioDropsTheAudioOfVideoFormatsOnly() {
        listOf("mp4", "mkv", "mov", "webm", "avi", "gif").forEach {
            val a = buildFfmpegArgs(it, "192k", "medium", removeAudio = true)
            assertContains(a, "-an"); assertFalse("-c:a" in a || "-b:a" in a, it)
        }
        assertContains(buildFfmpegArgs("mp3", removeAudio = true), "libmp3lame")
        assertFalse("-an" in buildFfmpegArgs("mp4"))
    }

    private fun af(format: String, bitrate: String, removeAudio: Boolean = false) =
        buildFfmpegArgs(format, bitrate, removeAudio = removeAudio).let { a -> if ("-af" in a) a.after("-af") else null }

    @Test fun opusGetsALayoutItAcceptsAndMonoBecomesStereoAbove256k() {
        for (f in listOf("opus", "webm")) {
            assertEquals("aformat=channel_layouts=7.1|5.1|stereo|mono", af(f, "256k"), f)
            assertEquals("aformat=channel_layouts=7.1|5.1|stereo", af(f, "320k"), f)
        }
    }

    @Test fun vorbisGetsAcceptedRatesAndLayouts() {
        assertEquals("aformat=sample_rates=44100|48000:channel_layouts=5.1|5.1(side)|stereo|mono", af("ogg", "192k"))
        assertEquals("aformat=sample_rates=44100|48000:channel_layouts=7.1|5.1|5.1(side)|stereo", af("ogg", "256k"))
    }

    @Test fun noAudioFilterWhereNotNeeded() {
        assertNull(af("webm", "320k", removeAudio = true))
        listOf("mp3", "aac", "m4a", "wav", "flac", "mp4", "mkv", "mov", "avi", "gif").forEach { assertNull(af(it, "320k"), it) }
    }

    @Test fun everyOfferedFormatBuilds() = (AUDIO_FORMATS + VIDEO_FORMATS).forEach { assertTrue(buildFfmpegArgs(it).isNotEmpty()) }

    @Test fun ytDlpProgressLines() {
        assertEquals(DownloadProgress(0.0, "184.28KiB/s", "00:24"), parseYtDlpProgress("  0.0%| 184.28KiB/s|00:24"))
        assertEquals(DownloadProgress(100.0, "3.27MiB/s", null), parseYtDlpProgress("100.0%|3.27MiB/s|NA"))
        assertEquals(DownloadProgress(5.0, null, null), parseYtDlpProgress("5.0%|Unknown B/s|NA"))
        assertNull(parseYtDlpProgress("C:\\Users\\x\\Big Buck Bunny [aqz].mp4"))
    }

    @Test fun ffmpegProgress() {
        assertEquals(FfmpegProgressLine.OutTime(32941474), parseFfmpegProgress("out_time_us=32941474"))
        assertEquals(FfmpegProgressLine.OutTime(5), parseFfmpegProgress("out_time_ms=5"))
        assertNull(parseFfmpegProgress("out_time_us=N/A"))
        assertEquals(FfmpegProgressLine.End, parseFfmpegProgress("progress=end"))
        assertNull(parseFfmpegProgress("progress=continue")); assertNull(parseFfmpegProgress("speed=65.4x"))
        assertEquals(50.0, ffmpegPercent(5_000_000, 10.0))
        assertEquals(100.0, ffmpegPercent(99_000_000, 10.0))
        assertNull(ffmpegPercent(1, null))
    }
}

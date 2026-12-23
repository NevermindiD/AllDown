package it.uvd.app.ui.convert

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ConvertEstimateTest {
    private val info = MediaInfo(sizeBytes = 100_000_000, durationSeconds = 200.0, width = 1280, height = 720, hasVideo = true, hasAudio = true)

    @Test
    fun `audio estimate is bitrate times duration`() {
        assertEquals(192L * 125 * 200, estimateConvertBytes(info, ConvMode.Audio, "mp3", "192k", "medium"))
        assertEquals(320L * 125 * 200, estimateConvertBytes(info, ConvMode.Audio, "m4a", "320k", "medium"))
        assertEquals(1000L * 125 * 200, estimateConvertBytes(info, ConvMode.Audio, "flac", "192k", "medium"))
        assertEquals(1411L * 125 * 200, estimateConvertBytes(info, ConvMode.Audio, "wav", "192k", "medium"))
        assertNull(estimateConvertBytes(info.copy(durationSeconds = null), ConvMode.Audio, "mp3", "192k", "medium"))
    }

    private fun near(expected: Double, actual: Long?) = assertTrue(actual != null && kotlin.math.abs(expected - actual) < 1000, "expected ~$expected, got $actual")

    @Test
    fun `video estimate follows resolution and quality, capped by the source`() {
        // 1280x720 at 30 fps: high 0.12, medium 0.08, low 0.05 bits per pixel, plus the chosen audio (192 kb/s), for 200 s
        near((1280 * 720 * 30 * 0.12 / 1000 + 192) * 125 * 200, estimateConvertBytes(info, ConvMode.Video, "mp4", "192k", "high"))
        near((1280 * 720 * 30 * 0.08 / 1000 + 192) * 125 * 200, estimateConvertBytes(info, ConvMode.Video, "mkv", "192k", "medium"))
        near((1280 * 720 * 30 * 0.05 / 1000 + 192) * 125 * 200, estimateConvertBytes(info, ConvMode.Video, "webm", "192k", "low"))
        // a lean 360p source (25.5 MB, 596 s; phone test gave 25.9 MB) keeps its own video bitrate even at "low"
        val lean = MediaInfo(25_500_000, 596.0, 640, 360, hasVideo = true, hasAudio = true)
        near((25_500_000 * 8 / 1000.0 / 596 - 128 + 192) * 125 * 596, estimateConvertBytes(lean, ConvMode.Video, "mp4", "192k", "low"))
    }

    @Test
    fun `removing the audio makes the video estimate smaller`() {
        val with = estimateConvertBytes(info, ConvMode.Video, "mp4", "192k", "high")!!
        near(with - 192.0 * 125 * 200, estimateConvertBytes(info, ConvMode.Video, "mp4", "192k", "high", removeAudio = true))
        assertEquals(estimateConvertBytes(info.copy(hasAudio = false), ConvMode.Video, "mp4", "192k", "high", true),
            estimateConvertBytes(info.copy(hasAudio = false), ConvMode.Video, "mp4", "192k", "high", false))
        assertEquals(100_000_000L, estimateConvertBytes(info.copy(durationSeconds = null), ConvMode.Video, "mp4", "192k", "high", true))
    }

    @Test
    fun `gif estimate follows the source size, capped by frames times pixels`() {
        // 1280x720 -> 480x270, 200 s at 10 fps: source bytes x 2.7 x pixel ratio, under the 0.32 byte/pixel/frame ceiling
        near(100_000_000.0 * 2.7 * 480 * 270 / (1280 * 720), estimateConvertBytes(info, ConvMode.Video, "gif", "192k", "low"))
        near(200.0 * 10 * 480 * 270 * 0.32, estimateConvertBytes(info.copy(sizeBytes = 1_000_000_000), ConvMode.Video, "gif", "192k", "low"))
        near(200.0 * 10 * 480 * 270 * 0.08, estimateConvertBytes(info.copy(sizeBytes = 0), ConvMode.Video, "gif", "192k", "low"))
        assertNull(estimateConvertBytes(info.copy(durationSeconds = null), ConvMode.Video, "gif", "192k", "low"))
        // a measured rate wins over the formula
        assertEquals(500_000L * 200, estimateConvertBytes(info.copy(gifBytesPerSecond = 500_000.0), ConvMode.Video, "gif", "", ""))
        assertNull(estimateConvertBytes(info.copy(durationSeconds = null, gifBytesPerSecond = 5.0), ConvMode.Video, "gif", "", ""))
        // a source narrower than the GIF is not enlarged: 320x240 keeps its pixels (ratio 1)
        near(250_000.0 * 2.7, estimateConvertBytes(MediaInfo(250_000, 19.0, 320, 240, false, false), ConvMode.Video, "gif", "", ""))
        // real GIFs made on the PC (1280x720, 15 s, new filter): estimate within 40%
        fun within(real: Long, bytes: Long) {
            val est = estimateConvertBytes(MediaInfo(bytes, 15.0, 1280, 720, true, false), ConvMode.Video, "gif", "", "")
            assertTrue(est != null && est in (real * 0.6).toLong()..(real * 1.4).toLong(), "real $real, estimate $est")
        }
        within(1_660_977, 5_861_645) // test pattern
        within(6_130_031, 10_497_052) // busy colourful
        within(9_426, 26_472) // flat cartoon
    }
}

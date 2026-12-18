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
        assertNull(estimateConvertBytes(info, ConvMode.Video, "gif", "192k", "low"))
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
}

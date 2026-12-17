package it.uvd.app.ui.convert

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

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

    @Test
    fun `video estimate is a share of the source size`() {
        assertEquals(100_000_000L, estimateConvertBytes(info, ConvMode.Video, "mp4", "192k", "high"))
        assertEquals(60_000_000L, estimateConvertBytes(info, ConvMode.Video, "mkv", "192k", "medium"))
        assertEquals(35_000_000L, estimateConvertBytes(info, ConvMode.Video, "webm", "192k", "low"))
        assertNull(estimateConvertBytes(info, ConvMode.Video, "gif", "192k", "low"))
    }
}

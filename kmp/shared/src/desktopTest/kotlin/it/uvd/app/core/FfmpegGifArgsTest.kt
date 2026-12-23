package it.uvd.app.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class FfmpegGifArgsTest {
    @Test
    fun `gif uses one pass with its own palette and no audio`() {
        val args = buildFfmpegArgs("gif")
        assertEquals("-an", args[0])
        assertEquals("-vf", args[1])
        val vf = args[2]
        assertTrue(vf.startsWith("fps=$GIF_FPS,scale='min($GIF_WIDTH,iw)':-2:flags=lanczos,split[a][b];"), vf)
        assertTrue("palettegen=max_colors=128:stats_mode=diff[p]" in vf && "[b][p]paletteuse=dither=bayer" in vf, vf)
        assertEquals(args, buildFfmpegArgs(".GIF", removeAudio = true))
    }
}

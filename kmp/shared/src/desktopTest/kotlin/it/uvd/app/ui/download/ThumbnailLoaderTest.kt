package it.uvd.app.ui.download

import kotlinx.coroutines.runBlocking
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class ThumbnailLoaderTest {
    private fun png(w: Int, h: Int) = ByteArrayOutputStream().also { ImageIO.write(BufferedImage(w, h, BufferedImage.TYPE_BYTE_GRAY), "png", it) }.toByteArray()

    @Test fun normalPictureLoads() = runBlocking {
        assertNotNull(ThumbnailLoader { png(64, 36) }.load("https://example.com/t.png")); Unit
    }

    @Test fun hugeDeclaredDimensionsAreRefusedBeforeDecoding() = runBlocking {
        // a flat grey PNG compresses to a few KB although it claims 5000 x 5000 pixels
        assertNull(ThumbnailLoader { png(5000, 5000) }.load("https://example.com/bomb.png"))
        assertNull(ThumbnailLoader { png(100, 4097) }.load("https://example.com/tall.png"))
    }

    @Test fun loopbackAndPrivateHostsAreNeverFetched() = runBlocking {
        var fetched = 0
        val loader = ThumbnailLoader { fetched++; png(8, 8) }
        assertNull(loader.load("http://127.0.0.1/t.png"))
        assertNull(loader.load("http://localhost/t.png"))
        assertNull(loader.load("http://192.168.1.5/t.png"))
        assertNull(loader.load("file:///etc/passwd"))
        assertEquals(0, fetched)
    }

    @OptIn(kotlin.io.encoding.ExperimentalEncodingApi::class)
    @Test fun webpLoads() = runBlocking {
        val webp = kotlin.io.encoding.Base64.decode("UklGRiIAAABXRUJQVlA4IBYAAAAwAQCdASoBAAEADsD+JaQAA3AAAAAA")
        assertEquals(1, assertNotNull(ThumbnailLoader { webp }.load("https://example.com/t.webp")).width)
    }

    @Test fun undecodableBytesGiveNoPicture() = runBlocking { assertNull(ThumbnailLoader { byteArrayOf(1, 2, 3) }.load("https://example.com/x.avif")) }
}

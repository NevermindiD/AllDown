package it.uvd.app.ui.download

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import it.uvd.app.core.validateUrl
import java.awt.image.BufferedImage
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.util.logging.Logger
import javax.imageio.ImageIO

/** Downloads a preview picture (http/https only, 10 s, 5 MB), decodes it off the UI thread and keeps the last few. Null on any failure. */
class ThumbnailLoader(private val fetch: (String) -> ByteArray? = ::httpFetch) {
    private val log = Logger.getLogger("Thumbnail")
    private val cache = object : LinkedHashMap<String, ImageBitmap>(16, 0.75f, true) {
        override fun removeEldestEntry(e: MutableMap.MutableEntry<String, ImageBitmap>) = size > 20
    }

    suspend fun load(url: String): ImageBitmap? {
        synchronized(cache) { cache[url] }?.let { return it }
        return withContext(Dispatchers.IO) {
            try {
                validateUrl(url) // no loopback / private hosts, http(s) only
                val bytes = fetch(url) ?: return@withContext null
                val img = decode(bytes) ?: return@withContext null
                img.toComposeImageBitmap().also { synchronized(cache) { cache[url] = it } }
            } catch (e: OutOfMemoryError) {
                log.warning("thumbnail too big to decode")
                null
            } catch (e: Exception) {
                log.warning("thumbnail not loaded: ${e::class.simpleName}")
                null
            }
        }
    }

    /** Reads the declared size first: a small file can claim a huge picture (decompression bomb). */
    private fun decode(bytes: ByteArray): BufferedImage? = ImageIO.createImageInputStream(bytes.inputStream()).use { iis ->
        val reader = ImageIO.getImageReaders(iis).asSequence().firstOrNull() ?: return null
        try {
            reader.input = iis
            if (reader.getWidth(0) > MAX_SIDE || reader.getHeight(0) > MAX_SIDE) { log.warning("thumbnail refused: dimensions too large"); return null }
            reader.read(0)
        } finally { reader.dispose() }
    }

    companion object {
        private const val MAX_SIDE = 4096
        private const val MAX_BYTES = 5 * 1024 * 1024
        private val client by lazy { HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).followRedirects(HttpClient.Redirect.NORMAL).build() }

        fun httpFetch(url: String): ByteArray? {
            val uri = URI(url)
            if (uri.scheme?.lowercase() !in setOf("http", "https")) return null
            val res = client.send(HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(10)).GET().build(), HttpResponse.BodyHandlers.ofInputStream())
            if (res.statusCode() != 200) return null
            return res.body().use { it.readNBytes(MAX_BYTES + 1) }.takeIf { it.size <= MAX_BYTES }
        }
    }
}

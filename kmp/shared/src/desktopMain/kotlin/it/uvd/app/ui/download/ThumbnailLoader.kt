package it.uvd.app.ui.download

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.skia.Codec
import org.jetbrains.skia.Data
import org.jetbrains.skia.Image
import it.uvd.app.core.validateUrl
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.util.logging.Logger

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
                img.also { synchronized(cache) { cache[url] = it } }
            } catch (e: OutOfMemoryError) {
                log.warning("thumbnail too big to decode")
                null
            } catch (e: Exception) {
                log.warning("thumbnail not loaded: ${e::class.simpleName}")
                null
            }
        }
    }

    /** Skia (ImageIO cannot read WebP); the declared size is checked first: a small file can claim a huge picture. */
    private fun decode(bytes: ByteArray): ImageBitmap? = try {
        val size = Codec.makeFromData(Data.makeFromBytes(bytes))
        if (size.width > MAX_SIDE || size.height > MAX_SIDE) { log.warning("thumbnail refused: dimensions too large"); null }
        else Image.makeFromEncoded(bytes).toComposeImageBitmap()
    } catch (e: RuntimeException) {
        log.warning("thumbnail cannot be decoded: ${e::class.simpleName}")
        null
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

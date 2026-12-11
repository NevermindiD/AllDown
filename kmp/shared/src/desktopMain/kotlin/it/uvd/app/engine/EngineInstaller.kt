package it.uvd.app.engine

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.channels.trySendBlocking
import kotlinx.coroutines.flow.flowOn
import java.io.IOException
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import java.nio.file.attribute.PosixFilePermissions
import java.security.MessageDigest
import java.util.zip.ZipInputStream

/** Network access of the installer; replaced by a fake in tests. */
interface HttpFetcher {
    /** Body as text, or null when the server answers 404. */
    fun text(url: String): String?

    /** Downloads [url] into [dest], continuing a partial [dest] when the server allows it. */
    fun file(url: String, dest: Path, onProgress: (done: Long, total: Long?) -> Unit)
}

class JdkHttpFetcher : HttpFetcher {
    private val client = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.ALWAYS).build()
    private fun req(url: String) = HttpRequest.newBuilder(URI.create(url)).header("User-Agent", "UniversalVideoDownloader")

    override fun text(url: String): String? {
        val r = client.send(req(url).build(), HttpResponse.BodyHandlers.ofString())
        if (r.statusCode() == 404) return null
        if (r.statusCode() !in 200..299) throw IOException("HTTP ${r.statusCode()}")
        return r.body()
    }

    override fun file(url: String, dest: Path, onProgress: (Long, Long?) -> Unit) {
        val have = if (Files.exists(dest)) Files.size(dest) else 0L
        val rb = req(url)
        if (have > 0) rb.header("Range", "bytes=$have-")
        val r = client.send(rb.build(), HttpResponse.BodyHandlers.ofInputStream())
        val resumed = r.statusCode() == 206
        if (r.statusCode() == 416) { Files.deleteIfExists(dest); return file(url, dest, onProgress) } // stale partial
        if (r.statusCode() !in 200..299) throw IOException("HTTP ${r.statusCode()}")
        val start = if (resumed) have else 0L
        val total = r.headers().firstValueAsLong("Content-Length").let { if (it.isPresent) it.asLong + start else null }
        val opts = if (resumed) arrayOf(StandardOpenOption.APPEND) else arrayOf(StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE)
        var done = start
        r.body().use { ins -> Files.newOutputStream(dest, *opts).use { out ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = ins.read(buf); if (n < 0) break
                out.write(buf, 0, n); done += n; onProgress(done, total)
            }
        } }
    }
}

enum class Component(val label: String) { YT_DLP("yt-dlp"), FFMPEG("FFmpeg"), DENO("Deno (per YouTube)") }

sealed interface InstallEvent {
    data class Progress(val component: Component, val done: Long, val total: Long?) : InstallEvent
    data class Verifying(val component: Component) : InstallEvent
    data class Installed(val component: Component) : InstallEvent
    data class Failed(val component: Component, val message: String) : InstallEvent
}

class ChecksumException(message: String) : IOException(message)

/** First hash in a SUMS file for [name], or the only hash of a one-line `.sha256` file. */
internal fun parseChecksum(text: String, name: String): String? {
    val rows = text.lines().map { it.trim().split(Regex("\\s+")) }.filter { it.first().isNotEmpty() }
    rows.firstOrNull { it.size >= 2 && it.last().trimStart('*') == name }?.let { return it.first().lowercase() }
    return rows.singleOrNull()?.takeIf { it.size == 1 }?.first()?.lowercase()
}

internal fun sha256(path: Path): String {
    val md = MessageDigest.getInstance("SHA-256")
    Files.newInputStream(path).use { ins -> val buf = ByteArray(64 * 1024); while (true) { val n = ins.read(buf); if (n < 0) break; md.update(buf, 0, n) } }
    return md.digest().joinToString("") { "%02x".format(it) }
}

/** Downloads the official binaries that are missing; never overwrites a working one. */
class EngineInstaller(
    private val files: EngineFiles,
    private val http: HttpFetcher = JdkHttpFetcher(),
    private val arch: String = System.getProperty("os.arch").lowercase(),
) {
    private class Source(val url: String, val checksumUrl: String?, val checksumRequired: Boolean, val name: String)

    private val log = java.util.logging.Logger.getLogger("EngineInstaller")
    private val arm = "aarch64" in arch || "arm64" in arch
    private val gh = "https://github.com"

    fun missing(): List<Component> = buildList {
        if (!Files.exists(files.ytDlp)) add(Component.YT_DLP)
        if (!Files.exists(files.ffmpeg)) add(Component.FFMPEG)
        if (!Files.exists(files.deno)) add(Component.DENO)
    }

    private fun source(c: Component): Source = when (c) {
        Component.YT_DLP -> {
            val n = files.ytDlp.fileName.toString().let { if (files.os == Os.LINUX && arm) "yt-dlp_linux_aarch64" else it }
            Source("$gh/yt-dlp/yt-dlp/releases/latest/download/$n", "$gh/yt-dlp/yt-dlp/releases/latest/download/SHA2-256SUMS", true, n)
        }
        // BtbN on GitHub for both: gyan.dev served Windows at ~180 KB/s (10+ minutes on first start), GitHub ~12 MB/s
        Component.FFMPEG -> {
            val n = when (files.os) {
                Os.WINDOWS -> "ffmpeg-master-latest-${if (arm) "winarm64" else "win64"}-gpl.zip"
                Os.LINUX -> "ffmpeg-master-latest-${if (arm) "linuxarm64" else "linux64"}-gpl.tar.xz"
                Os.MACOS -> throw IOException("Su macOS FFmpeg non si installa da solo: installalo con Homebrew.")
            }
            Source("$gh/BtbN/FFmpeg-Builds/releases/download/latest/$n", "$gh/BtbN/FFmpeg-Builds/releases/download/latest/checksums.sha256", true, n)
        }
        Component.DENO -> {
            val triple = when (files.os) {
                Os.WINDOWS -> "x86_64-pc-windows-msvc"
                Os.LINUX -> if (arm) "aarch64-unknown-linux-gnu" else "x86_64-unknown-linux-gnu"
                Os.MACOS -> if (arm) "aarch64-apple-darwin" else "x86_64-apple-darwin"
            }
            val n = "deno-$triple.zip"
            Source("$gh/denoland/deno/releases/latest/download/$n", "$gh/denoland/deno/releases/latest/download/$n.sha256sum", false, n)
        }
    }

    /** Installs every missing component in turn; a failure is reported and the next component is still tried. */
    fun install(components: List<Component> = missing()): Flow<InstallEvent> = channelFlow {
        Files.createDirectories(files.dir)
        for (c in components) {
            try {
                val src = source(c)
                val tmp = files.dir.resolve("${src.name}.download") // kept after a network error so a retry resumes
                var sent = -1L
                http.file(src.url, tmp) { d, t ->
                    if (sent < 0 || d - sent >= 512 * 1024 || d == t) { sent = d; trySendBlocking(InstallEvent.Progress(c, d, t)) }
                }
                send(InstallEvent.Verifying(c))
                verify(src, tmp)
                place(c, tmp)
                Files.deleteIfExists(tmp)
                send(InstallEvent.Installed(c))
            } catch (e: ChecksumException) {
                send(InstallEvent.Failed(c, e.message ?: "Controllo di integrità fallito"))
            } catch (e: IOException) {
                send(InstallEvent.Failed(c, "${c.label}: ${e.message}"))
            }
        }
    }.flowOn(Dispatchers.IO)

    private fun verify(src: Source, file: Path) {
        val text = src.checksumUrl?.let { http.text(it) }
        val expected = text?.let { parseChecksum(it, src.name) }
        if (expected == null) {
            if (!src.checksumRequired) log.warning("${src.name}: no checksum published, installed without verification")
            if (src.checksumRequired) { Files.deleteIfExists(file); throw ChecksumException("${src.name}: checksum ufficiale non trovato, file non installato.") }
            return
        }
        if (sha256(file) != expected) {
            Files.deleteIfExists(file)
            throw ChecksumException("${src.name}: il file scaricato non corrisponde al checksum ufficiale, non installato.")
        }
    }

    private fun place(c: Component, downloaded: Path) {
        when (c) {
            Component.YT_DLP -> moveInto(downloaded, files.ytDlp)
            Component.FFMPEG -> if (files.os == Os.WINDOWS) extractZip(downloaded, mapOf("ffmpeg.exe" to files.ffmpeg, "ffprobe.exe" to files.ffprobe))
                                else extractTar(downloaded)
            Component.DENO -> extractZip(downloaded, mapOf(files.deno.fileName.toString() to files.deno))
        }
    }

    private fun moveInto(from: Path, to: Path) {
        val staged = to.resolveSibling(to.fileName.toString() + ".new")
        Files.copy(from, staged, StandardCopyOption.REPLACE_EXISTING)
        makeExecutable(staged)
        Files.move(staged, to, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
    }

    private fun makeExecutable(p: Path) {
        if (files.os != Os.WINDOWS) Files.setPosixFilePermissions(p, PosixFilePermissions.fromString("rwxr-xr-x"))
    }

    /** Takes only the wanted entries by file name (never by archive path, so nothing can escape the engine folder). */
    private fun extractZip(zip: Path, wanted: Map<String, Path>) {
        val found = mutableSetOf<String>()
        ZipInputStream(Files.newInputStream(zip)).use { zin ->
            while (true) {
                val e = zin.nextEntry ?: break
                val target = wanted[e.name.substringAfterLast('/')]
                if (e.isDirectory || target == null) continue
                val staged = target.resolveSibling(target.fileName.toString() + ".new")
                Files.copy(zin, staged, StandardCopyOption.REPLACE_EXISTING)
                makeExecutable(staged)
                Files.move(staged, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
                found += e.name.substringAfterLast('/')
            }
        }
        if (found.size != wanted.size) throw IOException("Archivio incompleto: mancano ${(wanted.keys - found).joinToString()}")
    }

    // shortcut: relies on the system `tar` with xz support (Linux/macOS); upgrade if a platform lacks it.
    private fun extractTar(archive: Path) {
        val tmp = Files.createTempDirectory(files.dir, "untar")
        try {
            val p = ProcessBuilder("tar", "-xJf", archive.toString(), "-C", tmp.toString()).redirectErrorStream(true).start()
            val out = p.inputStream.readBytes().decodeToString()
            if (p.waitFor() != 0) throw IOException("tar: ${out.trim().takeLast(200)}")
            Files.walk(tmp).use { w ->
                val bins = w.filter { Files.isRegularFile(it) && it.parent.fileName.toString() == "bin" }.toList()
                for ((n, dest) in mapOf("ffmpeg" to files.ffmpeg, "ffprobe" to files.ffprobe)) {
                    val src = bins.firstOrNull { it.fileName.toString() == n } ?: throw IOException("Archivio incompleto: manca $n")
                    moveInto(src, dest)
                }
            }
        } finally {
            tmp.toFile().deleteRecursively()
        }
    }
}

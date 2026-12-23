package it.uvd.app

import android.content.Context
import android.util.Log
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLException
import com.yausername.youtubedl_android.YoutubeDLRequest
import it.uvd.app.core.AnalyzerException
import it.uvd.app.core.MAX_PLAYLIST_SHOWN
import it.uvd.app.core.PlaylistEntry
import it.uvd.app.core.PlaylistException
import it.uvd.app.core.UserError
import it.uvd.app.core.analyzeJson
import it.uvd.app.core.failureReason
import it.uvd.app.core.noAnalysisJson
import it.uvd.app.core.fileSafeId
import it.uvd.app.core.isPartialDownload
import it.uvd.app.core.isSideFile
import it.uvd.app.core.parsePlaylistPage
import it.uvd.app.core.redactText
import it.uvd.app.core.sanitizeFileName
import it.uvd.app.core.titleBudget
import it.uvd.app.core.translateError
import it.uvd.app.core.unsizedLinks
import it.uvd.app.core.ytDlpFormatArgs
import it.uvd.app.engine.AnalysisResult
import it.uvd.app.engine.AuthOptions
import it.uvd.app.engine.DownloadEvent
import it.uvd.app.engine.DownloadLines
import it.uvd.app.engine.DownloadRequest
import it.uvd.app.engine.EngineException
import it.uvd.app.engine.UpdateResult
import it.uvd.app.engine.VideoEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/** [VideoEngine] on youtubedl-android (yt-dlp inside the app). Downloads land in app storage; the host publishes them. */
class AndroidVideoEngine(private val ctx: Context) : VideoEngine {
    private val yt get() = YoutubeDL.getInstance()
    private val cancelled = ConcurrentHashMap.newKeySet<Int>()
    private val seq = AtomicInteger()

    private fun commonArgs(auth: AuthOptions?): List<String> = buildList {
        add("--ignore-config"); add("--no-playlist"); add("--color"); add("never")
        if (auth is AuthOptions.CookiesFile) { add("--cookies"); add(auth.path) } // browsers cannot be read on Android
    }

    private fun request(args: List<String>) = YoutubeDLRequest(emptyList<String>()).addCommands(args)

    /** Runs yt-dlp and returns its stdout; cancelling the coroutine stops the process. */
    private suspend fun capture(args: List<String>, onLine: (String) -> Unit = {}, processId: String = "q${seq.incrementAndGet()}"): com.yausername.youtubedl_android.YoutubeDLResponse =
        try {
            runInterruptible(Dispatchers.IO) { yt.execute(request(args), processId) { _, _, line -> onLine(line) } }
        } catch (e: CancellationException) {
            yt.destroyProcessById(processId)
            throw e
        }

    private fun failure(e: Exception) = translateError((e.message ?: "").ifBlank { e.toString() })

    override suspend fun analyze(url: String, auth: AuthOptions?): AnalysisResult {
        Log.i("UVD", "analyze ${redactText(url)}")
        val r = try {
            capture(listOf("-J", "--flat-playlist", "--playlist-items", "1-$MAX_PLAYLIST_SHOWN") + commonArgs(auth) + url)
        } catch (e: YoutubeDLException) { Log.w("UVD", "analyze failed: ${failureReason(e.message ?: "")}"); throw EngineException(failure(e)) }
        // no JSON but a warning on stderr (e.g. "Extractor telegram:embed returned nothing"): let the warning explain it
        if (noAnalysisJson(r.out) && r.err.isNotBlank()) { Log.w("UVD", "analyze failed: ${failureReason(r.err)}"); throw EngineException(translateError(r.err)) }
        val meta = try {
            analyzeJson(r.out, url, ffmpegAvailable = true, knownSizes = headSizes(unsizedLinks(r.out)))
        } catch (e: PlaylistException) {
            throw EngineException(UserError(e.message ?: "", ""), e.playlist)
        } catch (e: AnalyzerException) {
            throw EngineException(UserError(e.message ?: "", ""))
        }
        val warnings = r.err.lines().filter { it.startsWith("WARNING:") && "javascript runtime" in it.lowercase() }
        return AnalysisResult(meta, warnings.map { redactText(it) })
    }

    // Instagram and similar: yt-dlp gives no size, so ask the CDN (HEAD, content-length). Failures just leave the size unknown.
    private suspend fun headSizes(links: Map<String, String>): Map<String, Long> {
        if (links.isEmpty()) return emptyMap()
        return withTimeoutOrNull(6_000) {
            coroutineScope {
                links.map { (id, link) ->
                    async(Dispatchers.IO) {
                        try {
                            val c = java.net.URL(link).openConnection() as java.net.HttpURLConnection
                            try {
                                c.requestMethod = "HEAD"
                                c.connectTimeout = 4_000
                                c.readTimeout = 4_000
                                c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 11) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Mobile Safari/537.36")
                                c.contentLengthLong.takeIf { c.responseCode == 200 && it > 0 }?.let { id to it }
                            } finally { c.disconnect() }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            Log.w("UVD", "size lookup failed for format $id: ${e.javaClass.simpleName}")
                            null
                        }
                    }
                }.awaitAll().filterNotNull().toMap()
            }
        } ?: emptyMap<String, Long>().also { Log.w("UVD", "size lookup timed out") }
    }

    override suspend fun playlistPage(url: String, start: Int, auth: AuthOptions?): List<PlaylistEntry> {
        val r = try {
            capture(listOf("-J", "--flat-playlist", "--playlist-items", "$start-${start + MAX_PLAYLIST_SHOWN - 1}") + commonArgs(auth) + url)
        } catch (e: YoutubeDLException) { Log.w("UVD", "playlist page failed: ${failureReason(e.message ?: "")}"); throw EngineException(failure(e)) }
        return parsePlaylistPage(r.out)
    }

    override fun download(request: DownloadRequest): Flow<DownloadEvent> = channelFlow {
        val dir = File(request.outputDir).apply { mkdirs() }
        val base = sanitizeFileName(request.title, titleBudget(dir.path, false)) + " [${fileSafeId(request.videoId)}]" + request.nameSuffix
        val template = "${dir.path}/$base".replace("%", "%%") + ".%(ext)s"
        // the final path comes from a file (UTF-8), not from stdout, which can lose symbols and emoji
        val pathFile = withContext(Dispatchers.IO) { File.createTempFile("uvd-path-", ".txt", ctx.cacheDir) }
        val args = buildList {
            addAll(commonArgs(request.auth))
            addAll(ytDlpFormatArgs(request.kind, request.formatId, request.options, request.sourceExt))
            addAll(listOf("--newline", "--progress", "--print-to-file", "after_move:filepath", pathFile.path.replace("%", "%%"), "-o", template))
            addAll(listOf("--retries", "30", "--retry-sleep", "exp=1:8")) // same as the PC: YouTube sometimes sends truncated pieces many times in a row
            add(if (request.overwrite) "--force-overwrites" else "--no-overwrites")
            add(request.url)
        }
        // covers and subtitles already there are the user's: never removed
        val before = withContext(Dispatchers.IO) { dir.list().orEmpty().toSet() }
        /** New covers and subtitles of this download; [partials] too (not after a failure: they allow resuming). */
        fun clean(partials: Boolean) = dir.listFiles().orEmpty().forEach {
            val partial = partials && it.name.startsWith("$base.") && isPartialDownload(it.name, fileSafeId(request.videoId))
            if (it.isFile && (partial || it.name !in before && isSideFile(it.name, base))) it.delete()
        }
        val id = "dl${request.id}"
        val lines = DownloadLines()
        Log.i("UVD", "download ${request.id} ${redactText(request.url)}")
        try {
            val r = capture(args, { line -> lines.map(line)?.let { trySend(it) } }, id)
            val received = withContext(Dispatchers.IO) { lastPathLine(pathFile) }
            val done = received?.takeIf { File(it).isFile }
            if (done != null) send(DownloadEvent.Done(done))
            else {
                clean(false)
                Log.w("UVD", "download ${request.id} failed, exit ${r.exitCode}, final path missing")
                val detail = buildString {
                    append("yt-dlp ha finito senza errori (codice ${r.exitCode}), ma non ha indicato un file esistente.\n")
                    append("Percorso ricevuto: ${received ?: "nessuno"}\nCartella: ${dir.path}")
                    if (r.err.isNotBlank()) append("\n${r.err.trim()}")
                }
                send(DownloadEvent.Failed(UserError(
                    "Il download sembra finito, ma non trovo il file scaricato. Guarda nella cartella dei download; se non c'è, riprova.",
                    redactText(detail),
                )))
            }
        } catch (e: CancellationException) {
            withContext(NonCancellable) { clean(true) }
            throw e
        } catch (e: YoutubeDL.CanceledException) {
            clean(true); cancelled.remove(request.id); send(DownloadEvent.Cancelled)
        } catch (e: YoutubeDLException) {
            if (cancelled.remove(request.id)) { clean(true); send(DownloadEvent.Cancelled) }
            else { clean(false); Log.w("UVD", "download ${request.id} failed"); send(DownloadEvent.Failed(failure(e))) }
        } catch (e: InterruptedException) {
            clean(true); send(DownloadEvent.Cancelled)
        } finally {
            withContext(NonCancellable + Dispatchers.IO) { pathFile.delete() }
        }
    }

    override suspend fun cancel(id: Int) {
        cancelled.add(id)
        withContext(Dispatchers.IO) { yt.destroyProcessById("dl$id") }
    }

    override suspend fun version(): String? = YoutubeDL.version(ctx)

    override suspend fun update(): UpdateResult {
        val before = version()
        return try {
            withContext(Dispatchers.IO) { YoutubeDL.updateYoutubeDL(ctx, YoutubeDL.UpdateChannel.STABLE) }
            UpdateResult(before, version())
        } catch (e: Exception) {
            Log.w("UVD", "update failed: ${e.message}")
            UpdateResult(before, before, UserError("Aggiornamento di yt-dlp non riuscito: il vecchio continua a funzionare.", redactText((e.message ?: "").takeLast(500))))
        }
    }
}

/** Last non-blank line of the file yt-dlp appended the final path to (whether or not it exists). */
private fun lastPathLine(file: File): String? =
    try { file.readLines(Charsets.UTF_8).lastOrNull { it.isNotBlank() }?.trim() } catch (e: java.io.IOException) { null }

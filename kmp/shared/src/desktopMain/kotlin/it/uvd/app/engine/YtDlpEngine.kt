package it.uvd.app.engine

import it.uvd.app.core.AnalyzerException
import it.uvd.app.core.DownloadProgress
import it.uvd.app.core.MAX_PLAYLIST_SHOWN
import it.uvd.app.core.PlaylistEntry
import it.uvd.app.core.PlaylistException
import it.uvd.app.core.parsePlaylistPage
import it.uvd.app.core.UserError
import it.uvd.app.core.YTDLP_PROGRESS_TEMPLATE
import it.uvd.app.core.analyzeJson
import it.uvd.app.core.fileSafeId
import it.uvd.app.core.isPartialDownload
import it.uvd.app.core.isSideFile
import it.uvd.app.core.parseYtDlpProgress
import it.uvd.app.core.redactText
import it.uvd.app.core.sanitizeFileName
import it.uvd.app.core.unsizedLinks
import it.uvd.app.core.titleBudget
import it.uvd.app.core.failureReason
import it.uvd.app.core.noAnalysisJson
import it.uvd.app.core.translateError
import it.uvd.app.core.ytDlpFormatArgs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.trySendBlocking
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.nio.charset.StandardCharsets.UTF_8
import java.nio.file.Files
import java.nio.file.Path
import java.util.logging.Logger

/**
 * [VideoEngine] on the yt-dlp binary. [launcher] is the command that starts it (tests put a fake there);
 * all engine arguments are appended to it as separate list items.
 */
class YtDlpEngine(
    private val files: EngineFiles,
    private val launcher: List<String> = listOf(files.ytDlp.toString()),
    private val start: (List<String>) -> Process = ::startProcess, // test seam: lets a test hold the start
) : VideoEngine {
    private val log = Logger.getLogger("YtDlpEngine")
    private val registry = ProcessRegistry()

    private fun commonArgs(auth: AuthOptions?): List<String> = buildList {
        add("--ignore-config"); add("--no-playlist"); add("--color"); add("never")
        if (Files.exists(files.ffmpeg)) { add("--ffmpeg-location"); add(files.dir.toString()) }
        if (Files.exists(files.deno)) { add("--js-runtimes"); add("deno:${files.deno}") }
        when (auth) {
            is AuthOptions.Browser -> { add("--cookies-from-browser"); add(auth.name) }
            is AuthOptions.CookiesFile -> { add("--cookies"); add(auth.path) }
            null -> {}
        }
    }

    private class Captured(val exit: Int, val out: String, val err: String)

    private suspend fun capture(args: List<String>): Captured = coroutineScope {
        // NonCancellable: a process that did start must reach the try/finally below, which kills it
        var started: Process? = null
        try {
            withContext(NonCancellable + Dispatchers.IO) { started = start(launcher + args) }
        } catch (e: CancellationException) {
            started?.let { withContext(NonCancellable + Dispatchers.IO) { killTree(it) } } // see download()
            throw e
        }
        val p = started!!
        try {
            val err = async(Dispatchers.IO) { p.errorStream.readBytes().toString(UTF_8) }
            val out = async(Dispatchers.IO) { p.inputStream.readBytes().toString(UTF_8) }
            val o = out.await()
            val e = err.await()
            Captured(withContext(Dispatchers.IO) { p.waitFor() }, o, e)
        } finally {
            if (p.isAlive) withContext(NonCancellable + Dispatchers.IO) { killTree(p) }
        }
    }

    override suspend fun analyze(url: String, auth: AuthOptions?): AnalysisResult {
        log.info("analyze ${redactText(url)}")
        // --flat-playlist: a playlist is listed without opening every video (no effect on a single video)
        val r = capture(listOf("-J", "--flat-playlist", "--playlist-items", "1-$MAX_PLAYLIST_SHOWN") + commonArgs(auth) + url)
        // exit 0 with no JSON but a warning on stderr (e.g. "Extractor telegram:embed returned nothing"): let the warning explain it
        if (r.exit != 0 || (noAnalysisJson(r.out) && r.err.isNotBlank())) { log.warning("analyze failed, exit ${r.exit}: ${failureReason(r.err)}"); throw EngineException(translateError(r.err, r.exit)) }
        val meta = try {
            analyzeJson(r.out, url, ffmpegAvailable = Files.exists(files.ffmpeg), knownSizes = headSizes(unsizedLinks(r.out)))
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
        val client = java.net.http.HttpClient.newBuilder().followRedirects(java.net.http.HttpClient.Redirect.NORMAL)
            .connectTimeout(java.time.Duration.ofSeconds(4)).build()
        return withTimeoutOrNull(6_000) {
            coroutineScope {
                links.map { (id, link) ->
                    async(Dispatchers.IO) {
                        try {
                            val req = java.net.http.HttpRequest.newBuilder(java.net.URI.create(link)).timeout(java.time.Duration.ofSeconds(4))
                                .header("User-Agent", "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Safari/537.36")
                                .method("HEAD", java.net.http.HttpRequest.BodyPublishers.noBody()).build()
                            val res = client.send(req, java.net.http.HttpResponse.BodyHandlers.discarding())
                            res.headers().firstValueAsLong("content-length").orElse(0L).takeIf { res.statusCode() == 200 && it > 0 }?.let { id to it }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            log.warning("size lookup failed for format $id: ${e.javaClass.simpleName}")
                            null
                        }
                    }
                }.awaitAll().filterNotNull().toMap()
            }
        } ?: emptyMap<String, Long>().also { log.warning("size lookup timed out") }
    }

    override suspend fun playlistPage(url: String, start: Int, auth: AuthOptions?): List<PlaylistEntry> {
        log.info("playlist page $start ${redactText(url)}")
        val r = capture(listOf("-J", "--flat-playlist", "--playlist-items", "$start-${start + MAX_PLAYLIST_SHOWN - 1}") + commonArgs(auth) + url)
        if (r.exit != 0) { log.warning("playlist page failed, exit ${r.exit}: ${failureReason(r.err)}"); throw EngineException(translateError(r.err, r.exit)) }
        return parsePlaylistPage(r.out)
    }

    override fun download(request: DownloadRequest): Flow<DownloadEvent> = channelFlow {
        val dir = Path.of(request.outputDir).toAbsolutePath()
        withContext(Dispatchers.IO) { Files.createDirectories(dir) }
        val windows = files.os == Os.WINDOWS
        val title = sanitizeFileName(request.title, titleBudget(dir.toString(), windows))
        val fileId = fileSafeId(request.videoId)
        val base = "$title [$fileId]"
        val stem = "$dir${File.separator}$base${request.nameSuffix}".replace("%", "%%") // % is special in -o
        val template = "$stem.%(ext)s"
        // stdout loses non-cp1252 characters on Windows, so the final path comes from a file (yt-dlp appends UTF-8 to it)
        val pathFile = withContext(Dispatchers.IO) { Files.createTempFile("uvd-path-", ".txt") }
        coroutineContext[Job]!!.invokeOnCompletion { try { Files.deleteIfExists(pathFile) } catch (e: java.io.IOException) { log.warning("cannot delete the temp path file: ${e.message}") } }
        val args = buildList {
            addAll(commonArgs(request.auth))
            addAll(ytDlpFormatArgs(request.kind, request.formatId, if (Files.exists(files.ffmpeg)) request.options else request.options.withoutFfmpeg(), request.sourceExt))
            addAll(listOf("--newline", "--progress", "--progress-template", YTDLP_PROGRESS_TEMPLATE))
            // YouTube servers sometimes send truncated pieces several times in a row: insist longer, with growing pauses (1s..8s)
            addAll(listOf("--retries", "30", "--retry-sleep", "exp=1:8"))
            addAll(listOf("--print-to-file", "after_move:filepath", pathFile.toString().replace("%", "%%"), "-o", template))
            add(if (request.overwrite) "--force-overwrites" else "--no-overwrites")
            add(request.url)
        }
        log.info("download ${request.id} ${redactText(request.url)}")
        val own = "$base${request.nameSuffix}"
        // covers and subtitles already there are the user's: never removed
        val before = withContext(Dispatchers.IO) { Files.newDirectoryStream(dir).use { ds -> ds.map { it.fileName.toString() }.toSet() } }
        /** New covers and subtitles of this download; [partials] too (not after a failure: they allow resuming). */
        fun clean(partials: Boolean) {
            Files.newDirectoryStream(dir).use { ds ->
                for (f in ds) {
                    val n = f.fileName.toString()
                    val partial = partials && n.startsWith("$own.") && isPartialDownload(n, fileId)
                    if (Files.isRegularFile(f) && (partial || n !in before && isSideFile(n, own))) Files.deleteIfExists(f)
                }
            }
        }

        // withContext rethrows the cancellation on return even under NonCancellable, so keep the process in a var to kill it then
        var started: Process? = null
        try {
            withContext(NonCancellable + Dispatchers.IO) { started = start(launcher + args) }
        } catch (e: CancellationException) {
            started?.let { withContext(NonCancellable + Dispatchers.IO) { killTree(it); clean(true) } }
            throw e
        }
        val p = started!!
        registry.add(request.id, p)
        if (!isActive) { // cancelled right after the start returned: kill it at once
            registry.remove(request.id)
            withContext(NonCancellable + Dispatchers.IO) { killTree(p); clean(true) }
            throw CancellationException("cancelled during start")
        }
        val err = TailBuffer()
        val errJob = launch(Dispatchers.IO) { p.errorStream.bufferedReader(UTF_8).forEachLine { err.addLine(it) } }
        val outJob = launch(Dispatchers.IO) {
            val phase = StreamPhase()
            var merging = false
            p.inputStream.bufferedReader(UTF_8).forEachLine { line ->
                phase.see(line)
                val pr: DownloadProgress? = parseYtDlpProgress(line)
                if (pr != null) {
                    phase.current?.let { trySendBlocking(DownloadEvent.Progress(pr.percent, pr.speed, pr.eta, it)) }
                } else if (line.startsWith("[Merger]") || line.startsWith("[ExtractAudio]")) {
                    if (!merging) { merging = true; trySendBlocking(DownloadEvent.Merging) }
                }
            }
        }
        val exit = try {
            outJob.join(); errJob.join()
            withContext(Dispatchers.IO) { p.waitFor() }
        } catch (e: CancellationException) {
            withContext(NonCancellable + Dispatchers.IO) { killTree(p); clean(true) }
            throw e
        } finally {
            registry.remove(request.id)
        }
        if (registry.wasCancelled(request.id)) {
            withContext(Dispatchers.IO) { clean(true) }
            send(DownloadEvent.Cancelled)
            return@channelFlow
        }
        val done = if (exit == 0) withContext(Dispatchers.IO) { readFinalPath(pathFile) } else null
        if (done == null) withContext(Dispatchers.IO) { clean(false) }
        if (done != null) {
            send(DownloadEvent.Done(done))
        } else if (exit == 0) {
            log.warning("download ${request.id} failed, exit 0, final path missing")
            val received = withContext(Dispatchers.IO) { lastPathLine(pathFile) } ?: "nessuno"
            val stderr = err.toString().trim()
            val detail = buildString {
                append("yt-dlp ha finito senza errori (codice 0), ma non ha indicato un file esistente.\n")
                append("Percorso ricevuto: $received\nCartella: $dir")
                if (stderr.isNotBlank()) append("\n$stderr")
            }
            send(DownloadEvent.Failed(UserError(
                "Il download sembra finito, ma non trovo il file scaricato. Guarda nella cartella dei download; se non c'è, riprova.",
                redactText(detail),
            )))
        } else {
            log.warning("download ${request.id} failed, exit $exit")
            send(DownloadEvent.Failed(translateError(err.toString(), exit)))
        }
    }

    override suspend fun cancel(id: Int) = withContext(Dispatchers.IO) { registry.cancel(id) }

    override suspend fun version(): String? = try {
        capture(listOf("--version")).takeIf { it.exit == 0 }?.out?.trim()?.ifEmpty { null }
    } catch (e: java.io.IOException) {
        log.warning("version check failed: ${e.message}")
        null
    }

    override suspend fun update(): UpdateResult {
        val before = version()
        val r = try { capture(listOf("-U")) } catch (e: java.io.IOException) {
            return UpdateResult(before, before, UserError("Non riesco ad avviare yt-dlp per aggiornarlo.", e.message ?: ""))
        }
        withContext(Dispatchers.IO) {
            try { Files.deleteIfExists(files.ytDlp.resolveSibling(files.ytDlp.fileName.toString() + ".old")) } // may stay locked on Windows
            catch (e: java.io.IOException) { log.warning("cannot delete the old yt-dlp: ${e.message}") }
        }
        val after = version()
        val error = if (r.exit != 0 && after == before) {
            log.warning("update failed, exit ${r.exit}")
            UserError("Aggiornamento di yt-dlp non riuscito: il vecchio continua a funzionare.", redactText((r.err.ifBlank { r.out }).trim().takeLast(500)))
        } else null
        return UpdateResult(before, after, error)
    }
}

/** Last non-blank line of the file yt-dlp appended the final path to (whether or not it exists). */
internal fun lastPathLine(file: Path): String? =
    runCatching { Files.readAllLines(file, UTF_8).lastOrNull { it.isNotBlank() }?.trim() }.getOrNull()

/** The last path line, if it names an existing file. */
internal fun readFinalPath(file: Path): String? =
    lastPathLine(file)?.takeIf { runCatching { Files.isRegularFile(Path.of(it)) }.getOrDefault(false) }

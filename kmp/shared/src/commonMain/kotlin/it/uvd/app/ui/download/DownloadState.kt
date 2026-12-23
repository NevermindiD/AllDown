package it.uvd.app.ui.download

import it.uvd.app.auth.AuthChoice
import it.uvd.app.auth.Browser
import it.uvd.app.auth.DefaultBrowserDetector
import it.uvd.app.auth.Os
import it.uvd.app.auth.initialAuthChoice
import it.uvd.app.auth.toSettings
import androidx.compose.ui.graphics.ImageBitmap
import it.uvd.app.core.AudioFormat
import it.uvd.app.core.BEST_SELECTOR
import it.uvd.app.core.estimateDownloadBytes
import it.uvd.app.core.DownloadOptions
import it.uvd.app.core.GENERIC_PLATFORM
import it.uvd.app.core.PlaylistEntry
import it.uvd.app.core.PlaylistInfo
import it.uvd.app.core.SPEED_LIMITS
import it.uvd.app.core.SectionCheck
import it.uvd.app.core.checkSection
import it.uvd.app.core.detectPlatform
import it.uvd.app.core.heightSelector
import it.uvd.app.core.isAbsoluteFolder
import it.uvd.app.core.isRedacted
import it.uvd.app.core.outputExt
import it.uvd.app.core.resolveSubLang
import it.uvd.app.core.DEFAULT_MAX_CONCURRENT
import it.uvd.app.core.MAX_CONCURRENT_LIMIT
import it.uvd.app.core.DownloadQueue
import it.uvd.app.core.FileVerdict
import it.uvd.app.core.FormatKind
import it.uvd.app.core.MSG_BLOCKED
import it.uvd.app.core.MSG_HISTORY_FAILED
import it.uvd.app.core.MSG_NO_SPACE
import it.uvd.app.core.MSG_NON_VIDEO
import it.uvd.app.core.MSG_NO_SUBTITLES
import it.uvd.app.core.MSG_NO_THUMBNAIL
import it.uvd.app.core.RATE_LIMIT_WAITS_SECONDS
import it.uvd.app.core.rateLimitWaitText
import it.uvd.app.core.QueueItem
import it.uvd.app.core.CheckLevel
import it.uvd.app.core.MSG_REDIRECT_WRAPPER
import it.uvd.app.core.SafetyCheck
import it.uvd.app.core.SafetyReport
import it.uvd.app.core.fileSafeId
import it.uvd.app.core.unwrapRedirect
import it.uvd.app.core.assessLink
import it.uvd.app.core.blendSpeed
import it.uvd.app.core.isNonVideoUrl
import it.uvd.app.core.QueueStatus
import it.uvd.app.core.UrlValidationException
import it.uvd.app.core.UserError
import it.uvd.app.core.VideoFormat
import it.uvd.app.core.VideoMetadata
import it.uvd.app.core.findExistingMedia
import it.uvd.app.core.nextNameSuffix
import it.uvd.app.core.requiredFreeBytes
import it.uvd.app.core.redactUrl
import it.uvd.app.core.translateError
import it.uvd.app.core.validateUrl
import it.uvd.app.db.AppSettings
import it.uvd.app.db.HistoryDao
import it.uvd.app.db.HistoryEntry
import it.uvd.app.engine.AuthOptions
import it.uvd.app.engine.AnalysisResult
import it.uvd.app.engine.DownloadEvent
import it.uvd.app.engine.DownloadRequest
import it.uvd.app.engine.EngineException
import it.uvd.app.engine.VideoEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlin.time.Clock

/** Platform pieces the Scarica screen needs; the desktop implementation lives in desktopMain. */
interface DownloadHost {
    val os: Os
    val detector: DefaultBrowserDetector
    fun defaultDir(): String
    /** Native folder chooser; null when cancelled. */
    suspend fun pickFolder(current: String): String?
    /** Native chooser for a cookies.txt file; null when cancelled. */
    suspend fun pickCookiesFile(): String?
    /** The chosen cookies file is no longer used: drop any private copy the app made (never the user's own file). */
    fun forgetCookies() {}
    /** Sites the user can log into inside the app (Android); empty = not offered. */
    val siteLogins: List<it.uvd.app.auth.SiteLogin> get() = emptyList()
    /** Shows the site's login page; returns the private cookies.txt path, or null when cancelled / nothing to save. */
    suspend fun loginToSite(site: it.uvd.app.auth.SiteLogin): String? = null
    fun fileNames(dir: String): List<String>
    fun fileSize(path: String): Long
    fun openFile(path: String): Boolean
    fun showInFolder(path: String): Boolean = false
    /** The video's preview picture, or null when it cannot be loaded (no picture, then). Called off the UI thread. */
    suspend fun thumbnail(url: String): ImageBitmap? = null
    /** Free bytes in [dir] (or its nearest existing parent); null = unknown, the check is skipped. */
    fun freeSpace(dir: String): Long? = null
    /** Safety check of a finished download; a blocked file has already been moved aside. */
    suspend fun verifyFile(path: String): FileVerdict = FileVerdict.Ok
    /** Moves a verified download to its final home (Android: the gallery) and returns the path or link to remember. */
    suspend fun publish(path: String): String = path
    fun onFinished(title: String) {}
    fun openQuarantine(): Boolean = false
    fun warn(message: String) {}
}

sealed interface SetupEvent {
    data class Progress(val label: String, val fraction: Double?) : SetupEvent
    data class Failed(val message: String) : SetupEvent
    data object Ready : SetupEvent
}

/** First-start installation of the download engine (yt-dlp, FFmpeg). Null in the state = nothing to install. */
interface EngineSetup {
    fun isReady(): Boolean
    fun install(): Flow<SetupEvent>
}

sealed interface EngineStatus {
    data object Ready : EngineStatus
    data class Installing(val label: String, val fraction: Double?) : EngineStatus
    data class Failed(val message: String) : EngineStatus
}

sealed interface Analysis {
    data object Idle : Analysis
    data object Running : Analysis
    data class Error(val message: String) : Analysis
    data class Ready(val meta: VideoMetadata, val warnings: List<String>, val safety: SafetyReport = SafetyReport(emptyList())) : Analysis
    /** The link is a playlist: the user ticks the videos to download. */
    data class Playlist(val playlist: PlaylistInfo, val safety: SafetyReport = SafetyReport(emptyList())) : Analysis
}

/** Result of a playlist entry's own check: [Review] needs its own explicit tick, [Blocked] is never downloaded. */
enum class EntryVerdict { Ok, Review, Blocked }

/** Checks one entry with its own link and its own extractor (not the playlist's). */
fun entryVerdict(e: PlaylistEntry): EntryVerdict {
    val url = try { validateUrl(e.url) } catch (x: UrlValidationException) { return EntryVerdict.Blocked }
    val s = assessLink(url, e.extractor)
    return if (s.blocked) EntryVerdict.Blocked else if (s.needsConfirm) EntryVerdict.Review else EntryVerdict.Ok
}

/** Quality presets for a playlist: [height] = best up to that many lines, null = best; [audio] = audio only. */
data class PlaylistQuality(val label: String, val height: Int? = null, val audio: Boolean = false)

val PLAYLIST_QUALITIES = listOf(
    PlaylistQuality("Migliore"), PlaylistQuality("Fino a 1080p", 1080), PlaylistQuality("Fino a 720p", 720),
    PlaylistQuality("Fino a 480p", 480), PlaylistQuality("Fino a 360p", 360), PlaylistQuality("Solo audio", audio = true),
)

/** What the list row shows beyond the queue item. */
data class ItemView(
    val item: QueueItem,
    val speed: String? = null,
    val eta: String? = null,
    val phase: String = "",
    val detail: String = "",
    val sizeBytes: Long = 0,
    val conflict: Boolean = false,
    /** Red note under the status (e.g. the history could not be saved); empty = none. */
    val note: String = "",
    /** Neutral line under the status (waiting after a 429, finished without subtitles); empty = none. */
    val info: String = "",
)

const val MSG_REDACTED_LINK =
    "Per sicurezza la parte segreta di questo link non è stata salvata: incolla di nuovo il link originale in Scarica."

fun inferKind(formatId: String): FormatKind = when {
    formatId == BEST_SELECTOR || formatId == "b" || formatId.startsWith("bv*[height<=") -> FormatKind.AUTO_BEST // see heightSelector
    formatId == "bestaudio/best" -> FormatKind.AUDIO_EXTRACT
    '+' in formatId -> FormatKind.VIDEO
    else -> FormatKind.MUXED
}

private class Extra(val videoId: String, val ext: String, var choice: CompletableDeferred<Boolean>? = null) {
    var speed: String? = null
    var eta: String? = null
    var phase = ""
    var detail = ""
    var size = 0L
    var historyId = 0L
    var note = ""
    var info = ""
    var job: Job? = null
}

/**
 * State of the Scarica screen: analysis, the quality choice, the download queue and its history rows.
 * Everything that touches the queue runs on one thread at a time (a single-slot dispatcher).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class DownloadState(
    private val scope: CoroutineScope,
    private val engine: VideoEngine,
    private val history: HistoryDao,
    private val settings: AppSettings,
    private val host: DownloadHost,
    private val setup: EngineSetup? = null,
    autoUpdate: Boolean = false,
    startupNotice: String? = null,
) {
    private val serial = Dispatchers.Default.limitedParallelism(1)
    private val queue = DownloadQueue()
    private val extras = mutableMapOf<Int, Extra>()
    private var analysisJob: Job? = null

    val link = MutableStateFlow("")
    val analysis = MutableStateFlow<Analysis>(Analysis.Idle)
    val selectedFormat = MutableStateFlow<String?>(null)
    /** The tick "Ho controllato, scarica comunque"; reset by every new analysis. */
    val confirmed = MutableStateFlow(false)
    val dir = MutableStateFlow("")
    val auth = MutableStateFlow<AuthChoice>(AuthChoice.None)
    /** True while [auth] comes from the detected browser: nothing saved, nothing chosen. */
    @Volatile private var authDetected = false
    /** "Accesso con account" open, and its list of sites: kept here so turning the phone does not close them. */
    val accountOpen = MutableStateFlow(false)
    val sitesOpen = MutableStateFlow(false)
    val detectedBrowser = MutableStateFlow<Browser?>(null)
    val engineStatus = MutableStateFlow<EngineStatus>(if (setup == null || setup.isReady()) EngineStatus.Ready else EngineStatus.Installing("", null))
    val updateNote = MutableStateFlow<String?>(null)
    val items = MutableStateFlow<List<ItemView>>(emptyList())
    val thumbnail = MutableStateFlow<ImageBitmap?>(null)
    val maxConcurrent = MutableStateFlow(DEFAULT_MAX_CONCURRENT)
    /** Learned download speed in bytes per second; null = not learned yet. */
    val speed = MutableStateFlow<Double?>(null)
    internal var timeSource: kotlin.time.TimeSource = kotlin.time.TimeSource.Monotonic
    /** The wait (seconds) before a new try after a 429; cancelling the item cancels it. Tests replace it so they never sleep. */
    internal var pause: suspend (Long) -> Unit = { kotlinx.coroutines.delay(it * 1000) }

    // "Opzioni": [options] holds what is remembered between runs; the rest belongs to the video on screen.
    val options = MutableStateFlow(DownloadOptions())
    /** Preferred subtitle language (null = off); the language really used is [resolveSubLang] of it. */
    val subPref = MutableStateFlow<String?>(null)
    val sectionFrom = MutableStateFlow("")
    val sectionTo = MutableStateFlow("")
    val playlistSelected = MutableStateFlow<Set<Int>>(emptySet())
    val playlistQuality = MutableStateFlow(PLAYLIST_QUALITIES[0])
    /** Shown under the playlist: how many videos the safety checks left out. */
    val playlistNote = MutableStateFlow<String?>(null)
    val playlistLoadingMore = MutableStateFlow(false)
    val clipboardEnabled = MutableStateFlow(false)
    private var lastClip: String? = null

    /** One-time banner at the top of the screen (e.g. the history was damaged and set aside). */
    val notice = MutableStateFlow(startupNotice)
    fun dismissNotice() { notice.value = null }

    /** Counts Riprova requests from the Cronologia, so the shell can switch to the Scarica tab. */
    val retryTick = MutableStateFlow(0)
    val os: Os get() = host.os

    /** Finished when the remembered settings are read; later user changes must not be overwritten by it (tests await it). */
    internal val loaded: Job

    init {
        loaded = scope.launch(serial) {
            try {
                dir.value = settings.downloadDir() ?: host.defaultDir()
                speed.value = settings.speedDownload()
                queue.maxConcurrent = settings.maxConcurrentDownloads()
                maxConcurrent.value = queue.maxConcurrent
                val detected = host.detector.detect()
                detectedBrowser.value = detected
                val savedBrowser = settings.browser()
                val savedCookies = settings.cookieFile()
                authDetected = savedBrowser == null && savedCookies.isNullOrBlank()
                auth.value = initialAuthChoice(savedBrowser, savedCookies, host.detector)
                sweepCookies()
                options.value = DownloadOptions(
                    embedInfo = settings.optEmbedInfo() ?: true, audioFormat = AudioFormat.of(settings.optAudioFormat()),
                    limitMBps = settings.optLimitMBps()?.takeIf { it in SPEED_LIMITS },
                )
                subPref.value = settings.optSubLang()
                clipboardEnabled.value = settings.optClipboard()
            } catch (e: kotlinx.coroutines.CancellationException) { throw e
            } catch (e: Exception) { host.warn("settings read failed: ${e::class.simpleName}: ${e.message}") } // keep defaults
        }
        startSetup(autoUpdate)
    }

    fun startSetup(autoUpdate: Boolean = false) {
        scope.launch(serial) {
            if (setup == null || setup.isReady()) { engineStatus.value = EngineStatus.Ready; if (autoUpdate) dailyUpdate(); return@launch }
            engineStatus.value = EngineStatus.Installing("", null)
            var failure: String? = null
            setup.install().collect {
                when (it) {
                    is SetupEvent.Progress -> engineStatus.value = EngineStatus.Installing(it.label, it.fraction)
                    is SetupEvent.Failed -> failure = it.message
                    SetupEvent.Ready -> failure = null
                }
            }
            engineStatus.value = failure?.let { EngineStatus.Failed(it) } ?: if (setup.isReady()) EngineStatus.Ready else EngineStatus.Failed("Installazione non completata.")
            if (autoUpdate && engineStatus.value == EngineStatus.Ready) dailyUpdate()
        }
    }

    private suspend fun dailyUpdate() {
        val now = Clock.System.now().toEpochMilliseconds()
        val last = settings.lastEngineUpdate()
        if (last != null && now - last < 86_400_000L) return
        val r = engine.update()
        if (r.error == null) settings.setLastEngineUpdate(now)
        else updateNote.value = "Non sono riuscito ad aggiornare il motore di download: continuo con la versione già installata."
    }

    // ---- analysis ----

    fun analyze() {
        if (engineStatus.value != EngineStatus.Ready || analysis.value == Analysis.Running) return
        // a "passage" link is replaced by the real address, which then goes through the same checks
        val url = try { validateUrl(link.value).let { typed -> unwrapRedirect(typed)?.let(::validateUrl) ?: typed } } catch (e: UrlValidationException) { analysis.value = Analysis.Error(e.message ?: "Link non valido."); return }
        val wrapped = url != link.value.trim()
        fun SafetyReport.noted() = if (wrapped) SafetyReport(listOf(SafetyCheck(CheckLevel.INFO, MSG_REDIRECT_WRAPPER)) + checks) else this
        if (isNonVideoUrl(url)) { analysis.value = Analysis.Error(MSG_NON_VIDEO); return } // no need to ask the network
        analysis.value = Analysis.Running
        thumbnail.value = null
        confirmed.value = false
        sectionFrom.value = ""; sectionTo.value = ""
        playlistSelected.value = emptySet(); playlistNote.value = null
        analysisJob = scope.launch(serial) {
            val result = try {
                val r = analyzeWithAuth(url)
                selectedFormat.value = r.metadata.formats.firstOrNull()?.formatId
                Analysis.Ready(r.metadata, r.warnings, r.safety(url).noted())
            } catch (e: CancellationException) {
                throw e
            } catch (e: EngineException) {
                val p = e.playlist
                if (p == null) Analysis.Error(e.error.message)
                else if (p.entries.isEmpty()) Analysis.Error("La playlist è vuota.")
                else Analysis.Playlist(p, assessLink(url, p.extractor).noted())
            } catch (e: Exception) {
                Analysis.Error(translateError(e.message ?: e.toString()).message)
            }
            confirmed.value = false // the tick belongs to the report on screen: a new result never inherits it
            analysis.value = result
            (analysis.value as? Analysis.Ready)?.meta?.thumbnailUrl?.let(::loadThumbnail)
            sweepCookies()
        }
    }

    /** A browser nobody chose may have no readable login: drop it (not saved) and try once without. */
    private suspend fun analyzeWithAuth(url: String): AnalysisResult {
        val used = authOptions()
        return try {
            engine.analyze(url, used)
        } catch (e: EngineException) {
            if (!e.error.browserLogin || !authDetected || used == null) throw e
            auth.value = AuthChoice.None
            engine.analyze(url, null)
        }
    }

    private fun AnalysisResult.safety(url: String) = assessLink(url, metadata.extractor, metadata.finalUrl, metadata.extensions)

    private fun loadThumbnail(url: String) {
        scope.launch {
            val bmp = try { host.thumbnail(url) } catch (e: CancellationException) { throw e
            } catch (e: Exception) { host.warn("thumbnail failed: ${e::class.simpleName}"); null }
            // A slow answer for an older link must not replace the picture of the current one.
            if ((analysis.value as? Analysis.Ready)?.meta?.thumbnailUrl == url) thumbnail.value = bmp
        }
    }

    private var sharedJob: Job? = null

    /** A link from outside (share sheet): replaces any analysis in progress and is analysed once the engine is ready. Never downloads. */
    fun analyzeShared(url: String) {
        sharedJob?.cancel()
        cancelAnalysis()
        setLink(url)
        sharedJob = scope.launch {
            engineStatus.first { it !is EngineStatus.Installing }
            analyze()
        }
    }

    fun cancelAnalysis() {
        analysisJob?.cancel()
        thumbnail.value = null
        confirmed.value = false
        analysis.value = Analysis.Idle
        sweepCookies()
    }

    fun setLink(v: String) { link.value = v; if (analysis.value is Analysis.Error) analysis.value = Analysis.Idle }

    // ---- settings ----

    fun chooseFolder() {
        scope.launch {
            val picked = host.pickFolder(dir.value) ?: return@launch
            dir.value = picked
            settings.setDownloadDir(picked)
        }
    }

    /** Simultaneous downloads (1..6): remembered, and applied at once (a raised limit starts waiting items). */
    fun setMaxConcurrent(n: Int) {
        val v = n.coerceIn(1, MAX_CONCURRENT_LIMIT)
        maxConcurrent.value = v
        scope.launch(serial) { queue.maxConcurrent = v; pump() }
        scope.launch { settings.setMaxConcurrentDownloads(v) }
    }

    fun setDir(v: String) { dir.value = v; scope.launch { settings.setDownloadDir(v) } }

    fun setAuth(c: AuthChoice) {
        authDetected = false
        auth.value = c
        sweepCookies()
        scope.launch { val (b, f) = c.toSettings(); settings.setBrowser(b); settings.setCookieFile(f) }
    }

    private var retrying = 0

    /** yt-dlp rewrites its cookies file on exit: the private copy is dropped only when nothing can still be using it. */
    private fun sweepCookies() {
        scope.launch(serial) {
            if (auth.value !is AuthChoice.CookiesFile && analysis.value != Analysis.Running && retrying == 0 && !queue.hasUnfinished()) host.forgetCookies()
        }
    }

    fun pickCookies() {
        scope.launch {
            try { host.pickCookiesFile()?.let { setAuth(AuthChoice.CookiesFile(it)) } } catch (e: CancellationException) { throw e
            } catch (e: Exception) { host.warn("cookies pick failed: ${e::class.simpleName}"); notice.value = it.uvd.app.ui.convert.MSG_FILE_UNREADABLE }
        }
    }

    val siteLogins get() = host.siteLogins

    fun loginToSite(site: it.uvd.app.auth.SiteLogin) {
        scope.launch {
            try { host.loginToSite(site)?.let { setAuth(AuthChoice.CookiesFile(it)) } } catch (e: CancellationException) { throw e
            } catch (e: Exception) { host.warn("site login failed: ${e::class.simpleName}"); notice.value = "Accesso non riuscito: riprova." }
        }
    }

    private fun authOptions(): AuthOptions? = when (val a = auth.value) {
        AuthChoice.None -> null
        is AuthChoice.FromBrowser -> AuthOptions.Browser(a.browser.ytDlpName)
        is AuthChoice.CookiesFile -> AuthOptions.CookiesFile(a.path)
    }

    // ---- queue ----

    // ---- options ----

    fun setEmbedInfo(v: Boolean) { options.value = options.value.copy(embedInfo = v); scope.launch { settings.setOptEmbedInfo(v) } }
    fun setAudioFormat(f: AudioFormat) { options.value = options.value.copy(audioFormat = f); scope.launch { settings.setOptAudioFormat(f.ext) } }
    fun setLimit(mbps: Int?) { options.value = options.value.copy(limitMBps = mbps); scope.launch { settings.setOptLimitMBps(mbps) } }
    fun setSubPref(code: String?) { subPref.value = code; scope.launch { settings.setOptSubLang(code) } }
    fun setClipboardEnabled(v: Boolean) {
        clipboardEnabled.value = v
        if (!v) clipboardOffer.value = null
        scope.launch { settings.setOptClipboard(v) }
    }

    /** Check of the two time fields against the duration of the video on screen. */
    fun sectionCheck(): SectionCheck = checkSection(sectionFrom.value, sectionTo.value, (analysis.value as? Analysis.Ready)?.meta?.durationSeconds)

    /** Options for the video on screen; null while the time range is wrong (nothing must start then). */
    private fun optionsFor(meta: VideoMetadata): DownloadOptions? {
        val sec = sectionCheck()
        if (sec.error != null) return null
        return options.value.copy(subLang = resolveSubLang(subPref.value, meta.subtitleLangs), startSec = sec.startSec, endSec = sec.endSec)
    }

    /** The window got the focus: paste a copied link into the field. Never analyses; only when Idle or Error, so a shown result is never replaced. */
    fun checkClipboard(text: String?) {
        if (!clipboardEnabled.value) return
        val t = text?.trim().orEmpty()
        val url = if (t.any(Char::isWhitespace)) null else try { validateUrl(t) } catch (e: UrlValidationException) { null }
        if (url == null || url == link.value.trim() || url == lastClip) return
        lastClip = url
        // a result (or an analysis) on screen is never dropped silently: the user is asked first
        if (analysis.value is Analysis.Idle || analysis.value is Analysis.Error) setLink(url) else clipboardOffer.value = url
    }

    /** A new copied link while a result is on screen: "Sì" replaces it (never analyses), "No" keeps the result. */
    val clipboardOffer = MutableStateFlow<String?>(null)
    fun acceptClipboardOffer() { clipboardOffer.value?.let { cancelAnalysis(); setLink(it) }; clipboardOffer.value = null }
    fun declineClipboardOffer() { clipboardOffer.value = null }

    // ---- queue ----

    /** "Scarica": always adds to the list, never starts on its own path. */
    fun downloadSelected() {
        val a = analysis.value as? Analysis.Ready ?: return
        if (a.safety.blocked || (a.safety.needsConfirm && !confirmed.value)) return // the gate: never skipped
        val f = a.meta.formats.firstOrNull { it.formatId == selectedFormat.value } ?: return
        val o = optionsFor(a.meta) ?: return
        enqueue(a.meta.webpageUrl, f.formatId, f.kind, a.meta.title, a.meta.platform, a.meta.id, f.ext, estimateDownloadBytes(f, a.meta.durationSeconds, o), o)
    }

    fun togglePlaylistEntry(i: Int) { playlistSelected.value = playlistSelected.value.let { if (i in it) it - i else it + i } }
    /** Entries that need a review are left out: each one must be ticked on its own. */
    fun selectAllPlaylist() {
        val entries = (analysis.value as? Analysis.Playlist)?.playlist?.entries ?: return
        playlistSelected.value = entries.indices.filter { entryVerdict(entries[it]) != EntryVerdict.Review }.toSet()
    }

    /** "Mostra altri 50": loads the next page of the playlist on screen. */
    fun loadMorePlaylist() {
        val a = analysis.value as? Analysis.Playlist ?: return
        if (!a.playlist.hasMore || playlistLoadingMore.value) return
        playlistLoadingMore.value = true
        val start = a.playlist.entries.size + 1 // shortcut: assumes every listed position became an entry; upgrade if yt-dlp lists link-less items
        scope.launch(serial) {
            try {
                val more = engine.playlistPage(a.playlist.webpageUrl, start, authOptions())
                val cur = analysis.value as? Analysis.Playlist
                if (cur != null && cur.playlist.webpageUrl == a.playlist.webpageUrl && cur.playlist.entries.size == start - 1) {
                    val known = cur.playlist.entries.map { it.id }.toSet()
                    val added = more.filter { it.id !in known }
                    // an empty page means the end: stop offering more
                    analysis.value = cur.copy(playlist = cur.playlist.copy(entries = cur.playlist.entries + added, total = if (added.isEmpty()) cur.playlist.entries.size else cur.playlist.total))
                }
            } catch (e: CancellationException) { throw e
            } catch (e: Exception) { playlistNote.value = "Non sono riuscito a caricare altri video." }
            finally { playlistLoadingMore.value = false }
        }
    }
    fun selectNonePlaylist() { playlistSelected.value = emptySet() }

    /** "Scarica i selezionati": each ticked video becomes its own list item, after its own link check. */
    fun downloadPlaylist() {
        val a = analysis.value as? Analysis.Playlist ?: return
        if (a.safety.blocked || (a.safety.needsConfirm && !confirmed.value)) return
        val q = playlistQuality.value
        val (formatId, kind) = when {
            q.audio -> "bestaudio/best" to FormatKind.AUDIO_EXTRACT
            q.height != null -> heightSelector(q.height) to FormatKind.AUTO_BEST
            else -> BEST_SELECTOR to FormatKind.AUTO_BEST
        }
        val o = options.value.copy(subLang = null) // subtitles and cuts are per video: not offered for a list
        var skipped = 0
        a.playlist.entries.forEachIndexed { i, e ->
            if (i !in playlistSelected.value) return@forEachIndexed
            val url = try { validateUrl(e.url) } catch (x: UrlValidationException) { skipped++; return@forEachIndexed }
            // own extractor, own check; a "Review" entry was ticked one by one, the playlist tick does not cover it
            if (entryVerdict(e) == EntryVerdict.Blocked) { skipped++; return@forEachIndexed }
            val platform = detectPlatform(url).let { if (it != GENERIC_PLATFORM) it else e.extractor ?: a.playlist.extractor ?: it }
            enqueue(url, formatId, kind, e.title, platform, e.id, "mp4", null, o)
        }
        playlistNote.value = if (skipped > 0) "$skipped video non sono stati aggiunti: non hanno superato i controlli di sicurezza." else null
    }

    /**
     * Cronologia "Riprova": the same checks as "Analizza" first (a light analysis). Blocked or unreachable: the history row gets the error.
     * Needs the tick: the Scarica screen shows the analysis instead. Otherwise the download is queued with the same format.
     */
    fun retry(e: HistoryEntry) {
        val fmt = e.formatId ?: return
        scope.launch(serial) {
            retrying++
            try { retryNow(e, fmt) } finally { retrying--; sweepCookies() }
        }
    }

    private suspend fun retryNow(e: HistoryEntry, fmt: String) {
        run {
            if (isRedacted(e.url)) { retryFailed(e, MSG_REDACTED_LINK); return@run }
            val url = try { validateUrl(e.url) } catch (x: UrlValidationException) { retryFailed(e, x.message ?: "Link non valido."); return@run }
            if (isNonVideoUrl(url)) { retryFailed(e, MSG_NON_VIDEO); return@run }
            val r = try {
                analyzeWithAuth(url)
            } catch (x: CancellationException) {
                throw x
            } catch (x: EngineException) {
                retryFailed(e, x.error.message); return@run
            } catch (x: Exception) {
                retryFailed(e, translateError(x.message ?: x.toString()).message); return@run
            }
            val safety = r.safety(url)
            safety.blockReason?.let { retryFailed(e, it); return@run }
            val f = r.metadata.formats.firstOrNull { it.formatId == fmt }
            if (safety.needsConfirm) {
                link.value = url; confirmed.value = false
                selectedFormat.value = (f ?: r.metadata.formats.firstOrNull())?.formatId
                analysis.value = Analysis.Ready(r.metadata, r.warnings, safety)
                r.metadata.thumbnailUrl?.let(::loadThumbnail)
            } else {
                enqueue(url, fmt, inferKind(fmt), e.title, e.platform, e.videoId ?: r.metadata.id, f?.ext ?: "mp4",
                    f?.let { estimateDownloadBytes(it, r.metadata.durationSeconds, options.value) }, options.value.copy(subLang = null))
            }
            retryTick.value += 1
        }
    }

    private suspend fun retryFailed(e: HistoryEntry, message: String) {
        try { history.update(e.id, "failed", errorMessage = message) } catch (x: CancellationException) { throw x
        } catch (x: Exception) { host.warn("history write failed: ${x::class.simpleName}: ${x.message}") }
    }

    fun retryItem(id: Int) {
        scope.launch(serial) {
            val old = queue.get(id)?.takeIf { it.status.isFinished } ?: return@launch
            val x = extras[id]
            queue.remove(id); extras.remove(id)
            addItem(old, x?.videoId.orEmpty(), x?.ext ?: "mp4")
        }
    }

    /** [sourceExt] is the chosen stream's extension; the extension of the finished file follows from it and the options. */
    private fun enqueue(url: String, formatId: String, kind: FormatKind, title: String, platform: String, videoId: String, sourceExt: String, size: Long?, o: DownloadOptions) {
        val a = authOptions()
        // a blank or relative folder would mean the process's working folder
        val folder = dir.value.takeIf(::isAbsoluteFolder) ?: host.defaultDir().also { dir.value = it }
        val t = QueueItem(
            0, url, formatId, kind, title, platform, folder,
            browser = (a as? AuthOptions.Browser)?.name, cookieFile = (a as? AuthOptions.CookiesFile)?.path, expectedBytes = size,
            options = o, sourceExt = sourceExt,
        )
        scope.launch(serial) { addItem(t, videoId, outputExt(kind, sourceExt, o)) }
    }

    private fun addItem(template: QueueItem, videoId: String, ext: String) {
        val item = queue.add(template)
        extras[item.id] = Extra(fileSafeId(videoId), ext)
        pump()
    }

    private fun pump() {
        sweepCookies()
        for (item in queue.startAvailable()) extras[item.id]!!.job = scope.launch(serial) { run(item) }
        publish()
    }

    private fun publish() {
        items.value = queue.items().map { i ->
            val x = extras[i.id]
            ItemView(i, x?.speed, x?.eta, x?.phase.orEmpty(), x?.detail.orEmpty(), x?.size ?: 0, x?.choice != null, x?.note.orEmpty(), x?.info.orEmpty())
        }
    }

    private suspend fun run(start: QueueItem) {
        val id = start.id
        val x = extras[id]!!
        var item = start
        try {
            val existing = x.videoId.isNotEmpty() && findExistingMedia(host.fileNames(item.outputDir), x.videoId, x.ext) != null
            if (existing) {
                x.choice = CompletableDeferred<Boolean>()
                publish()
                val replace = x.choice!!.await()
                x.choice = null
                item = if (replace) item.copy(overwrite = true) else item.copy(nameSuffix = nextNameSuffix(host.fileNames(item.outputDir), x.videoId))
            }
            x.historyId = hist(x) {
                history.insert(
                    HistoryEntry(
                        title = item.title, url = redactUrl(item.url), platform = item.platform, formatId = item.formatId,
                        status = "in_progress", createdAt = Clock.System.now().toEpochMilliseconds(), videoId = x.videoId.ifEmpty { null },
                    ),
                )
            } ?: 0L
            val free = host.freeSpace(item.outputDir)
            if (free != null && free < requiredFreeBytes(item.expectedBytes)) {
                fail(id, x, UserError(MSG_NO_SPACE, ""))
                return
            }
            val auth = item.cookieFile?.let { AuthOptions.CookiesFile(it) } ?: item.browser?.let { AuthOptions.Browser(it) }
            var req = DownloadRequest(id, item.url, x.videoId, item.title, item.formatId, item.kind, item.outputDir, auth, item.overwrite, item.nameSuffix, item.options, item.sourceExt)
            var terminal = false
            var rateWaits = 0
            var noSubs = false
            var noThumb = false
            val began = timeSource.markNow()
            while (true) {
                var waitSeconds: Int? = null // set when the failure is handled by a new try instead of ending the item
                engine.download(req).collect { e ->
                    when (e) {
                        is DownloadEvent.Progress -> {
                            x.speed = e.speed; x.eta = e.eta; x.phase = phaseLabel(item.kind, e.phase)
                            queue.updateProgress(id, e.percent)
                        }
                        DownloadEvent.Merging -> { x.phase = "Unione…"; x.speed = null; x.eta = null }
                        is DownloadEvent.Done -> {
                            terminal = true
                            x.info = listOfNotNull(MSG_NO_SUBTITLES.takeIf { noSubs }, MSG_NO_THUMBNAIL.takeIf { noThumb }).joinToString(". ")
                            done(id, x, e.path, item, began.elapsedNow().inWholeMilliseconds / 1000.0)
                        }
                        is DownloadEvent.Failed -> when {
                            e.error.subtitleOnly && req.options.subLang != null -> { noSubs = true; waitSeconds = 0 }
                            e.error.unsafeExtension && req.options.embedInfo && req.options.embedThumbnail -> { noThumb = true; waitSeconds = 0 }
                            e.error.rateLimited && rateWaits < RATE_LIMIT_WAITS_SECONDS.size -> waitSeconds = RATE_LIMIT_WAITS_SECONDS[rateWaits++]
                            else -> { terminal = true; fail(id, x, e.error) }
                        }
                        DownloadEvent.Cancelled -> { terminal = true; cancelled(id, x) }
                    }
                    publish()
                }
                val secs = waitSeconds ?: break
                if (secs == 0) { // an optional extra failed: same download without it, at once
                    req = req.copy(options = req.options.copy(subLang = if (noSubs) null else req.options.subLang, embedThumbnail = req.options.embedThumbnail && !noThumb))
                } else {
                    x.speed = null; x.eta = null
                    x.info = rateLimitWaitText(detectPlatform(item.url) == "YouTube", secs)
                    publish()
                    pause(secs.toLong())
                    x.info = ""
                }
            }
            if (!terminal) fail(id, x, translateError("Il download si è interrotto senza un risultato."))
        } catch (e: CancellationException) {
            withContext(NonCancellable) { cancelled(id, x); publish() } // Annulla pressed while waiting for the existing-file choice
        } catch (e: Exception) {
            fail(id, x, translateError(e.message ?: e.toString()))
        } finally {
            x.choice = null
            pump()
        }
    }

    private fun phaseLabel(kind: FormatKind, phase: Int) = when (kind) {
        FormatKind.VIDEO -> if (phase <= 1) "Video 1/2" else "Audio 2/2"
        FormatKind.AUTO_BEST -> if (phase <= 1) "Video" else "Audio"
        else -> ""
    }

    /** A database error must never stop the queue: log it, show a note on the row and go on. */
    private suspend fun <T> hist(x: Extra, block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        host.warn("history write failed: ${e::class.simpleName}: ${e.message}")
        x.note = MSG_HISTORY_FAILED
        null
    }

    private suspend fun done(id: Int, x: Extra, path: String, item: QueueItem, wallSeconds: Double) {
        x.speed = null; x.eta = null; x.phase = ""
        val verdict = host.verifyFile(path)
        if (verdict is FileVerdict.Blocked) {
            val moved = verdict.quarantinePath
            queue.finish(id, QueueStatus.BLOCKED, MSG_BLOCKED, filePath = moved.orEmpty())
            if (x.historyId != 0L) hist(x) { history.update(x.historyId, "blocked", moved, errorMessage = MSG_BLOCKED) }
            return
        }
        val localSize = host.fileSize(path) // Android: right after publishing, the gallery may not know the size yet (or reports a stale one)
        val final = host.publish(path)
        x.size = localSize.takeIf { it > 0 } ?: host.fileSize(final)
        queue.finish(id, QueueStatus.DONE, filePath = final)
        if (x.historyId != 0L) hist(x) { history.update(x.historyId, "completed", final, x.size) }
        learnSpeed(item, x.size, wallSeconds)
        host.onFinished(queue.get(id)?.title.orEmpty())
    }

    /** Remembers the real speed (moving average); a speed limit, a section or a small file would make it meaningless. */
    private suspend fun learnSpeed(item: QueueItem, bytes: Long, wallSeconds: Double) {
        val o = item.options
        if (o.limitMBps != null || o.hasSection || bytes < 1_000_000 || wallSeconds <= 0) return
        val v = blendSpeed(speed.value, bytes / wallSeconds)
        speed.value = v
        try { settings.setSpeedDownload(v) } catch (e: CancellationException) { throw e } catch (e: Exception) { host.warn("speed not saved: ${e::class.simpleName}") }
    }

    private suspend fun fail(id: Int, x: Extra, error: UserError) {
        x.detail = error.detail; x.speed = null; x.eta = null
        queue.finish(id, QueueStatus.FAILED, error.message)
        if (x.historyId != 0L) hist(x) { history.update(x.historyId, "failed", errorMessage = error.message) }
    }

    private suspend fun cancelled(id: Int, x: Extra) {
        if (queue.get(id)?.status?.isFinished == true) return // a result that already arrived wins over a late cancel
        x.speed = null; x.eta = null
        interruptMessage?.let { fail(id, x, UserError(it, "")); return }
        queue.finish(id, QueueStatus.CANCELLED, "Annullato")
        if (x.historyId != 0L) hist(x) { history.update(x.historyId, "cancelled") }
    }

    fun cancel(id: Int) {
        scope.launch(serial) {
            val running = queue.cancel(id)
            if (running) {
                val x = extras[id]
                if (x?.choice == null) engine.cancel(id)
                // Also cancel the job: before the process is registered engine.cancel does nothing; flow cancellation kills the tree and cleans partials.
                x?.job?.cancel()
            }
            publish()
        }
    }

    fun hasActiveWork() = analysis.value == Analysis.Running || items.value.any { !it.item.status.isFinished }

    /** The system stopped the background work: running downloads end as failed with [message] (Riprova is offered). */
    suspend fun interruptAll(message: String) {
        interruptMessage = message
        try { cancelAll() } finally { interruptMessage = null }
    }

    @Volatile private var interruptMessage: String? = null

    /** Window close: stops every running download (queued ones are dropped) and waits until their cleanup is done. */
    suspend fun cancelAll() {
        if (analysis.value == Analysis.Running) cancelAnalysis()
        val jobs = withContext(serial) {
            val running = queue.cancelAll()
            publish()
            running.mapNotNull { extras[it]?.job }
        }
        jobs.forEach { it.cancel() }
        jobs.joinAll()
    }

    /** "Esiste già": true = Sostituisci, false = Tieni entrambi. */
    fun resolveConflict(id: Int, replace: Boolean) {
        scope.launch(serial) { extras[id]?.choice?.complete(replace); extras[id]?.let { it.choice = null }; publish() }
    }

    fun remove(id: Int) { scope.launch(serial) { queue.remove(id); extras.remove(id); publish() } }

    fun clearFinished() {
        scope.launch(serial) {
            val gone = queue.items().filter { it.status.isFinished }.map { it.id }
            queue.clearFinished(); gone.forEach { extras.remove(it) }; publish()
        }
    }

    fun open(path: String) = host.openFile(path)
    fun showInFolder(path: String) = host.showInFolder(path)
    fun openQuarantine() = host.openQuarantine()

    /** Menu "Aggiorna motore di download": the result shows in the same status line as the daily update. */
    fun updateEngine() {
        scope.launch(serial) {
            updateNote.value = "Aggiorno il motore di download…"
            val r = engine.update()
            updateNote.value = when {
                r.error != null -> "Non sono riuscito ad aggiornare il motore di download: continuo con la versione già installata."
                r.updated -> "Motore di download aggiornato alla versione ${r.after}."
                else -> "Il motore di download è già aggiornato."
            }
        }
    }
}

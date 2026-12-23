package it.uvd.app.ui.download

import androidx.compose.ui.test.*
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import it.uvd.app.App
import it.uvd.app.auth.AuthChoice
import it.uvd.app.auth.Browser
import it.uvd.app.auth.DefaultBrowserDetector
import it.uvd.app.auth.Os
import it.uvd.app.core.FormatKind
import it.uvd.app.core.QueueStatus
import it.uvd.app.core.VideoFormat
import it.uvd.app.core.VideoMetadata
import it.uvd.app.core.translateError
import it.uvd.app.db.AppDatabase
import it.uvd.app.db.AppSettings
import it.uvd.app.db.openAppDb
import it.uvd.app.engine.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import java.io.File
import java.nio.file.Files
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

private val FMT = listOf(
    VideoFormat("22", "mp4", "720p", 720, 1280, 118_000_000, "avc1", "mp4a", kind = FormatKind.MUXED, isMuxed = true, isAudio = true),
    VideoFormat("bestaudio/best", "mp3", "Solo Audio", isVideo = false, isAudio = true, kind = FormatKind.AUDIO_EXTRACT),
)
val META = VideoMetadata("abc", "Clip di prova", "https://example.com/v?pwd=secret", "Web", 754, "Autore", null, null, FMT)

class FakeEngine : VideoEngine {
    val requests = CopyOnWriteArrayList<DownloadRequest>()
    val channels = ConcurrentHashMap<Int, Channel<DownloadEvent>>()
    var analyzeError: EngineException? = null
    var meta = META
    /** When set, analyze waits for it (lets a test act while the analysis is still running). */
    var gate: kotlinx.coroutines.CompletableDeferred<Unit>? = null
    val pageStarts = CopyOnWriteArrayList<Int>()
    var pages: (Int) -> List<it.uvd.app.core.PlaylistEntry> = { emptyList() }
    override suspend fun playlistPage(url: String, start: Int, auth: AuthOptions?): List<it.uvd.app.core.PlaylistEntry> { pageStarts += start; return pages(start) }
    val auths = CopyOnWriteArrayList<AuthOptions?>()
    /** Raised only while a browser's cookies are asked for. */
    var browserError: EngineException? = null
    override suspend fun analyze(url: String, auth: AuthOptions?): AnalysisResult {
        auths += auth
        gate?.await()
        if (auth is AuthOptions.Browser) browserError?.let { throw it }
        return analyzeError?.let { throw it } ?: AnalysisResult(meta)
    }
    override fun download(request: DownloadRequest): Flow<DownloadEvent> = flow {
        val ch = Channel<DownloadEvent>(Channel.UNLIMITED).also { channels[request.id] = it }
        requests += request
        for (e in ch) { emit(e); if (e is DownloadEvent.Done || e is DownloadEvent.Failed || e is DownloadEvent.Cancelled) break }
    }
    override suspend fun cancel(id: Int) { channels[id]?.trySend(DownloadEvent.Cancelled) }
    override suspend fun version() = "1"
    override suspend fun update() = UpdateResult("1", "1")
    fun send(id: Int, e: DownloadEvent) { channels[id]!!.trySend(e) }
}

class FakeHost(var names: List<String> = emptyList()) : DownloadHost {
    var forgotten = 0
    override fun forgetCookies() { forgotten++ }
    override val os = Os.Linux
    override val detector = DefaultBrowserDetector { Browser.Firefox }
    override fun defaultDir() = "/videos"
    override suspend fun pickFolder(current: String): String? = null
    var pickFails = false
    var loginPath: String? = null
    override var siteLogins: List<it.uvd.app.auth.SiteLogin> = emptyList()
    override suspend fun loginToSite(site: it.uvd.app.auth.SiteLogin) = loginPath
    override suspend fun pickCookiesFile(): String? = if (pickFails) error("boom") else null
    override fun fileNames(dir: String) = names
    /** Android-like: the file moves to the gallery, whose size is not known yet right after the move. */
    var gallery = false
    override fun fileSize(path: String) = if (path.startsWith("content://")) 0L else 90_000_000L
    override suspend fun publish(path: String) = if (gallery) "content://media/1" else path
    override fun openFile(path: String) = true
}

class FakeSetup(var ready: Boolean, var events: List<SetupEvent>) : EngineSetup {
    override fun isReady() = ready
    override fun install(): Flow<SetupEvent> = flowOf(*events.toTypedArray())
}

@OptIn(ExperimentalTestApi::class)
class DownloadStateTest {
    private val dir = Files.createTempDirectory("uvd-dl").toFile()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val db: AppDatabase = openAppDb(File(dir, "t.db").absolutePath)
    private val engine = FakeEngine()
    private val host = FakeHost()

    @AfterTest fun tearDown() { runBlocking { scope.coroutineContext[kotlinx.coroutines.Job]!!.cancelAndJoin() }; db.close(); dir.deleteRecursively() }

    private fun state(setup: EngineSetup? = null, max: Int? = null): DownloadState {
        max?.let { runBlocking { AppSettings(db.settings()).setMaxConcurrentDownloads(it) } }
        return DownloadState(scope, engine, db.history(), AppSettings(db.settings()), host, setup).also { runBlocking { it.loaded.join() } }
    }

    private fun until(what: String = "condition", cond: () -> Boolean) {
        val end = System.currentTimeMillis() + 5000
        while (!cond()) { check(System.currentTimeMillis() < end) { "timeout: $what" }; Thread.sleep(10) }
    }

    private fun DownloadState.analyzed(): DownloadState { setLink("https://example.com/v?pwd=secret"); analyze(); until("analysis") { analysis.value is Analysis.Ready }; return this }
    private fun DownloadState.item(i: Int) = items.value[i]
    private fun history() = runBlocking { db.history().list(50) }

    @Test fun analyzeShowsQualityListAndFirstIsSelected() {
        val s = state().analyzed()
        assertEquals("22", s.selectedFormat.value)
        assertEquals(2, (s.analysis.value as Analysis.Ready).meta.formats.size)
        until("settings") { s.dir.value == "/videos" && s.auth.value == AuthChoice.FromBrowser(Browser.Firefox) }
    }

    @Test fun invalidLinkAndEngineErrorAreInline() {
        val s = state(); s.setLink("ftp://x"); s.analyze()
        assertIs<Analysis.Error>(s.analysis.value)
        engine.analyzeError = EngineException(translateError("Private video"))
        s.setLink("https://example.com/v"); s.analyze(); until { s.analysis.value is Analysis.Error }
        assertTrue((s.analysis.value as Analysis.Error).message.contains("privato"))
    }

    @Test fun scaricaAlwaysQueuesAndRespectsMaxSimultaneous() {
        val s = state(max = 1).analyzed()
        s.downloadSelected(); s.downloadSelected()
        until { s.items.value.size == 2 && engine.requests.size == 1 }
        assertEquals(listOf(QueueStatus.RUNNING, QueueStatus.QUEUED), s.items.value.map { it.item.status })
        engine.send(1, DownloadEvent.Done("/videos/a.mp4"))
        until("second starts") { engine.requests.size == 2 }
        assertEquals(QueueStatus.DONE, s.item(0).item.status); assertEquals(90_000_000L, s.item(0).sizeBytes)
    }

    @Test fun sizeIsReadBeforeTheFileMovesToTheGallery() {
        host.gallery = true
        val s = state().analyzed()
        s.downloadSelected(); until { engine.requests.size == 1 }
        engine.send(1, DownloadEvent.Done("/videos/a.mp4"))
        until("done") { s.item(0).item.status == QueueStatus.DONE }
        assertEquals(90_000_000L, s.item(0).sizeBytes); assertEquals("content://media/1", s.item(0).item.filePath)
        until("history") { history().single().fileSize == 90_000_000L }
    }

    @Test fun queuedCountShowsRightAfterScarica() = runComposeUiTest {
        val s = state().analyzed()
        setContent { it.uvd.app.App(dark = false, download = s) }
        onNodeWithText("Aggiunge alla lista dei download").assertExists()
        s.downloadSelected()
        waitUntil(timeoutMillis = 5000) { onAllNodesWithText("In lista: 1 in corso o in attesa").fetchSemanticsNodes().isNotEmpty() }
    }

    private fun downloadWithClock(limit: Int? = null, section: Boolean = false): DownloadState {
        val s = state().analyzed()
        val clock = kotlin.time.TestTimeSource(); s.timeSource = clock
        limit?.let { s.setLimit(it) }
        if (section) { s.sectionFrom.value = "0:10"; s.sectionTo.value = "0:20" }
        s.downloadSelected(); until { engine.channels.containsKey(1) }
        clock += kotlin.time.Duration.parse("PT10S")
        engine.send(1, DownloadEvent.Done("/videos/a.mp4"))
        until("done") { s.items.value.firstOrNull()?.item?.status == QueueStatus.DONE }
        return s
    }

    @Test fun learnsDownloadSpeedAndKeepsAMovingAverage() {
        val s = downloadWithClock()
        until("speed") { s.speed.value != null }
        assertEquals(9_000_000.0, s.speed.value!!, 0.001) // 90 MB in 10 s
        assertEquals(9_000_000.0, runBlocking { AppSettings(db.settings()).speedDownload() }!!, 0.001)
    }

    @Test fun speedIsNotLearnedWithALimitOrASection() {
        assertEquals(null, downloadWithClock(limit = 2).speed.value)
        assertEquals(null, runBlocking { AppSettings(db.settings()).speedDownload() })
    }

    @Test fun progressIsShownAndHistoryRowsAreWritten() {
        val s = state().analyzed(); s.downloadSelected()
        until { engine.channels.containsKey(1) }
        engine.send(1, DownloadEvent.Progress(42.0, "1.8MiB/s", "01:12", 1))
        until("progress") { s.items.value.firstOrNull()?.item?.percent == 42.0 }
        assertEquals("01:12", s.item(0).eta)
        assertEquals("in_progress", history().single().status)
        assertEquals("https://example.com/v?pwd=***", history().single().url); assertEquals("22", history().single().formatId)
        engine.send(1, DownloadEvent.Done("/videos/a.mp4"))
        until("completed") { history().single().status == "completed" }
        assertEquals("/videos/a.mp4", history().single().filePath); assertEquals(90_000_000L, history().single().fileSize)
    }

    @Test fun failureShowsMessageAndRetryItemRequeues() {
        val s = state().analyzed(); s.downloadSelected(); until { engine.channels.containsKey(1) }
        engine.send(1, DownloadEvent.Failed(translateError("ERROR: Private video")))
        until("failed") { s.items.value.firstOrNull()?.item?.status == QueueStatus.FAILED }
        assertTrue(s.item(0).item.message.contains("privato")); assertTrue(s.item(0).detail.isNotEmpty())
        assertEquals("failed", history().single().status)
        s.retryItem(s.item(0).item.id)
        until("retry runs") { engine.requests.size == 2 }
        assertEquals(1, s.items.value.size); assertEquals("22", engine.requests[1].formatId)
    }

    private fun DownloadState.failAttempt(n: Int, raw: String) {
        until("attempt $n") { engine.requests.size == n }
        engine.send(1, DownloadEvent.Failed(translateError(raw)))
    }

    private val tooMany = "ERROR: unable to download video data: HTTP Error 429: Too Many Requests"

    @Test fun rateLimitWaits30Then60Then120AndShowsIt() {
        engine.meta = META.copy(webpageUrl = "https://www.youtube.com/watch?v=abc")
        val s = state().analyzed()
        val waits = CopyOnWriteArrayList<Pair<Long, String>>()
        s.pause = { secs -> waits += secs to s.item(0).info }
        s.downloadSelected()
        for (n in 1..3) s.failAttempt(n, tooMany)
        s.failAttempt(4, tooMany) // the 4th failure ends the item
        until("failed") { s.items.value.firstOrNull()?.item?.status == QueueStatus.FAILED }
        assertEquals(
            listOf(
                30L to "YouTube chiede di rallentare: riprovo tra 30 secondi",
                60L to "YouTube chiede di rallentare: riprovo tra 1 minuto",
                120L to "YouTube chiede di rallentare: riprovo tra 2 minuti",
            ), waits.toList(),
        )
        assertEquals(4, engine.requests.size)
        assertEquals("", s.item(0).info)
        assertTrue(s.item(0).item.message.contains("429"))
    }

    @Test fun rateLimitOnAnotherSiteSaysSito() {
        val s = state().analyzed()
        val texts = CopyOnWriteArrayList<String>()
        s.pause = { texts += s.item(0).info }
        s.downloadSelected(); s.failAttempt(1, tooMany)
        until("wait") { texts.size == 1 }
        assertEquals("Il sito chiede di rallentare: riprovo tra 30 secondi", texts[0])
    }

    @Test fun cancelDuringTheRateLimitWaitEndsTheItem() {
        val s = state().analyzed()
        val inWait = kotlinx.coroutines.CompletableDeferred<Unit>()
        s.pause = { inWait.complete(Unit); kotlinx.coroutines.awaitCancellation() }
        s.downloadSelected(); s.failAttempt(1, tooMany)
        runBlocking { inWait.await() }
        s.cancel(1)
        until("cancelled") { s.items.value.firstOrNull()?.item?.status == QueueStatus.CANCELLED }
        assertEquals(1, engine.requests.size)
    }

    @Test fun subtitleOnlyFailureRelaunchesOnceWithoutSubtitles() {
        engine.meta = META.copy(subtitleLangs = listOf("it"))
        val s = state().analyzed()
        s.setSubPref("it")
        s.pause = { error("a subtitle failure must not wait") }
        s.downloadSelected()
        until("first") { engine.requests.size == 1 }
        assertEquals("it", engine.requests[0].options.subLang)
        s.failAttempt(1, "ERROR: Unable to download video subtitles for 'it': HTTP Error 429: Too Many Requests")
        until("second") { engine.requests.size == 2 }
        assertEquals(null, engine.requests[1].options.subLang)
        engine.send(1, DownloadEvent.Done("/videos/a.mp4"))
        until("done") { s.items.value.firstOrNull()?.item?.status == QueueStatus.DONE }
        assertEquals("Scaricato senza sottotitoli: YouTube li ha bloccati, riprova più tardi se ti servono", s.item(0).info)
        assertEquals(1, history().size)
    }

    @Test fun videoErrorIsUnchangedAndTheSubtitleRelaunchHappensOnlyOnce() {
        engine.meta = META.copy(subtitleLangs = listOf("it"))
        val s = state().analyzed(); s.setSubPref("it")
        s.pause = { error("no wait expected") }
        s.downloadSelected()
        s.failAttempt(1, "ERROR: Private video")
        until("failed") { s.items.value.firstOrNull()?.item?.status == QueueStatus.FAILED }
        assertEquals(1, engine.requests.size); assertEquals("", s.item(0).info)
    }

    private val unsafeExt = "ERROR: The extracted extension ('v1626879180') is unusual and will be skipped for safety reasons."

    @Test fun unsafeExtensionRelaunchesOnceWithoutCover() {
        val s = state().analyzed()
        s.pause = { error("must not wait") }
        s.downloadSelected()
        until("first") { engine.requests.size == 1 }
        assertTrue(engine.requests[0].options.embedThumbnail)
        s.failAttempt(1, unsafeExt)
        until("second") { engine.requests.size == 2 }
        assertFalse(engine.requests[1].options.embedThumbnail)
        engine.send(1, DownloadEvent.Done("/videos/a.mp4"))
        until("done") { s.items.value.firstOrNull()?.item?.status == QueueStatus.DONE }
        assertEquals("Scaricato senza copertina: il sito la manda in un formato non sicuro.", s.item(0).info)
    }

    @Test fun unsafeExtensionFailingAgainEndsWithTheMessage() {
        val s = state().analyzed()
        s.downloadSelected()
        s.failAttempt(1, unsafeExt)
        until("second") { engine.requests.size == 2 }
        s.failAttempt(2, unsafeExt)
        until("failed") { s.items.value.firstOrNull()?.item?.status == QueueStatus.FAILED }
        assertEquals(2, engine.requests.size)
        assertTrue(s.item(0).item.message.contains("estensione strana"))
    }

    @Test fun cancelRunningDownload() {
        val s = state().analyzed(); s.downloadSelected(); until { engine.channels.containsKey(1) }
        s.cancel(1)
        until("cancelled") { s.items.value.firstOrNull()?.item?.status == QueueStatus.CANCELLED }
        until("history") { history().single().status == "cancelled" }
    }

    @Test fun retryFromHistoryAnalysesFirstThenEnqueuesWithSameFormat() {
        val s = state()
        val e = it.uvd.app.db.HistoryEntry(title = "Old", url = "https://example.com/o", platform = "Web", formatId = "137+bestaudio", status = "failed", createdAt = 1)
        s.retry(e)
        until { engine.requests.size == 1 }
        assertEquals("137+bestaudio", engine.requests[0].formatId); assertEquals(FormatKind.VIDEO, engine.requests[0].kind)
        assertEquals("abc", engine.requests[0].videoId) // from the analysis
        until("tick") { s.retryTick.value == 1 }
    }

    @Test fun existingFileAsksThenKeepsBothOrReplaces() {
        host.names = listOf("Clip di prova [abc].mp4")
        val s = state().analyzed(); s.downloadSelected()
        until("conflict") { s.items.value.firstOrNull()?.conflict == true }
        assertTrue(engine.requests.isEmpty())
        s.resolveConflict(1, false)
        until { engine.requests.size == 1 }
        assertEquals(" (1)", engine.requests[0].nameSuffix); assertEquals(false, engine.requests[0].overwrite)
        s.downloadSelected(); until("conflict 2") { s.items.value.getOrNull(1)?.conflict == true }
        s.resolveConflict(2, true); until { engine.requests.size == 2 }
        assertTrue(engine.requests[1].overwrite)
    }

    @Test fun firstStartInstallerBlocksAnalyzeUntilReadyAndCanRetry() {
        val setup = FakeSetup(false, listOf(SetupEvent.Progress("yt-dlp", 0.5), SetupEvent.Failed("Rete assente")))
        val s = state(setup); s.setLink("https://example.com/v")
        until("failed") { s.engineStatus.value is EngineStatus.Failed }
        s.analyze(); assertEquals(Analysis.Idle, s.analysis.value)
        setup.ready = true; setup.events = listOf(SetupEvent.Ready)
        s.startSetup(); until("ready") { s.engineStatus.value == EngineStatus.Ready }
    }

    private fun ComposeUiTest.waitText(t: String) = waitUntil(timeoutMillis = 5000) { onAllNodesWithText(t, substring = true).fetchSemanticsNodes().isNotEmpty() }

    @Test fun installerPanelIsShown() = runComposeUiTest {
        val s = state(FakeSetup(false, listOf(SetupEvent.Failed("Rete assente"))))
        setContent { App(dark = false, download = s) }
        waitText("Non sono riuscito a preparare il motore di download")
        onNodeWithText("Riprova").assertExists()
    }

    @Test fun failedRowShowsMessageDetailsAndRetry() = runComposeUiTest {
        val s = state().analyzed(); s.downloadSelected(); until { engine.channels.containsKey(1) }
        setContent { App(dark = false, download = s) }
        engine.send(1, DownloadEvent.Failed(translateError("ERROR: Private video")))
        waitText("è privato"); onNodeWithText("Riprova").assertExists(); onNodeWithText("Rimuovi").assertExists()
        onNodeWithText("Mostra dettagli").performClick(); waitText("Private video")
    }

    @Test fun sharedLinkReplacesRunningAnalysisAndNeverEnqueues() {
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>(); engine.gate = gate
        val s = state(); s.setLink("https://example.com/old"); s.analyze(); until("running") { s.analysis.value == Analysis.Running }
        s.analyzeShared("https://example.com/new")
        assertEquals("https://example.com/new", s.link.value)
        until("running again") { s.analysis.value == Analysis.Running }
        gate.complete(Unit)
        until("ready") { s.analysis.value is Analysis.Ready }
        assertTrue(s.items.value.isEmpty()); assertTrue(engine.requests.isEmpty())
    }

    @Test fun sharedLinkWaitsForEngineSetup() {
        val go = kotlinx.coroutines.CompletableDeferred<Unit>()
        var ready = false
        val setup = object : EngineSetup {
            override fun isReady() = ready
            override fun install() = flow { go.await(); ready = true; emit(SetupEvent.Ready) }
        }
        val s = state(setup); until("installing") { s.engineStatus.value is EngineStatus.Installing }
        s.analyzeShared("https://example.com/new")
        Thread.sleep(100); assertEquals(Analysis.Idle, s.analysis.value)
        go.complete(Unit)
        until("analysed after setup") { s.analysis.value is Analysis.Ready }
        assertTrue(s.items.value.isEmpty())
    }

    @Test fun leavingCookiesFileForgetsItButKeepingItDoesNot() {
        val s = state(); until("start sweep") { host.forgotten >= 1 } // saved choice is not a cookies file: any old copy goes
        val base = host.forgotten
        s.setAuth(AuthChoice.CookiesFile("/p/cookies.txt")); Thread.sleep(100); assertEquals(base, host.forgotten)
        s.setAuth(AuthChoice.None); until("forgotten") { host.forgotten > base }
    }

    @Test fun interruptAllMarksRunningDownloadsAsFailedWithTheMessage() {
        val s = state().analyzed(); s.downloadSelected(); until { engine.channels.containsKey(1) }
        runBlocking { s.interruptAll("Interrotto dal sistema") }
        until("failed") { s.item(0).item.status == QueueStatus.FAILED }
        assertEquals("Interrotto dal sistema", s.item(0).item.message)
    }

    @Test fun failedCookiesPickShowsAMessageInsteadOfCrashing() {
        host.pickFails = true
        val s = state(); s.pickCookies()
        until("notice") { s.notice.value != null }; assertTrue(s.auth.value !is AuthChoice.CookiesFile)
    }

    @Test fun siteLoginSelectsTheCookiesFileLikeAPickedOne() {
        host.loginPath = "/priv/cookies.txt"
        val s = state(); s.loginToSite(it.uvd.app.auth.SITE_LOGINS.first())
        until("auth") { s.auth.value == AuthChoice.CookiesFile("/priv/cookies.txt") }
    }

    private val unreadable = EngineException(translateError("ERROR: could not find firefox cookies database in '/h'"))
    private fun savedBrowser() = runBlocking { AppSettings(db.settings()).browser() }

    @Test fun unreadableDetectedBrowserIsDroppedAndNotSaved() {
        engine.browserError = unreadable
        val s = state().analyzed()
        assertEquals(listOf(AuthOptions.Browser("firefox"), null), engine.auths.toList())
        assertEquals(AuthChoice.None, s.auth.value); assertEquals(null, savedBrowser())
    }

    @Test fun unreadableChosenBrowserKeepsTheError() {
        engine.browserError = unreadable
        val s = state(); s.setAuth(AuthChoice.FromBrowser(Browser.Firefox))
        s.setLink("https://example.com/v"); s.analyze(); until { s.analysis.value is Analysis.Error }
        assertEquals(1, engine.auths.size); assertEquals(AuthChoice.FromBrowser(Browser.Firefox), s.auth.value)
    }

    @Test fun historyRetryAlsoDropsTheUnreadableDetectedBrowser() {
        engine.browserError = unreadable
        state().retry(it.uvd.app.db.HistoryEntry(title = "Old", url = "https://example.com/o", platform = "Web", formatId = "22", status = "failed", createdAt = 1))
        until { engine.requests.size == 1 }
        assertEquals(null, engine.requests[0].auth)
    }

    @Test fun retryOfARedactedLinkFailsWithoutContactingTheSite() {
        val s = state()
        val id = runBlocking { db.history().insert(it.uvd.app.db.HistoryEntry(title = "Old", url = "https://example.com/o?pwd=***", platform = "Web", formatId = "22", status = "cancelled", createdAt = 1)) }
        s.retry(history().single())
        until("failed") { history().single().status == "failed" }
        assertEquals(id, history().single().id)
        assertEquals(MSG_REDACTED_LINK, history().single().errorMessage)
        assertTrue(engine.auths.isEmpty()); assertTrue(engine.requests.isEmpty())
    }

    @Test fun rowSaysAudioOnlyFromTheSecondStream() {
        engine.meta = META.copy(formats = listOf(VideoFormat("137+bestaudio", "mp4", "1080p", 1080, 1920, kind = FormatKind.VIDEO, isAudio = true)))
        val s = state().analyzed(); s.downloadSelected(); until { engine.channels.containsKey(1) }
        engine.send(1, DownloadEvent.Progress(10.0, null, null, 1))
        until("first") { s.item(0).item.percent == 10.0 }
        assertEquals("Video 1/2", s.item(0).phase)
        engine.send(1, DownloadEvent.Progress(20.0, null, null, 2))
        until("second") { s.item(0).item.percent == 20.0 }
        assertEquals("Audio 2/2", s.item(0).phase)
    }

    @Test fun playlistPresetsAreBestQualityOnRetry() {
        assertEquals(FormatKind.AUTO_BEST, inferKind(it.uvd.app.core.heightSelector(720)))
    }

    @Test fun blankOrRelativeFolderFallsBackToTheDefault() {
        val s = state().analyzed()
        for ((n, bad) in listOf("  ", "Video").withIndex()) {
            s.setDir(bad); s.downloadSelected()
            until { engine.requests.size == n + 1 }
            assertEquals("/videos", engine.requests[n].outputDir); assertEquals("/videos", s.dir.value)
        }
    }

    @Test fun sitesListStaysOpenWhenTheLayoutTurnsWide() = runComposeUiTest {
        host.siteLogins = it.uvd.app.auth.SITE_LOGINS
        val s = state()
        var wide by mutableStateOf(false)
        setContent { Box(Modifier.requiredSize(if (wide) 900.dp else 400.dp, 700.dp)) { App(dark = false, download = s, touch = true) } }
        onNodeWithText("Accesso con account", substring = true).performScrollTo().performClick()
        onNodeWithText("Accedi a un sito…").performScrollTo().performClick()
        val site = it.uvd.app.auth.SITE_LOGINS.first().name
        onNodeWithContentDescription(site).assertExists()
        wide = true
        waitForIdle()
        onNodeWithContentDescription(site).assertExists()
    }
}

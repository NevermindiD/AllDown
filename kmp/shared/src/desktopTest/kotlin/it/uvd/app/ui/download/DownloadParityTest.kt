package it.uvd.app.ui.download

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.foundation.layout.size
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.*
import it.uvd.app.App
import it.uvd.app.core.QueueStatus
import it.uvd.app.db.AppDatabase
import it.uvd.app.db.AppSettings
import it.uvd.app.db.openAppDb
import it.uvd.app.engine.*
import it.uvd.app.ui.CloseGuard
import it.uvd.app.ui.convert.ConvStatus
import it.uvd.app.ui.convert.ConvertState
import it.uvd.app.ui.convert.FakeConvertHost
import it.uvd.app.ui.convert.FakeConverter
import it.uvd.app.ui.history.FileOpener
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Engine whose process is never registered: cancel() has nothing to kill, like a cancel pressed during start-up. */
private class StuckEngine : VideoEngine {
    override suspend fun analyze(url: String, auth: AuthOptions?) = AnalysisResult(META)
    override fun download(request: DownloadRequest): Flow<DownloadEvent> = flow { awaitCancellation() }
    override suspend fun cancel(id: Int) {}
    override suspend fun version() = "1"
    override suspend fun update() = UpdateResult("1", "1")
}

private class ThumbHost(private val base: FakeHost, var result: () -> ImageBitmap?) : DownloadHost by base {
    val shown = mutableListOf<String>()
    override suspend fun thumbnail(url: String) = result()
    override fun showInFolder(path: String) = shown.add(path)
}

@OptIn(ExperimentalTestApi::class)
class DownloadParityTest {
    private val dir = Files.createTempDirectory("uvd-par").toFile()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val db: AppDatabase = openAppDb(File(dir, "t.db").absolutePath)
    private val engine = FakeEngine()

    @AfterTest fun tearDown() { runBlocking { scope.coroutineContext[Job]!!.cancelAndJoin() }; db.close(); dir.deleteRecursively() }

    private fun until(what: String = "condition", cond: () -> Boolean) {
        val end = System.currentTimeMillis() + 5000
        while (!cond()) { check(System.currentTimeMillis() < end) { "timeout: $what" }; Thread.sleep(10) }
    }

    private fun state(e: VideoEngine = engine, host: DownloadHost = FakeHost(), notice: String? = null) =
        DownloadState(scope, e, db.history(), AppSettings(db.settings()), host, startupNotice = notice).also { runBlocking { it.loaded.join() } }

    private fun DownloadState.analyzed(): DownloadState {
        setLink("https://example.com/v"); analyze(); until("analysis") { analysis.value is Analysis.Ready }; return this
    }

    @Test fun cancelBeforeProcessIsRegisteredEndsCancelled() {
        val s = state(StuckEngine()).analyzed(); s.downloadSelected()
        until("running") { s.items.value.firstOrNull()?.item?.status == QueueStatus.RUNNING && runBlocking { db.history().count() } == 1 }
        s.cancel(1)
        until("cancelled") { s.items.value.single().item.status == QueueStatus.CANCELLED }
        until("history") { runBlocking { db.history().list(5) }.singleOrNull()?.status == "cancelled" }
    }

    @Test fun simultaneousDownloadsChangeAtRuntimeAndArePersisted() {
        val s = state()
        s.setMaxConcurrent(1)
        until("applied") { runBlocking { AppSettings(db.settings()).maxConcurrentDownloads() } == 1 }
        s.analyzed(); s.downloadSelected(); s.downloadSelected()
        until("one running") { engine.requests.size == 1 }
        assertEquals(QueueStatus.QUEUED, s.items.value[1].item.status)
        s.setMaxConcurrent(2)
        until("second starts") { engine.requests.size == 2 }
        s.setMaxConcurrent(99); assertEquals(6, s.maxConcurrent.value)
        s.setMaxConcurrent(0); assertEquals(1, s.maxConcurrent.value)
    }

    @Test fun thumbnailLoadsAndFailureLeavesPlaceholder() {
        val bmp = ImageBitmap(2, 2)
        val ok = ThumbHost(FakeHost()) { bmp }
        val s = state(host = ok)
        engine.meta = META.copy(thumbnailUrl = "https://x/t.jpg")
        s.analyzed(); until("thumb") { s.thumbnail.value === bmp }
        ok.result = { throw java.io.IOException("boom") }
        s.analyze(); until("cleared") { s.thumbnail.value == null && s.analysis.value is Analysis.Ready }
        Thread.sleep(200); assertNull(s.thumbnail.value)
        ok.result = { null }
        s.analyze(); Thread.sleep(300); assertNull(s.thumbnail.value)
    }

    @Test fun showInFolderGoesToTheHost() {
        val h = ThumbHost(FakeHost()) { null }
        assertTrue(state(host = h).showInFolder("/videos/a.mp4")); assertEquals(listOf("/videos/a.mp4"), h.shown)
    }

    @Test fun closeGuardAsksOnlyWithWorkAndCancelsEverything() {
        val conv = FakeConverter()
        val src = File(dir, "a.mp4").apply { writeText("v") }.absolutePath
        val c = ConvertState(scope, conv, db.history(), AppSettings(db.settings()), FakeConvertHost(), object : FileOpener {
            override fun exists(path: String) = true; override fun open(path: String) = true; override fun showInFolder(path: String) = true
        })
        val s = state().analyzed()
        val guard = CloseGuard(s, c)
        assertFalse(guard.needsConfirm())
        s.downloadSelected(); s.downloadSelected(); until("dl running") { engine.channels.containsKey(1) }
        c.setFile(src); until("probe") { c.probe.value is it.uvd.app.ui.convert.Probe.Ready }
        c.setMode(it.uvd.app.ui.convert.ConvMode.Audio); c.convert(); until("conv running") { conv.channels.containsKey(1) }
        assertTrue(guard.needsConfirm())
        assertTrue(runBlocking { guard.cancelAll() })
        assertTrue(s.items.value.all { it.item.status == QueueStatus.CANCELLED })
        assertEquals(ConvStatus.Cancelled, c.items.value.single().status)
        assertFalse(guard.needsConfirm())
    }

    @Test fun closeGuardCountsARunningAnalysisAndCancelsIt() {
        val s = state(); s.setLink("https://example.com/v")
        engine.gate = kotlinx.coroutines.CompletableDeferred()
        val guard = CloseGuard(s, null)
        s.analyze(); until("analysis running") { s.analysis.value == Analysis.Running }
        assertTrue(guard.needsConfirm())
        assertTrue(runBlocking { guard.cancelAll() })
        assertEquals(Analysis.Idle, s.analysis.value)
        assertFalse(guard.needsConfirm())
    }

    @Test fun closeGuardWithNothingRunningDoesNotAsk() {
        assertFalse(CloseGuard(state(), null).needsConfirm())
    }

    @Test fun fixedCheckLineAndOneTimeNoticeAreShown() = runComposeUiTest {
        val s = state(notice = "La cronologia era danneggiata: l'ho messa da parte e ne ho creata una nuova.")
        setContent { App(dark = false, download = s) }
        onNodeWithText("Ogni file scaricato viene controllato: se non sembra un video valido viene messo da parte.").assertExists()
        onNodeWithTag("notice").assertExists()
        onNodeWithText("Ho capito").performClick()
        waitUntil(timeoutMillis = 5000) { onAllNodesWithTag("notice").fetchSemanticsNodes().isEmpty() }
    }

    @Test fun stepperChangesTheLimit() = runComposeUiTest {
        val s = state()
        setContent { App(dark = false, download = s) }
        waitUntil(timeoutMillis = 5000) { s.maxConcurrent.value == 2 }
        onNodeWithTag("max-more").performClick()
        waitUntil(timeoutMillis = 5000) { s.maxConcurrent.value == 3 }
        onNodeWithTag("max-less").performClick(); onNodeWithTag("max-less").performClick()
        waitUntil(timeoutMillis = 5000) { s.maxConcurrent.value == 1 }
    }

    @Test fun phoneListHeaderStaysOnOneLineWhenSvuotaAppears() = runComposeUiTest {
        val s = state().analyzed(); s.downloadSelected()
        until("started") { engine.channels.containsKey(1) }
        engine.send(1, DownloadEvent.Done(File(dir, "a.mp4").path))
        until("done") { s.items.value.singleOrNull()?.item?.status == QueueStatus.DONE }
        setContent {
            androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.size(androidx.compose.ui.unit.DpSize(360.dp, 780.dp))) {
                DownloadList(s, wide = false)
            }
        }
        onNodeWithText("Svuota").assertExists()
        val h = onNodeWithText("1 in lista").fetchSemanticsNode().size.height
        assertTrue(h < 80, "header text squeezed into a column: $h px tall")
    }

    @Test fun phoneConflictButtonsStayOnOneLine() = runComposeUiTest {
        val s = state(host = FakeHost(listOf("Clip di prova [abc].mp4"))).analyzed(); s.downloadSelected()
        until("conflict") { s.items.value.firstOrNull()?.conflict == true }
        setContent {
            androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.size(androidx.compose.ui.unit.DpSize(360.dp, 780.dp))) { DownloadList(s, wide = false) }
        }
        val keep = onNodeWithText("Tieni entrambi").fetchSemanticsNode().size.height
        val replace = onNodeWithText("Sostituisci").fetchSemanticsNode().size.height
        assertEquals(replace, keep, "\"Tieni entrambi\" wrapped onto two lines")
    }
}

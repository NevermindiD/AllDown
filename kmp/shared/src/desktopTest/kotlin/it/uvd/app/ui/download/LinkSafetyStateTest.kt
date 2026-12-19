package it.uvd.app.ui.download

import androidx.compose.ui.test.*
import it.uvd.app.App
import it.uvd.app.core.MSG_NON_VIDEO
import it.uvd.app.core.MSG_UNKNOWN_SITE
import it.uvd.app.core.QueueStatus
import it.uvd.app.db.AppDatabase
import it.uvd.app.db.AppSettings
import it.uvd.app.db.HistoryEntry
import it.uvd.app.db.openAppDb
import it.uvd.app.engine.EngineException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** "Analizza" as a security gate: the Scarica button, the retry path and the "Controlli di sicurezza" box. */
@OptIn(ExperimentalTestApi::class)
class LinkSafetyStateTest {
    private val dir = Files.createTempDirectory("uvd-safe").toFile()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val db: AppDatabase = openAppDb(File(dir, "t.db").absolutePath)
    private val engine = FakeEngine()

    @AfterTest fun tearDown() { runBlocking { scope.coroutineContext[Job]!!.cancelAndJoin() }; db.close(); dir.deleteRecursively() }

    private fun state() = DownloadState(scope, engine, db.history(), AppSettings(db.settings()), FakeHost())
    private fun until(what: String = "condition", cond: () -> Boolean) {
        val end = System.currentTimeMillis() + 5000
        while (!cond()) { check(System.currentTimeMillis() < end) { "timeout: $what" }; Thread.sleep(10) }
    }
    private fun DownloadState.analyzed(url: String = "https://example.com/v"): DownloadState {
        setLink(url); analyze(); until("analysis") { analysis.value is Analysis.Ready }; return this
    }
    private fun history() = runBlocking { db.history().list(10) }
    private fun failedRow(): HistoryEntry = runBlocking {
        val e = HistoryEntry(title = "Old", url = "https://example.com/o", platform = "Web", formatId = "22", status = "failed", createdAt = 1)
        e.copy(id = db.history().insert(e))
    }

    @Test fun unknownSiteDownloadsOnlyAfterTheTick() {
        engine.meta = META.copy(extractor = "Generic")
        val s = state().analyzed()
        s.downloadSelected(); Thread.sleep(200)
        assertTrue(s.items.value.isEmpty() && engine.requests.isEmpty())
        s.confirmed.value = true; s.downloadSelected()
        until("request") { engine.requests.size == 1 }
    }

    @Test fun tickIsResetByANewAnalysis() {
        engine.meta = META.copy(extractor = "Generic")
        val s = state().analyzed(); s.confirmed.value = true
        s.analyze(); until("again") { s.analysis.value is Analysis.Ready && !s.confirmed.value }
    }

    @Test fun resultThatIsAProgramIsNeverDownloaded() {
        engine.meta = META.copy(extensions = listOf("exe"))
        val s = state().analyzed(); s.confirmed.value = true
        s.downloadSelected(); Thread.sleep(200)
        assertTrue(s.items.value.isEmpty() && engine.requests.isEmpty())
    }

    @Test fun programLinkIsRefusedBeforeAskingTheNetwork() {
        val s = state(); s.setLink("https://example.com/setup.EXE"); s.analyze()
        assertEquals(Analysis.Error(MSG_NON_VIDEO), s.analysis.value)
    }

    @Test fun cleanLinkDownloadsWithoutTick() {
        val s = state().analyzed(); s.downloadSelected(); until { engine.requests.size == 1 }
        until("history") { history().singleOrNull()?.videoId == "abc" } // new column filled
    }

    @Test fun retryBlockedLinkFailsTheRowAndStartsNothing() {
        engine.meta = META.copy(extensions = listOf("zip"))
        val s = state(); s.retry(failedRow())
        until("row error") { history().single().errorMessage == MSG_NON_VIDEO }
        assertEquals("failed", history().single().status)
        assertTrue(engine.requests.isEmpty() && s.items.value.isEmpty()); assertEquals(0, s.retryTick.value)
    }

    @Test fun retryOfProgramUrlFailsWithoutAnalysis() {
        val s = state(); val e = failedRow(); s.retry(e.copy(url = "https://example.com/a.msi"))
        until("row error") { history().single().errorMessage == MSG_NON_VIDEO }
    }

    @Test fun retryWhenAnalysisFailsPutsTheMessageOnTheRow() {
        engine.analyzeError = EngineException(it.uvd.app.core.UserError("Video non disponibile.", ""))
        val s = state(); s.retry(failedRow())
        until("row error") { history().single().errorMessage == "Video non disponibile." }
        assertTrue(engine.requests.isEmpty())
    }

    @Test fun retryOfUnknownSiteShowsTheAnalysisInsteadOfDownloading() {
        engine.meta = META.copy(extractor = "Generic")
        val s = state(); s.retry(failedRow())
        until("analysis shown") { s.analysis.value is Analysis.Ready && s.retryTick.value == 1 }
        assertEquals("https://example.com/o", s.link.value); assertEquals("22", s.selectedFormat.value)
        Thread.sleep(200); assertTrue(engine.requests.isEmpty())
        s.confirmed.value = true; s.downloadSelected(); until("request") { engine.requests.size == 1 }
    }

    @Test fun retryOfCleanLinkStillGoesThroughTheQueue() {
        val s = state(); s.retry(failedRow())
        until { engine.requests.size == 1 }
        assertEquals("abc", engine.requests[0].videoId); assertEquals(QueueStatus.RUNNING, s.items.value.single().item.status)
    }

    // ---- the box ----

    private fun ComposeUiTest.show(s: DownloadState, url: String = "https://example.com/v") {
        setContent { App(dark = false, download = s) }
        s.setLink(url); s.analyze()
        waitUntil(timeoutMillis = 5000) { onAllNodesWithTag("safety").fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun allPassedBoxIsOneLineThatOpens() = runComposeUiTest {
        show(state())
        onNodeWithText("Controlli di sicurezza superati").assertExists()
        onNodeWithText("Sito riconosciuto").assertDoesNotExist()
        onNodeWithTag("download-button").assertIsEnabled()
        onNodeWithTag("confirm-tick").assertDoesNotExist()
        onNodeWithText("Controlli di sicurezza superati").performClick()
        onNodeWithText("Sito riconosciuto").assertExists(); onNodeWithText("Connessione protetta (https)").assertExists()
        onNodeWithText("Controlli di sicurezza superati").performClick() // a second click closes it again
        onNodeWithText("Sito riconosciuto").assertDoesNotExist()
    }

    @Test fun unknownSiteBoxListsChecksAndTickEnablesTheButton() = runComposeUiTest {
        engine.meta = META.copy(extractor = "Generic", finalUrl = "https://other.org/v")
        val s = state(); show(s)
        onNodeWithText(MSG_UNKNOWN_SITE).assertExists(); onNodeWithText("Il link porta a: other.org").assertExists()
        onNodeWithText("Il nome del sito non imita altri siti").assertExists()
        onNodeWithTag("download-button").assertIsNotEnabled()
        onNodeWithTag("confirm-tick").performClick()
        onNodeWithTag("download-button").assertIsEnabled().performClick()
        waitUntil(timeoutMillis = 5000) { engine.requests.size == 1 }
    }

    @Test fun lookalikeAndHttpWarnAndBlockedHidesTheTick() = runComposeUiTest {
        val s = state(); show(s, "http://youtube.com.evil.xyz/v")
        onNodeWithText("Il nome del sito imita un sito noto: probabilmente è falso.").assertExists()
        onNodeWithText("Connessione non protetta (http): i dati possono essere alterati lungo la strada.").assertExists()
        onNodeWithTag("download-button").assertIsNotEnabled()
    }

    @Test fun blockedResultDisablesTheButtonAndOffersNoTick() = runComposeUiTest {
        engine.meta = META.copy(extensions = listOf("exe"))
        show(state())
        onNodeWithText(MSG_NON_VIDEO).assertExists()
        onNodeWithTag("download-button").assertIsNotEnabled()
        onNodeWithTag("confirm-tick").assertDoesNotExist()
    }
}

package it.uvd.app.ui.convert

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.*
import it.uvd.app.App
import it.uvd.app.db.AppDatabase
import it.uvd.app.db.AppSettings
import it.uvd.app.db.HistoryDao
import it.uvd.app.db.HistoryEntry
import it.uvd.app.db.openAppDb
import it.uvd.app.engine.ConvertEvent
import it.uvd.app.engine.ConvertRequest
import it.uvd.app.engine.MediaConverter
import it.uvd.app.ui.history.FileOpener
import it.uvd.app.ui.history.HistoryState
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
import kotlin.test.assertTrue

private class StuckConverter : MediaConverter {
    override fun convert(request: ConvertRequest): Flow<ConvertEvent> = flow { awaitCancellation() }
    override suspend fun cancel(id: Int) {}
}

private class Opener : FileOpener {
    override fun exists(path: String) = File(path).exists()
    override fun open(path: String) = true
    override fun showInFolder(path: String) = true
}

@OptIn(ExperimentalTestApi::class)
class ConvertParityTest {
    private val dir = Files.createTempDirectory("uvd-cpar").toFile()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val db: AppDatabase = openAppDb(File(dir, "t.db").absolutePath)
    private val src = File(dir, "ragu.mp4").apply { writeText("video") }.absolutePath

    @AfterTest fun tearDown() { runBlocking { scope.coroutineContext[Job]?.cancelAndJoin() }; db.close(); dir.deleteRecursively() }

    private fun until(what: String = "condition", c: () -> Boolean) {
        val end = System.currentTimeMillis() + 8000
        while (!c() && System.currentTimeMillis() < end) Thread.sleep(10)
        assertTrue(c(), "timeout: $what")
    }

    private fun state(conv: MediaConverter, dao: HistoryDao = db.history()) =
        ConvertState(scope, conv, dao, AppSettings(db.settings()), FakeConvertHost(), Opener())

    private fun ready(s: ConvertState) { s.setFile(src); until("probe") { s.probe.value is Probe.Ready } }

    @Test fun cancelBeforeFfmpegStartsEndsCancelledAndKeepsTheOldOutput() {
        File(dir, "ragu.mp3").writeText("old")
        val s = state(StuckConverter()); ready(s); s.setMode(ConvMode.Audio); s.convert(); s.resolveConflict(1, replace = true)
        until("running") { s.items.value.single().status == ConvStatus.Running }
        s.cancel(1)
        until("cancelled") { s.items.value.single().status == ConvStatus.Cancelled }
        until("history") { runBlocking { db.history().list(5) }.singleOrNull()?.status == "cancelled" }
        assertEquals("old", File(dir, "ragu.mp3").readText()) // ffmpeg never ran: the existing file is not ours to delete
    }

    @Test fun databaseFailureShowsRowMessageAndNeverSticksInRunning() {
        val broken = object : HistoryDao by db.history() {
            override suspend fun insert(entry: HistoryEntry): Long = throw IllegalStateException("disk full")
            override suspend fun update(id: Long, status: String, filePath: String?, fileSize: Long?, errorMessage: String?) = throw IllegalStateException("disk full")
        }
        val conv = FakeConverter()
        val s = state(conv, broken); ready(s); s.setMode(ConvMode.Audio); s.convert()
        until("request") { conv.requests.size == 1 }
        File(dir, "ragu.mp3").writeText("done")
        conv.send(1, ConvertEvent.Done(File(dir, "ragu.mp3").path))
        until("done") { s.items.value.single().status == ConvStatus.Done }
        assertEquals(1 to MSG_CONV_HISTORY_FAILED, s.rowMessage.value)
    }

    @Test fun enterInTheFileFieldStartsTheConversionWhenReady() = runComposeUiTest {
        val conv = FakeConverter()
        val s = state(conv)
        setContent { App(dark = false, convert = s) }
        onNodeWithTag("tab-Convert").performClick()
        onNode(hasContentDescription("File da convertire")).performTextInput(src)
        waitUntil(timeoutMillis = 8000) { s.probe.value is Probe.Ready }
        onNode(hasContentDescription("File da convertire")).performKeyInput { pressKey(Key.Enter) }
        waitUntil(timeoutMillis = 8000) { conv.requests.size == 1 }
    }

    @Test fun enterDoesNothingWhenNotReady() {
        val conv = FakeConverter(); val s = state(conv)
        s.onEnter(); Thread.sleep(100); assertTrue(conv.requests.isEmpty() && s.items.value.isEmpty())
    }

    @Test fun convertFromHistoryOpensTheConverterWithThatFile() = runComposeUiTest {
        val s = state(FakeConverter())
        runBlocking { db.history().insert(HistoryEntry(title = "Clip", url = "https://x", platform = "Web", filePath = src, status = "completed", createdAt = 1)) }
        val h = HistoryState(db.history(), scope, Opener(), onConvert = s::preselect, debounceMs = 0)
        setContent { App(dark = false, convert = s, history = h) }
        onNodeWithTag("tab-History").performClick()
        waitUntil(timeoutMillis = 8000) { onAllNodesWithContentDescription("Converti").fetchSemanticsNodes().isNotEmpty() }
        onAllNodesWithContentDescription("Converti").onFirst().performClick()
        waitUntil(timeoutMillis = 8000) { s.probe.value is Probe.Ready }
        assertEquals(src, s.file.value)
        waitUntil(timeoutMillis = 8000) { onAllNodesWithTag("convert").fetchSemanticsNodes().isNotEmpty() } // the Convertitore tab is showing
    }

    @Test fun rotatingThePhoneDoesNotJumpBackToTheConverter() = runComposeUiTest {
        val s = state(FakeConverter())
        runBlocking { db.history().insert(HistoryEntry(title = "Clip", url = "https://x", platform = "Web", filePath = src, status = "completed", createdAt = 1)) }
        val h = HistoryState(db.history(), scope, Opener(), onConvert = s::preselect, debounceMs = 0)
        val shown = androidx.compose.runtime.mutableStateOf(true)
        setContent { // dropping and re-adding the UI under a saveable holder is what a rotation does on Android
            val holder = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
            if (shown.value) holder.SaveableStateProvider("app") { App(dark = false, convert = s, history = h) }
        }
        onNodeWithTag("tab-History").performClick()
        waitUntil(timeoutMillis = 8000) { onAllNodesWithContentDescription("Converti").fetchSemanticsNodes().isNotEmpty() }
        onAllNodesWithContentDescription("Converti").onFirst().performClick()
        waitUntil(timeoutMillis = 8000) { onAllNodesWithTag("convert").fetchSemanticsNodes().isNotEmpty() }
        onNodeWithTag("tab-History").performClick()
        waitUntil(timeoutMillis = 8000) { onAllNodesWithTag("convert").fetchSemanticsNodes().isEmpty() }
        shown.value = false; waitForIdle(); shown.value = true; waitForIdle()
        onNodeWithTag("tab-History").assertExists()
        assertTrue(onAllNodesWithTag("convert").fetchSemanticsNodes().isEmpty(), "still on Cronologia after the restore")
    }

    @Test fun showMorePagesTheHistory() = runComposeUiTest {
        runBlocking { db.history().insertAll((1..60).map { HistoryEntry(title = "Voce $it", url = "https://x/$it", platform = "Web", status = "failed", createdAt = it.toLong()) }) }
        val h = HistoryState(db.history(), scope, Opener(), debounceMs = 0)
        setContent { App(dark = false, history = h) }
        onNodeWithTag("tab-History").performClick()
        waitUntil(timeoutMillis = 8000) { h.list.value?.hasMore == true }
        assertEquals(50, h.list.value!!.rows.size)
        onNodeWithText("Mostra altri").performScrollTo().performClick()
        waitUntil(timeoutMillis = 8000) { h.list.value?.rows?.size == 60 }
        assertEquals(false, h.list.value!!.hasMore)
    }
}

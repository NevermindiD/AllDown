package it.uvd.app.ui.download

import it.uvd.app.auth.Browser
import it.uvd.app.auth.DefaultBrowserDetector
import it.uvd.app.auth.Os
import it.uvd.app.core.FileVerdict
import it.uvd.app.core.MSG_BLOCKED
import it.uvd.app.core.MSG_HISTORY_FAILED
import it.uvd.app.core.MSG_NO_SPACE
import it.uvd.app.core.QueueStatus
import it.uvd.app.db.AppDatabase
import it.uvd.app.db.AppSettings
import it.uvd.app.db.openAppDb
import it.uvd.app.engine.DownloadEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private class SecHost : DownloadHost {
    var free: Long? = null
    var verdict: FileVerdict = FileVerdict.Ok
    val finished = mutableListOf<String>()
    val warnings = mutableListOf<String>()
    var quarantineOpened = 0
    override val os = Os.Linux
    override val detector = DefaultBrowserDetector { Browser.Firefox }
    override fun defaultDir() = "/videos"
    override suspend fun pickFolder(current: String): String? = null
    override suspend fun pickCookiesFile(): String? = null
    override fun fileNames(dir: String) = emptyList<String>()
    override fun fileSize(path: String) = 5L
    override fun openFile(path: String) = true
    override fun freeSpace(dir: String) = free
    override suspend fun verifyFile(path: String) = verdict
    override fun onFinished(title: String) { finished += title }
    override fun openQuarantine() = true.also { quarantineOpened++ }
    override fun warn(message: String) { warnings += message }
}

class SecurityStateTest {
    private val dir = Files.createTempDirectory("uvd-sec").toFile()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val db: AppDatabase = openAppDb(File(dir, "t.db").absolutePath)
    private val engine = FakeEngine()
    private val host = SecHost()

    @AfterTest fun tearDown() { runBlocking { scope.coroutineContext[kotlinx.coroutines.Job]!!.cancelAndJoin() }; runCatching { db.close() }; dir.deleteRecursively() }

    private fun state() = DownloadState(scope, engine, db.history(), AppSettings(db.settings()), host)
    private fun until(cond: () -> Boolean) {
        val end = System.currentTimeMillis() + 5000
        while (!cond()) { check(System.currentTimeMillis() < end) { "timeout" }; Thread.sleep(10) }
    }
    private fun DownloadState.start(): DownloadState {
        setLink("https://example.com/v"); analyze(); until { analysis.value is Analysis.Ready }; downloadSelected(); return this
    }
    private fun history() = runBlocking { db.history().list(10) }

    @Test fun notEnoughSpaceFailsTheRowBeforeDownloading() {
        host.free = 50L * 1024 * 1024
        val s = state().start()
        until { s.items.value.firstOrNull()?.item?.status == QueueStatus.FAILED }
        assertEquals(MSG_NO_SPACE, s.items.value[0].item.message)
        assertTrue(engine.requests.isEmpty())
        assertEquals("failed", history().single().status)
    }

    @Test fun enoughSpaceStartsAndNotifies() {
        host.free = 10_000_000_000
        val s = state().start()
        until { engine.channels.containsKey(1) }
        engine.send(1, DownloadEvent.Done("/videos/a.mp4"))
        until { s.items.value.firstOrNull()?.item?.status == QueueStatus.DONE }
        assertEquals(listOf("Clip di prova"), host.finished)
    }

    @Test fun blockedFileIsMarkedWithQuarantinePathAndNoNotification() {
        host.verdict = FileVerdict.Blocked("/q/x.mp4.quarantined")
        val s = state().start()
        until { engine.channels.containsKey(1) }
        engine.send(1, DownloadEvent.Done("/videos/a.mp4"))
        until { s.items.value.firstOrNull()?.item?.status == QueueStatus.BLOCKED }
        assertEquals(MSG_BLOCKED, s.items.value[0].item.message)
        until { history().single().status == "blocked" }
        assertEquals("/q/x.mp4.quarantined", history().single().filePath)
        s.openQuarantine(); assertEquals(1, host.quarantineOpened)
        assertTrue(host.finished.isEmpty())
    }

    @Test fun databaseErrorShowsRowNoteAndQueueKeepsGoing() {
        db.close()
        val s = state().start()
        until { engine.channels.containsKey(1) }
        engine.send(1, DownloadEvent.Done("/videos/a.mp4"))
        until { s.items.value.firstOrNull()?.item?.status == QueueStatus.DONE }
        assertEquals(MSG_HISTORY_FAILED, s.items.value[0].note)
        assertTrue(host.warnings.isNotEmpty())
        s.downloadSelected()
        until { engine.channels.containsKey(2) }
    }
}

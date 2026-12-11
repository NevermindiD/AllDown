package it.uvd.app.ui.download

import it.uvd.app.core.QueueStatus
import it.uvd.app.db.AppSettings
import it.uvd.app.db.openAppDb
import it.uvd.app.engine.EngineFiles
import it.uvd.app.engine.YtDlpEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Real network smoke through the state holder: runs only when UVD_SMOKE_DIR is set. Engine is installed in that folder if missing. */
class DownloadSmokeTest {
    @Test fun analyzeEnqueue144pDone() {
        val root = System.getenv("UVD_SMOKE_DIR") ?: return
        val files = EngineFiles(Path.of(root))
        val out = Files.createDirectories(Path.of(root, "out-state"))
        val db = openAppDb(Path.of(root, "state.db").toString())
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val s = DownloadState(scope, YtDlpEngine(files), db.history(), AppSettings(db.settings()), DesktopDownloadHost(), DesktopEngineSetup(files))
            fun until(what: String, ms: Long, c: () -> Boolean) { val end = System.currentTimeMillis() + ms; while (!c()) { check(System.currentTimeMillis() < end) { "timeout: $what" }; Thread.sleep(200) } }
            until("engine", 1_200_000) { s.engineStatus.value == EngineStatus.Ready }
            s.setDir(out.toString())
            s.setLink("https://www.youtube.com/watch?v=aqz-KE-bpKQ"); s.analyze()
            until("analysis", 120_000) { s.analysis.value !is Analysis.Running }
            val a = s.analysis.value as Analysis.Ready
            s.selectedFormat.value = a.meta.formats.first { it.height == 144 }.formatId
            s.downloadSelected()
            until("done", 240_000) { s.items.value.firstOrNull()?.item?.status?.isFinished == true }
            val v = s.items.value.single()
            assertEquals(QueueStatus.DONE, v.item.status, v.item.message + v.detail)
            assertTrue(Files.exists(Path.of(v.item.filePath)))
            val h = runBlocking { db.history().list(5) }.single()
            assertEquals("completed", h.status); assertTrue((h.fileSize ?: 0) > 0)
            Files.writeString(Path.of(root, "state-smoke-report.txt"), "${a.meta.title} ${h.formatId} ${h.filePath} ${h.fileSize}")
        } finally { scope.cancel(); db.close() }
    }
}

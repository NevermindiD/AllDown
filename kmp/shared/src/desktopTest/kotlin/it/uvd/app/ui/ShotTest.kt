package it.uvd.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.ImageComposeScene
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import androidx.compose.ui.unit.Density
import it.uvd.app.App
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import kotlin.test.Test

/** Writes PNGs to build/shots (or UVD_SHOTS_DIR) for a manual visual check. */
class ShotTest {
    private data class Shot(val name: String, val dark: Boolean, val w: Int, val h: Int, val font: Float = 1f)

    @Test
    fun renderScreens() {
        val dir = File(System.getenv("UVD_SHOTS_DIR") ?: "build/shots")
        dir.mkdirs()
        for ((name, dark, w, h, font) in listOf(
            Shot("scarica-light", false, 1100, 720), Shot("scarica-dark", true, 1100, 720), Shot("scarica-phone", false, 360, 780), Shot("scarica-font200", false, 1100, 720, 2f),
        )) {
            val dl = sampleDownloadState()
            val scene = ImageComposeScene(w, h, Density(1f, font)) { App(dark, download = dl, touch = w < 600) }
            val png = scene.render().encodeToData(EncodedImageFormat.PNG)!!.bytes
            scene.close()
            File(dir, "$name.png").writeBytes(png)
        }
        renderHistory(dir)
    }

    /** Scarica with an analysed link and three list items: done, failed, downloading 42%. */
    internal fun sampleDownloadState(): it.uvd.app.ui.download.DownloadState {
        val db = it.uvd.app.db.openAppDb(java.nio.file.Files.createTempFile("uvd-shot-dl", ".db").toString())
        val engine = it.uvd.app.ui.download.FakeEngine()
        val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Default)
        kotlinx.coroutines.runBlocking { it.uvd.app.db.AppSettings(db.settings()).setMaxConcurrentDownloads(3) }
        val s = it.uvd.app.ui.download.DownloadState(scope, engine, db.history(), it.uvd.app.db.AppSettings(db.settings()), it.uvd.app.ui.download.FakeHost(), null)
        fun until(c: () -> Boolean) { val end = System.currentTimeMillis() + 5000; while (!c() && System.currentTimeMillis() < end) Thread.sleep(10) }
        val fmts = listOf(
            it.uvd.app.core.VideoFormat("137+bestaudio", "mp4", "1080p", 1080, 1920, 214_000_000, "avc1", "none", kind = it.uvd.app.core.FormatKind.VIDEO),
            it.uvd.app.core.VideoFormat("22", "mp4", "720p", 720, 1280, 118_000_000, "avc1", "mp4a", kind = it.uvd.app.core.FormatKind.MUXED, isMuxed = true, isAudio = true),
            it.uvd.app.core.VideoFormat("bestaudio/best", "mp3", "Solo audio", filesize = 12_000_000, isVideo = false, isAudio = true, kind = it.uvd.app.core.FormatKind.AUDIO_EXTRACT),
        )
        fun meta(id: String, t: String) = it.uvd.app.core.VideoMetadata(id, t, "https://youtube.com/watch?v=$id", "YouTube", 754, "Cucina di Casa", null, null, fmts)
        val titles = listOf("Tutorial uncinetto: la base per principianti", "Reel del 14 marzo (Instagram)", "Intervista completa: Festival della Scienza 2025")
        titles.forEachIndexed { i, t ->
            engine.meta = meta("id$i", t)
            s.setLink("https://youtube.com/watch?v=id$i"); s.analyze(); until { s.analysis.value is it.uvd.app.ui.download.Analysis.Ready && (s.analysis.value as it.uvd.app.ui.download.Analysis.Ready).meta.id == "id$i" }
            s.selectedFormat.value = "22"; s.downloadSelected(); until { engine.channels.containsKey(i + 1) }
        }
        engine.send(1, it.uvd.app.engine.DownloadEvent.Done("/x/a.mp4"))
        engine.send(2, it.uvd.app.engine.DownloadEvent.Failed(it.uvd.app.core.translateError("ERROR: Private video")))
        engine.send(3, it.uvd.app.engine.DownloadEvent.Progress(42.0, "1.8 MB/s", "01:12", 0))
        until { s.items.value.size == 3 && s.items.value[2].item.percent == 42.0 && s.items.value[1].item.status.isFinished }
        engine.meta = meta("idx", "Come si prepara un vero ragù bolognese: ricetta passo passo")
        s.setLink("https://youtube.com/watch?v=idx"); s.analyze()
        until { s.analysis.value is it.uvd.app.ui.download.Analysis.Ready && (s.analysis.value as it.uvd.app.ui.download.Analysis.Ready).meta.id == "idx" }
        s.selectedFormat.value = "22"
        Thread.sleep(300)
        return s
    }

    private data class Quad(val a: String, val b: Int, val c: Int, val d: Boolean)

    private fun renderHistory(dir: File) {
        val db = it.uvd.app.db.openAppDb(java.nio.file.Files.createTempFile("uvd-shot", ".db").toString())
        val day = 86_400_000L
        val t0 = 1_772_928_000_000L // 8 Mar 2026
        fun e(title: String, site: String, size: Long, status: String, d: Long) = it.uvd.app.db.HistoryEntry(
            title = title, url = "https://x", platform = site, fileSize = size, status = status, createdAt = t0 - d * day,
        )
        kotlinx.coroutines.runBlocking {
            db.history().insertAll(listOf(
                e("Come si prepara un vero ragÃ¹ bolognese: ricetta passo passo", "YouTube", 118_000_000, "completed", 0),
                e("Intervista completa: Festival della Scienza 2025", "Vimeo", 342_000_000, "completed", 1),
                e("Reel del 14 marzo", "Instagram", 0, "failed", 3),
                e("Tutorial uncinetto: la base per principianti", "YouTube", 86_000_000, "completed", 6),
                e("Concerto in piazza, Bologna 2025 (versione integrale)", "YouTube", 0, "cancelled", 9),
                e("Come montare una mensola senza forare male", "Vimeo", 64_000_000, "interrupted", 12),
            ))
        }
        val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Default)
        val state = it.uvd.app.ui.history.HistoryState(db.history(), scope, it.uvd.app.ui.history.PlatformFileOpener())
        kotlinx.coroutines.runBlocking { state.list.first { l -> l != null } }
        for ((name, w, h, wide) in listOf(Quad("history-light", 1100, 720, true), Quad("history-phone-portrait", 360, 780, false), Quad("history-phone-landscape", 780, 360, false))) {
            val scene = ImageComposeScene(w, h, Density(1f)) {
                UvdTheme(false) {
                    androidx.compose.runtime.CompositionLocalProvider(LocalUvdMetrics provides if (wide) UvdMetrics.Desktop else UvdMetrics.Touch) {
                        androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize().background(Uvd.colors.bg)) {
                            it.uvd.app.ui.history.HistoryScreen(state, wide) { m -> androidx.compose.material3.Text("Cronologia", m, Uvd.colors.tx, style = UvdType.screenTitle) }
                        }
                    }
                }
            }
            val png = scene.render().encodeToData(EncodedImageFormat.PNG)!!.bytes
            scene.close()
            File(dir, "$name.png").writeBytes(png)
        }
        kotlinx.coroutines.runBlocking { scope.coroutineContext[kotlinx.coroutines.Job]!!.cancelAndJoin() }; db.close()
    }
}

package it.uvd.app

import android.app.Application
import android.content.Intent
import android.util.Log
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import it.uvd.app.db.AppSettings
import it.uvd.app.db.openAppDb
import it.uvd.app.ui.AppMenu
import it.uvd.app.ui.convert.ConvertState
import it.uvd.app.ui.download.DownloadState
import it.uvd.app.ui.history.HistoryState
import it.uvd.app.core.redactText
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class Ui(val history: HistoryState, val download: DownloadState, val convert: ConvertState, val menu: AppMenu)

/** Owns the state holders (one instance for the whole process) so the Activity can be recreated, or closed, while work goes on. */
class UvdApp : Application() {
    // SupervisorJob + handler: a stray error in one task is logged (links redacted) and never stops running downloads.
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default + CoroutineExceptionHandler { _, e ->
        Log.e("UVD", "background error: ${e.javaClass.simpleName}: ${redactText(e.message.orEmpty())}")
    })
    val ui = MutableStateFlow<Ui?>(null)
    /** A link received from the share sheet, waiting for the screen to be ready. */
    @Volatile var pendingLink: String? = null

    override fun onCreate() {
        super.onCreate()
        scope.launch {
            val ready = withContext(Dispatchers.IO) {
                try {
                    YoutubeDL.getInstance().init(this@UvdApp)
                    FFmpeg.getInstance().init(this@UvdApp)
                } catch (e: Exception) {
                    Log.e("UVD", "engine init failed", e)
                }
                build()
            }
            ui.value = ready
            watchWork(ready)
        }
    }

    private fun build(): Ui {
        val media = MediaStorage(this).also { it.clearCache(); it.migrateLegacyGallery() }
        val ffmpeg = FfmpegBin(this)
        val opener = AndroidFileOpener(this, media)
        val db = openAppDb(this)
        scope.launch { db.history().markInterrupted() }
        val engine = AndroidVideoEngine(this)
        val download = DownloadState(
            scope, engine, db.history(), AppSettings(db.settings()), AndroidDownloadHost(this, media, ffmpeg, opener), setup = null, autoUpdate = true,
        )
        val convert = ConvertState(scope, AndroidMediaConverter(ffmpeg, media), db.history(), AppSettings(db.settings()), AndroidConvertHost(media, ffmpeg), opener)
        val history = HistoryState(
            db.history(), scope, opener, onRetry = download::retry,
            onConvert = { path -> // ffmpeg needs a real file
                scope.launch(Dispatchers.IO) {
                    try { convert.preselect(media.localize(path).path) } catch (e: Exception) {
                        Log.w("UVD", "cannot copy file: ${e.javaClass.simpleName}"); convert.unreadable(); convert.openTick.value += 1
                    }
                }
            },
        )
        val menu = AppMenu(
            about = { "$APP_NAME\nVersione $APP_VERSION\n\nMotore di download (yt-dlp): ${engine.version() ?: "non disponibile"}" },
            updateEngine = download::updateEngine,
        )
        return Ui(history, download, convert, menu)
    }

    /** Keeps a foreground service alive while anything is downloading or converting (the screen may be off). */
    private suspend fun watchWork(ui: Ui) {
        combine(ui.download.items, ui.convert.items) { d, c -> d.any { !it.item.status.isFinished } || c.any { !it.status.isFinished } }
            .distinctUntilChanged().collect { busy ->
                if (busy) try { startForegroundService(Intent(this, WorkService::class.java)) } catch (e: Exception) { Log.w("UVD", "cannot start service: ${e.javaClass.simpleName}") }
            }
    }
}

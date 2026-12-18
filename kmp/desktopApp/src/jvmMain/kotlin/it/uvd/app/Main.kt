package it.uvd.app

import it.uvd.app.system.systemDarkTheme
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.ui.Modifier
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import it.uvd.app.ui.UvdTheme
import kotlinx.coroutines.withContext
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.MenuBar
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import it.uvd.app.db.AppSettings
import it.uvd.app.db.importPythonOnce
import it.uvd.app.db.migrateLegacyFolder
import it.uvd.app.db.openAppDbRecovering
import it.uvd.app.ui.CloseGuard
import it.uvd.app.ui.MSG_CLOSE_BUSY
import it.uvd.app.ui.history.ConfirmOverlay
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import it.uvd.app.engine.EngineFiles
import it.uvd.app.engine.FfmpegConverter
import it.uvd.app.ui.convert.ConvertState
import it.uvd.app.ui.convert.DesktopConvertHost
import it.uvd.app.engine.YtDlpEngine
import it.uvd.app.system.AppLog
import it.uvd.app.system.FileGuard
import it.uvd.app.system.Notifier
import it.uvd.app.system.SingleInstance
import it.uvd.app.system.aboutText
import it.uvd.app.ui.download.DesktopDownloadHost
import it.uvd.app.ui.download.DesktopEngineSetup
import it.uvd.app.ui.download.DownloadState
import it.uvd.app.platform.dataDir
import it.uvd.app.ui.history.HistoryState
import it.uvd.app.ui.history.PlatformFileOpener
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File
import javax.imageio.ImageIO
import javax.swing.JOptionPane
import javax.swing.SwingUtilities

private class Ui(val history: HistoryState, val download: DownloadState, val convert: ConvertState)

private val ICON_SIZES = listOf(16, 24, 32, 48, 64, 128, 256)

private fun icon(size: Int) = object {}.javaClass.getResource("/icons/app-$size.png")?.let { ImageIO.read(it) }

private fun showDialog(message: String, type: Int = JOptionPane.INFORMATION_MESSAGE) = SwingUtilities.invokeLater {
    JOptionPane.showMessageDialog(null, message, APP_NAME, type)
}

private fun showAbout(message: String) = SwingUtilities.invokeLater {
    val choice = JOptionPane.showOptionDialog(null, message, APP_NAME, JOptionPane.DEFAULT_OPTION, JOptionPane.INFORMATION_MESSAGE, null, arrayOf("OK", "Licenze"), "OK")
    if (choice == 1) {
        val text = it.uvd.app.ui.LICENSES_TEXT
        val area = javax.swing.JTextArea(text, 22, 70).apply { isEditable = false; lineWrap = true; wrapStyleWord = true; caretPosition = 0 }
        JOptionPane.showMessageDialog(null, javax.swing.JScrollPane(area), "Licenze", JOptionPane.PLAIN_MESSAGE)
    }
}

@Volatile private var appWindow: java.awt.Frame? = null

fun main() {
    try { javax.swing.UIManager.setLookAndFeel(javax.swing.UIManager.getSystemLookAndFeelClassName()) } catch (e: Exception) { java.util.logging.Logger.getLogger("Main").warning("system look and feel unavailable: ${e.message}") }
    val data = dataDir()
    val home = File(System.getProperty("user.home"))
    // Second copy: say so and leave before the database is touched (markInterrupted must not run).
    val instance = SingleInstance(data)
    if (!instance.tryAcquire()) {
        if (instance.signalRunning()) return // the running copy brings its window to front
        SwingUtilities.invokeAndWait { JOptionPane.showMessageDialog(null, "$APP_NAME è già aperto.", APP_NAME, JOptionPane.INFORMATION_MESSAGE) }
        return
    }
    AppLog.setup(data) { showDialog("Si è verificato un errore imprevisto. Dettagli nel registro.", JOptionPane.ERROR_MESSAGE) }
    val notifier = Notifier { icon(32) }
    // Second launch: restore and raise; the brief always-on-top toggle is the trick that makes Windows really bring it forward.
    runCatching { instance.listen { SwingUtilities.invokeLater { appWindow?.run {
        if (extendedState and java.awt.Frame.ICONIFIED != 0) extendedState = java.awt.Frame.NORMAL
        isAlwaysOnTop = true; toFront(); isAlwaysOnTop = false; requestFocus()
    } } } }.onFailure { java.util.logging.Logger.getLogger("Main").warning("single-instance listener failed: ${it.javaClass.simpleName}") }
    Runtime.getRuntime().addShutdownHook(Thread { notifier.close(); instance.release() })

    application {
        val scope = remember { CoroutineScope(SupervisorJob() + Dispatchers.Default) }
        val files = remember { EngineFiles(EngineFiles.defaultDataDir()) }
        val engine = remember { YtDlpEngine(files) }
        val quarantineDir = remember { File(data, "quarantine") }
        // The database check can take a while: open it off the UI thread, the window shows "Avvio…" meanwhile.
        var ui by remember { mutableStateOf<Ui?>(null) }
        LaunchedEffect(Unit) { ui = withContext(Dispatchers.IO) {
            val opened = openAppDbRecovering(File(data, "uvd.db").absolutePath)
            val db = opened.db
            scope.launch { db.history().markInterrupted() }
            val host = DesktopDownloadHost(guard = FileGuard(files, quarantineDir.toPath()), notifier = notifier, quarantineDir = quarantineDir, cookiesDir = data)
            val download = DownloadState(
                scope, engine, db.history(), AppSettings(db.settings()), host, DesktopEngineSetup(files), autoUpdate = true, startupNotice = opened.notice,
            )
            val convert = ConvertState(
                scope, FfmpegConverter(files), db.history(), AppSettings(db.settings()), DesktopConvertHost(files), PlatformFileOpener(),
            )
            val imported = importPythonOnce(db, data)
            home.resolve("Videos").let { migrateLegacyFolder(it.resolve("Universal Video Downloader").toPath(), it.resolve("AllDown").toPath(), db.history(), AppSettings(db.settings())) }
            if (imported != null) download.notice.value = imported
            Ui(HistoryState(db.history(), scope, PlatformFileOpener(), onRetry = download::retry, onConvert = convert::preselect), download, convert)
        } }
        val opener = remember { PlatformFileOpener() }
        var confirmClose by remember { mutableStateOf(false) }
        Window(
            onCloseRequest = { if (ui?.let { CloseGuard(it.download, it.convert).needsConfirm() } == true) confirmClose = true else { notifier.close(); exitApplication() } }, title = APP_NAME,
            icon = remember { icon(256)?.let { BitmapPainter(it.toComposeImageBitmap()) } },
            state = rememberWindowState(size = DpSize(1100.dp, 720.dp)),
        ) {
            window.minimumSize = java.awt.Dimension(900, 600)
            window.iconImages = ICON_SIZES.mapNotNull { icon(it) }
            notifier.window = window; appWindow = window
            MenuBar {
                Menu("Strumenti") {
                    Item("Aggiorna motore di download", onClick = { ui?.download?.updateEngine() })
                    Item("Apri cartella dati", onClick = { opener.open(data.path) })
                    Item("Apri quarantena", onClick = { quarantineDir.mkdirs(); opener.open(quarantineDir.path) })
                }
                Menu("Aiuto") {
                    Item("Informazioni", onClick = { scope.launch { showAbout(aboutText(engine, files)) } })
                }
            }
            val u = ui
            val dark = systemDarkTheme()
            if (u == null) UvdTheme(dark) { BasicText("Avvio…", Modifier.padding(24.dp), androidx.compose.ui.text.TextStyle(color = it.uvd.app.ui.Uvd.colors.tx)) }
            else App(dark = dark, history = u.history, download = u.download, convert = u.convert, overlay = {
                if (confirmClose) ConfirmOverlay(MSG_CLOSE_BUSY, "Annulla e chiudi", onCancel = { confirmClose = false }, cancelLabel = "Resta") {
                    confirmClose = false
                    scope.launch { CloseGuard(u.download, u.convert).cancelAll(); notifier.close(); exitApplication() }
                }
            })
        }
    }
}

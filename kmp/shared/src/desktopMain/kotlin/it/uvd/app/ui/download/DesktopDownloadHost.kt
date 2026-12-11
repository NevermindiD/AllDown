package it.uvd.app.ui.download

import it.uvd.app.auth.DefaultBrowserDetector
import it.uvd.app.auth.DesktopBrowserDetector
import it.uvd.app.auth.Os
import it.uvd.app.engine.Component
import it.uvd.app.engine.EngineFiles
import it.uvd.app.engine.EngineInstaller
import it.uvd.app.engine.InstallEvent
import it.uvd.app.core.FileVerdict
import it.uvd.app.system.FileGuard
import it.uvd.app.system.createPrivateDir
import it.uvd.app.system.restrictFileToOwner
import it.uvd.app.system.Notifier
import it.uvd.app.ui.history.PlatformFileOpener
import java.util.logging.Logger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.file.Files
import javax.swing.JFileChooser
import javax.swing.SwingUtilities
import javax.swing.filechooser.FileNameExtensionFilter

class DesktopDownloadHost(
    override val detector: DefaultBrowserDetector = DesktopBrowserDetector(),
    private val guard: FileGuard? = null,
    private val notifier: Notifier? = null,
    private val quarantineDir: File? = null,
    private val cookiesDir: File? = null, // where the private copy of a cookies.txt lives; null = use the chosen file as it is
) : DownloadHost {
    private val opener = PlatformFileOpener()
    override val os = System.getProperty("os.name").lowercase().let { if ("win" in it) Os.Windows else if ("mac" in it) Os.MacOs else Os.Linux }

    override fun defaultDir() = File(System.getProperty("user.home"), "Videos/Universal Video Downloader").path

    // Swing dialogs must run on the AWT thread; the caller's coroutine waits meanwhile.
    private suspend fun choose(configure: JFileChooser.() -> Unit): String? = withContext(Dispatchers.IO) {
        var result: String? = null
        SwingUtilities.invokeAndWait {
            val c = JFileChooser().apply(configure)
            if (c.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) result = c.selectedFile.path
        }
        result
    }

    override suspend fun pickFolder(current: String) = choose {
        fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
        File(current).takeIf { it.isDirectory }?.let { currentDirectory = it }
    }

    override suspend fun pickCookiesFile(): String? {
        val picked = choose { fileFilter = FileNameExtensionFilter("cookies.txt", "txt") } ?: return null
        val dir = cookiesDir ?: return picked
        // yt-dlp rewrites its cookies file with live session cookies: give it a private copy, never the user's own file
        return withContext(Dispatchers.IO) { copyCookies(File(picked).toPath(), dir.toPath()).toString() }
    }

    override fun forgetCookies() { cookiesDir?.let { Files.deleteIfExists(File(it, COOKIES_COPY).toPath()) } }

    override fun fileNames(dir: String) = File(dir).list()?.toList().orEmpty()
    override fun fileSize(path: String) = File(path).length()
    override fun openFile(path: String) = opener.open(path)
    override fun showInFolder(path: String) = opener.showInFolder(path)
    private val thumbs = ThumbnailLoader()
    override suspend fun thumbnail(url: String) = thumbs.load(url)

    override fun freeSpace(dir: String): Long? {
        var d: File? = File(dir).absoluteFile
        while (d != null && !d.exists()) d = d.parentFile // the folder may not exist yet
        return d?.usableSpace?.takeIf { it > 0 }
    }

    override suspend fun verifyFile(path: String) = guard?.verify(path) ?: FileVerdict.Ok
    override fun onFinished(title: String) { notifier?.downloadFinished(title) }
    override fun openQuarantine() = quarantineDir?.let { it.mkdirs(); opener.open(it.path) } ?: false
    override fun warn(message: String) = Logger.getLogger("Download").warning(message)
}

internal const val COOKIES_COPY = "cookies.txt"

internal fun copyCookies(src: java.nio.file.Path, dir: java.nio.file.Path): java.nio.file.Path {
    val dest = createPrivateDir(dir).resolve(COOKIES_COPY)
    if (Files.exists(dest) && Files.isSameFile(src, dest)) return dest // the copy itself was picked again
    Files.deleteIfExists(dest) // so the new file is born owner-only
    Files.copy(src, dest)
    restrictFileToOwner(dest)
    return dest
}

/** Installs yt-dlp and FFmpeg on first start; Deno is optional (only for YouTube), so its failure does not block. */
class DesktopEngineSetup(private val files: EngineFiles, private val installer: EngineInstaller = EngineInstaller(files)) : EngineSetup {
    override fun isReady() = Files.exists(files.ytDlp) && Files.exists(files.ffmpeg)

    override fun install(): Flow<SetupEvent> = installer.install().map { e ->
        when (e) {
            is InstallEvent.Progress -> SetupEvent.Progress(e.component.label, e.total?.takeIf { it > 0 }?.let { e.done.toDouble() / it })
            is InstallEvent.Verifying -> SetupEvent.Progress("${e.component.label}: controllo…", null)
            is InstallEvent.Installed -> SetupEvent.Progress("${e.component.label}: installato", null)
            is InstallEvent.Failed -> if (e.component == Component.DENO) SetupEvent.Progress("", null) else SetupEvent.Failed(e.message)
        }
    }
}

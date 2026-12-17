package it.uvd.app.ui.convert

import it.uvd.app.engine.EngineFiles
import it.uvd.app.engine.startProcess
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.charset.StandardCharsets.UTF_8
import java.nio.file.Files
import java.util.logging.Logger
import javax.swing.JFileChooser
import javax.swing.SwingUtilities

class DesktopConvertHost(private val files: EngineFiles, private val ffmpeg: List<String> = listOf(files.ffmpeg.toString())) : ConvertHost {
    private val log = Logger.getLogger("DesktopConvertHost")

    override fun ffmpegAvailable() = Files.exists(java.nio.file.Path.of(ffmpeg.first()))

    // Swing dialogs must run on the AWT thread; the caller's coroutine waits meanwhile.
    private suspend fun choose(configure: JFileChooser.() -> Unit): String? = withContext(Dispatchers.IO) {
        var result: String? = null
        SwingUtilities.invokeAndWait {
            val c = JFileChooser().apply(configure)
            if (c.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) result = c.selectedFile.path
        }
        result
    }

    override suspend fun pickFiles(): List<String> = withContext(Dispatchers.IO) {
        var result = emptyList<String>()
        SwingUtilities.invokeAndWait {
            val c = JFileChooser().apply { fileSelectionMode = JFileChooser.FILES_ONLY; isMultiSelectionEnabled = true }
            if (c.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) result = c.selectedFiles.map { it.path }
        }
        result
    }

    override suspend fun pickFolder(current: String) = choose {
        fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
        File(current).takeIf { it.isDirectory }?.let { currentDirectory = it }
    }

    // ffmpeg exits with an error when given no output, but still prints the header we need on stderr.
    override suspend fun probe(path: String): MediaInfo? = withContext(Dispatchers.IO) {
        try {
            val p = startProcess(ffmpeg + listOf("-hide_banner", "-i", path))
            val text = p.errorStream.readBytes().toString(UTF_8)
            p.inputStream.readBytes()
            p.waitFor()
            parseFfmpegHeader(text, File(path).length())
        } catch (e: java.io.IOException) {
            log.warning("probe failed: ${e.message}")
            null
        }
    }

    override fun isFile(path: String) = File(path).isFile
    override fun exists(path: String) = File(path).exists()
    override fun fileSize(path: String) = File(path).length()
    override fun warn(message: String) = log.warning(message)
    override fun delete(path: String) { Files.deleteIfExists(File(path).toPath()) }
}

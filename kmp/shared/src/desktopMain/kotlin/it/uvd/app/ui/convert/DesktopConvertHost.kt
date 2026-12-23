package it.uvd.app.ui.convert

import it.uvd.app.engine.EngineFiles
import it.uvd.app.engine.startProcess
import it.uvd.app.ui.pickNativeFiles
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

    override suspend fun pickFiles(): List<String> = pickNativeFiles("Scegli i file da convertire", multiple = true)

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

    override suspend fun gifSampleBytes(path: String, startSeconds: Double, seconds: Double): Long? = withContext(Dispatchers.IO) {
        val tmp = Files.createTempFile("uvd-gifsample", ".gif")
        var p: Process? = null
        try {
            p = startProcess(ffmpeg + gifSampleArgs(path, startSeconds, seconds, tmp.toString()))
            val err = p.errorStream.readBytes().toString(UTF_8)
            p.inputStream.readBytes()
            if (p.waitFor() == 0) Files.size(tmp).takeIf { it > 0 } else { log.warning("gif sample failed: ${err.take(200)}"); null }
        } catch (e: java.io.IOException) {
            log.warning("gif sample failed: ${e.message}")
            null
        } finally {
            p?.destroyForcibly()
            Files.deleteIfExists(tmp)
        }
    }

    override fun defaultDir() = File(System.getProperty("user.home"), "Videos/AllDown").path
    override fun mkdirs(path: String) { File(path).mkdirs() }
    override fun isFile(path: String) = File(path).isFile
    override fun exists(path: String) = File(path).exists()
    override fun fileSize(path: String) = File(path).length()
    override fun warn(message: String) = log.warning(message)
}

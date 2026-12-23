package it.uvd.app.engine

import it.uvd.app.core.FfmpegProgressLine
import it.uvd.app.core.UserError
import it.uvd.app.core.buildFfmpegArgs
import it.uvd.app.core.ffmpegPercent
import it.uvd.app.core.freePath
import it.uvd.app.core.parseFfmpegProgress
import it.uvd.app.core.translateError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.trySendBlocking
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.nio.charset.StandardCharsets.UTF_8
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.util.logging.Logger

const val MSG_NOT_SAVED = "Non riesco a salvare il file al suo posto: forse è aperto in un altro programma. Se c'era un file vecchio, è rimasto com'era."

/** [MediaConverter] on FFmpeg; [launcher] is the ffmpeg command (tests substitute a fake). */
class FfmpegConverter(
    private val files: EngineFiles,
    private val launcher: List<String> = listOf(files.ffmpeg.toString()),
    private val probeLauncher: List<String>? = if (Files.exists(files.ffprobe)) listOf(files.ffprobe.toString()) else null,
) : MediaConverter {
    private val log = Logger.getLogger("FfmpegConverter")
    private val registry = ProcessRegistry()

    private fun durationSeconds(input: String): Double? {
        val probe = probeLauncher ?: return null
        return try {
            val p = startProcess(probe + listOf("-v", "error", "-show_entries", "format=duration", "-of", "csv=p=0", input))
            val out = p.inputStream.readBytes().toString(UTF_8).trim()
            p.waitFor()
            out.toDoubleOrNull()
        } catch (e: java.io.IOException) {
            log.warning("ffprobe failed: ${e.message}")
            null
        }
    }

    /** A sibling of the target, on the same disk, keeping the extension (ffmpeg picks the container from it). */
    private fun partialFor(target: Path, id: Int): Path {
        val name = target.fileName.toString()
        val dot = name.lastIndexOf('.').takeIf { it > 0 } ?: name.length
        var base = name.substring(0, dot).take(50) // long names would pass the file system limit
        if (base.lastOrNull()?.isHighSurrogate() == true) base = base.dropLast(1)
        val part = target.resolveSibling("$base.alldown-part-$id${name.substring(dot)}")
        return Path.of(freePath(part.toString()) { Files.exists(Path.of(it)) })
    }

    override fun convert(request: ConvertRequest): Flow<ConvertEvent> = channelFlow {
        val duration = withContext(Dispatchers.IO) { durationSeconds(request.inputPath) }
        val target = Path.of(request.outputPath)
        val part = withContext(Dispatchers.IO) { partialFor(target, request.id) }
        val args = listOf("-hide_banner", "-nostats", "-progress", "pipe:1", "-y", "-i", request.inputPath) +
            buildFfmpegArgs(request.targetFormat, request.audioBitrate, request.videoQuality, request.removeAudio) + part.toString()
        // withContext rethrows the cancellation on return even under NonCancellable, so keep the process in a var to kill it then
        var started: Process? = null
        try {
            withContext(NonCancellable + Dispatchers.IO) { started = startProcess(launcher + args) }
            val p = started!!
            registry.add(request.id, p)
            if (!isActive) throw CancellationException("cancelled during start")
            val err = TailBuffer()
            val errJob = launch(Dispatchers.IO) { p.errorStream.bufferedReader(UTF_8).forEachLine { err.addLine(it) } }
            val outJob = launch(Dispatchers.IO) {
                p.inputStream.bufferedReader(UTF_8).forEachLine { line ->
                    when (val pl = parseFfmpegProgress(line)) {
                        is FfmpegProgressLine.OutTime -> trySendBlocking(ConvertEvent.Progress(ffmpegPercent(pl.micros, duration)))
                        else -> {}
                    }
                }
            }
            outJob.join(); errJob.join()
            val exit = withContext(Dispatchers.IO) { p.waitFor() }
            registry.remove(request.id)
            when {
                registry.wasCancelled(request.id) -> send(ConvertEvent.Cancelled)
                exit == 0 -> send(withContext(Dispatchers.IO) { moveOver(part, target, request.outputPath) })
                else -> { log.warning("convert ${request.id} failed, exit $exit"); send(ConvertEvent.Failed(translateError(err.toString(), exit))) }
            }
        } finally { // every way out: no process left running, no partial left behind; the target is never touched here
            registry.remove(request.id)
            withContext(NonCancellable + Dispatchers.IO) {
                started?.let { if (it.isAlive) killTree(it) }
                try { Files.deleteIfExists(part) } catch (e: java.io.IOException) { log.warning("partial not deleted: ${e.javaClass.simpleName}") }
            }
        }
    }

    private fun moveOver(part: Path, target: Path, path: String): ConvertEvent = try {
        Files.move(part, target, StandardCopyOption.REPLACE_EXISTING)
        ConvertEvent.Done(path)
    } catch (e: java.io.IOException) {
        log.warning("cannot move the result in place: ${e.javaClass.simpleName}")
        ConvertEvent.Failed(UserError(MSG_NOT_SAVED, e.javaClass.simpleName))
    }

    override suspend fun cancel(id: Int) = withContext(Dispatchers.IO) { registry.cancel(id) }
}

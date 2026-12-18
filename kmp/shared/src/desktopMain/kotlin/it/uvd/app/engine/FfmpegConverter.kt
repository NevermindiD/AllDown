package it.uvd.app.engine

import it.uvd.app.core.FfmpegProgressLine
import it.uvd.app.core.buildFfmpegArgs
import it.uvd.app.core.ffmpegPercent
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
import java.util.logging.Logger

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

    override fun convert(request: ConvertRequest): Flow<ConvertEvent> = channelFlow {
        val duration = withContext(Dispatchers.IO) { durationSeconds(request.inputPath) }
        val args = listOf("-hide_banner", "-nostats", "-progress", "pipe:1", "-y", "-i", request.inputPath) +
            buildFfmpegArgs(request.targetFormat, request.audioBitrate, request.videoQuality, request.removeAudio) + request.outputPath
        // withContext rethrows the cancellation on return even under NonCancellable, so keep the process in a var to kill it then
        var started: Process? = null
        try {
            withContext(NonCancellable + Dispatchers.IO) { started = startProcess(launcher + args) }
        } catch (e: CancellationException) {
            started?.let { withContext(NonCancellable + Dispatchers.IO) { killTree(it); Files.deleteIfExists(Path.of(request.outputPath)) } }
            throw e
        }
        val p = started!!
        registry.add(request.id, p)
        if (!isActive) { // cancelled right after the start returned: kill it at once and drop the partial output
            registry.remove(request.id)
            withContext(NonCancellable + Dispatchers.IO) { killTree(p); Files.deleteIfExists(Path.of(request.outputPath)) }
            throw CancellationException("cancelled during start")
        }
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
        fun deleteOutput() { Files.deleteIfExists(Path.of(request.outputPath)) } // incomplete file we created
        val exit = try {
            outJob.join(); errJob.join()
            withContext(Dispatchers.IO) { p.waitFor() }
        } catch (e: CancellationException) {
            withContext(NonCancellable + Dispatchers.IO) { killTree(p); deleteOutput() }
            throw e
        } finally {
            registry.remove(request.id)
        }
        when {
            registry.wasCancelled(request.id) -> { withContext(Dispatchers.IO) { deleteOutput() }; send(ConvertEvent.Cancelled) }
            exit == 0 -> send(ConvertEvent.Done(request.outputPath))
            else -> { log.warning("convert ${request.id} failed, exit $exit"); send(ConvertEvent.Failed(translateError(err.toString(), exit))) }
        }
    }

    override suspend fun cancel(id: Int) = withContext(Dispatchers.IO) { registry.cancel(id) }
}

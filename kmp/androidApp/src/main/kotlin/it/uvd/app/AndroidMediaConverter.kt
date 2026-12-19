package it.uvd.app

import android.util.Log
import it.uvd.app.core.FfmpegProgressLine
import it.uvd.app.core.UserError
import it.uvd.app.core.buildFfmpegArgs
import it.uvd.app.core.ffmpegPercent
import it.uvd.app.core.parseFfmpegProgress
import it.uvd.app.core.translateError
import it.uvd.app.engine.ConvertEvent
import it.uvd.app.engine.ConvertRequest
import it.uvd.app.engine.MediaConverter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.trySendBlocking
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/** [MediaConverter] running `libffmpeg.so`. Input may be a content URI (copied to the cache); the result is published to the gallery. */
class AndroidMediaConverter(private val ffmpeg: FfmpegBin, private val media: MediaStorage) : MediaConverter {
    private val running = ConcurrentHashMap<Int, Process>()
    private val cancelled = ConcurrentHashMap.newKeySet<Int>()

    override fun convert(request: ConvertRequest): Flow<ConvertEvent> = channelFlow {
        val out = File(request.outputPath)
        withContext(Dispatchers.IO) {
            val input = try { media.localize(request.inputPath) } catch (e: Exception) {
                send(ConvertEvent.Failed(UserError("Non riesco a leggere il file da convertire.", e.message ?: ""))); return@withContext
            }
            try {
            if (!input.isFile) { send(ConvertEvent.Failed(UserError("Il file scelto non c'è più: sceglilo di nuovo.", ""))); return@withContext }
            val duration = ffmpeg.probe(input.path)?.durationSeconds
            val args = listOf("-hide_banner", "-nostats", "-progress", "pipe:1", "-y", "-i", input.path) +
                buildFfmpegArgs(request.targetFormat, request.audioBitrate, request.videoQuality, request.removeAudio) + out.path
            val p = ffmpeg.builder(args).start()
            running[request.id] = p
            p.outputStream.close()
            val tail = ArrayDeque<String>()
            val errJob = launch { p.errorStream.bufferedReader().forEachLine { tail.addLast(it); if (tail.size > 20) tail.removeFirst() } }
            val outJob = launch {
                p.inputStream.bufferedReader().forEachLine { line ->
                    (parseFfmpegProgress(line) as? FfmpegProgressLine.OutTime)?.let { trySendBlocking(ConvertEvent.Progress(ffmpegPercent(it.micros, duration))) }
                }
            }
            val exit = try {
                outJob.join(); errJob.join(); p.waitFor()
            } catch (e: CancellationException) {
                withContext(NonCancellable) { p.destroyForcibly(); out.delete() }
                throw e
            } finally {
                running.remove(request.id)
            }
            when {
                cancelled.remove(request.id) -> { out.delete(); send(ConvertEvent.Cancelled) }
                exit == 0 -> try { send(ConvertEvent.Done(media.publish(out))) } catch (e: Exception) {
                    out.delete(); send(ConvertEvent.Failed(UserError("Non riesco a salvare il file nella galleria.", e.message ?: "")))
                }
                else -> { Log.w("UVD", "convert ${request.id} failed, exit $exit"); out.delete(); send(ConvertEvent.Failed(translateError(tail.joinToString("\n"), exit))) }
            }
            } finally { if (media.isUri(request.inputPath)) media.release(input) } // a copy made here dies with the conversion; a picked copy stays for "Converti" again (purged after a day)
        }
    }

    override suspend fun cancel(id: Int) {
        cancelled.add(id)
        running[id]?.destroyForcibly()
    }
}

package it.uvd.app.ui.convert

import it.uvd.app.core.AUDIO_FORMATS
import it.uvd.app.core.GIF_FPS
import it.uvd.app.core.GIF_WIDTH
import it.uvd.app.core.VIDEO_FORMATS
import it.uvd.app.core.blendSpeed
import it.uvd.app.core.buildFfmpegArgs
import it.uvd.app.core.formatDuration
import it.uvd.app.core.formatSize
import it.uvd.app.core.freePath
import it.uvd.app.core.redactText
import it.uvd.app.db.AppSettings
import it.uvd.app.db.HistoryDao
import it.uvd.app.db.HistoryEntry
import it.uvd.app.engine.ConvertEvent
import it.uvd.app.engine.ConvertRequest
import it.uvd.app.engine.MediaConverter
import it.uvd.app.ui.history.FileOpener
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.time.Clock
import kotlin.time.TimeSource

const val MSG_NO_FFMPEG = "FFmpeg non è installato: senza non posso convertire. Apri la scheda Scarica, che lo prepara da sola."
const val MSG_UNREADABLE = "Non riesco a leggere questo file: forse non è un video o un audio."
const val MSG_FILE_UNREADABLE = "Non riesco a leggere il file: riprova o scegline un altro."
const val MSG_SOME_UNREADABLE = "Alcuni file scelti non si possono leggere: li ho saltati."
const val MSG_NO_STREAM_FOR_MODE = "Questo file non ha il video o l'audio richiesto: saltato."
const val MSG_SKIP_AUDIO_ONLY = "Questo file ha solo l'audio: saltato."
const val MSG_SKIP_NO_AUDIO = "Questo video non ha audio: saltato."
const val MSG_SAME_FORMAT = "Il file è già in questo formato: la conversione serve solo a cambiare qualità o dimensione."
const val MSG_NO_STREAMS = "Questo file non contiene né video né audio."
const val MSG_CONV_HISTORY_FAILED = "Non riesco a salvare nella cronologia: la conversione è comunque fatta."
const val MSG_FOLDER_FAILED = "Non riesco ad aprire la cartella: forse è stata spostata o eliminata."
const val MSG_OPEN_FAILED = "Non riesco ad aprire il file: forse è stato spostato o eliminato."

/** What the chosen file contains. Null width/height/duration = unknown. */
data class MediaInfo(
    val sizeBytes: Long, val durationSeconds: Double?, val width: Int?, val height: Int?, val hasVideo: Boolean, val hasAudio: Boolean,
    val audioKbps: Int? = null,
    /** Measured GIF bytes per second of video (from a short real encode); null = not measured. */
    val gifBytesPerSecond: Double? = null,
) {
    /** "118 MB · 12:34 · 1280×720" (the size is the first part, the picture size only for files with video). */
    val summary: String
        get() = listOfNotNull(
            formatSize(sizeBytes), durationSeconds?.let { formatDuration(it) },
            if (hasVideo && width != null && height != null) "${width}×$height" else null,
        ).joinToString(" · ")
}

/** What the screen needs from the system; desktop implements it with Swing dialogs, java.io and ffmpeg. */
interface ConvertHost {
    fun ffmpegAvailable(): Boolean
    /** Several files at once; empty = cancelled. */
    suspend fun pickFiles(): List<String>
    suspend fun pickFolder(current: String): String?
    /** Reads the file header off the UI thread; null when it cannot be read as media. */
    suspend fun probe(path: String): MediaInfo?
    fun isFile(path: String): Boolean
    fun exists(path: String): Boolean
    fun fileSize(path: String): Long
    fun warn(message: String) {}
    /** The folder converted files go to when the user chose none (desktop: the download folder); empty = next to the source (phone: gallery). */
    fun defaultDir(): String = ""
    /** Creates the destination folder if missing; called off the UI thread. */
    fun mkdirs(path: String) {}
    /** Encodes that slice of the video with the real GIF settings into a temp file and returns its size; null when it cannot. Deletes the temp file. */
    suspend fun gifSampleBytes(path: String, startSeconds: Double, seconds: Double): Long? = null
}

private fun ms(v: Double) = ((v * 1000).toLong() / 1000.0).toString() // plain decimal with a dot, never 1.0E-4

/** ffmpeg arguments (without the program name) that encode a [seconds] slice of [input] as a GIF into [output], like the real conversion. */
fun gifSampleArgs(input: String, startSeconds: Double, seconds: Double, output: String): List<String> =
    listOf("-hide_banner", "-v", "error", "-y", "-ss", ms(startSeconds), "-t", ms(seconds), "-i", input) + buildFfmpegArgs("gif") + output

enum class ConvMode { Video, Audio }

sealed interface Probe {
    data object Idle : Probe
    data object Reading : Probe
    data class Ready(val path: String, val info: MediaInfo) : Probe
    data class Error(val message: String) : Probe
}

/** ffmpeg processes running at once; the other conversions wait their turn. */
private const val MAX_RUNNING = 2

enum class ConvStatus { Conflict, Queued, Running, Done, Failed, Cancelled, Skipped;
    val isFinished get() = this == Done || this == Failed || this == Cancelled || this == Skipped
}

data class ConvItem(
    val id: Int, val title: String, val status: ConvStatus, val output: String, val summary: String,
    val percent: Double? = 0.0, val eta: String? = null, val message: String = "",
    /** Technical text of a failure, for "Mostra dettagli". */
    val detail: String = "",
)

val VIDEO_QUALITIES = listOf("high" to "Alta", "medium" to "Standard", "low" to "Rapida")
val AUDIO_BITRATES = listOf("128k" to "128 kbps", "192k" to "192 kbps", "256k" to "256 kbps", "320k" to "320 kbps")

/** Only the formats whose ffmpeg command really reads the quality setting (see buildFfmpegArgs). */
fun qualityApplies(mode: ConvMode, format: String) =
    if (mode == ConvMode.Video) format in setOf("mp4", "mkv", "mov", "webm") else format in setOf("mp3", "aac", "m4a", "ogg", "opus")

/** A mode is offered when at least one chosen file has that stream; the others are skipped at convert time. */
fun modeAvailable(m: ConvMode, infos: List<MediaInfo>) = infos.isEmpty() || infos.any { if (m == ConvMode.Video) it.hasVideo else it.hasAudio }

/** Whether the chosen target type makes sense for this file (video needs a picture, audio needs a sound track). */
fun appliesTo(i: MediaInfo, m: ConvMode) = if (m == ConvMode.Video) i.hasVideo else i.hasAudio

/** Why a whole type is switched off (no chosen file can feed it), or null when it is available. */
fun modeBlockedReason(m: ConvMode, infos: List<MediaInfo>): String? {
    if (modeAvailable(m, infos)) return null
    val one = infos.size == 1
    return if (m == ConvMode.Video) (if (one) "Questo file ha solo l'audio" else "Questi file hanno solo l'audio")
    else (if (one) "Questo video non ha audio" else "Questi video non hanno audio")
}

/** With several files: how many will be skipped in this mode and why; null when none (or the whole mode is blocked). */
fun skippedHint(m: ConvMode, infos: List<MediaInfo>): String? {
    val n = infos.count { !appliesTo(it, m) }
    if (n == 0 || n == infos.size) return null
    val why = if (m == ConvMode.Video) "solo l'audio" else "audio"
    return if (m == ConvMode.Video) (if (n == 1) "1 file su ${infos.size} verrà saltato: ha $why" else "$n file su ${infos.size} verranno saltati: hanno $why")
    else (if (n == 1) "1 file su ${infos.size} verrà saltato: non ha $why" else "$n file su ${infos.size} verranno saltati: non hanno $why")
}

private const val LONG_GIF_SECONDS = 60

/** Warning for a GIF made from a long video, or null. [infos] must be the files that apply to the video mode. */
fun gifWarning(infos: List<MediaInfo>): String? {
    if (infos.none { (it.durationSeconds ?: 0.0) > LONG_GIF_SECONDS }) return null
    val total = infos.sumOf { estimateConvertBytes(it, ConvMode.Video, "gif", "", "") ?: 0L }
    return "GIF molto lunga: verrà circa ${formatSize(total)}. Per le GIF meglio pezzi brevi."
}

/** Hint when a file already has the target container (the codec is not probed, so this is a hint only). */
fun sameFormatHint(m: ConvMode, format: String, files: List<Probe.Ready>): String? =
    if (files.any { appliesTo(it.info, m) && fileNameOf(it.path).substringAfterLast('.', "").lowercase() == format }) MSG_SAME_FORMAT else null

/** Rough size of the converted file, or null when it cannot be guessed (unknown duration). Video: resolution x quality, capped by the source; gif: the measured rate x duration, else frames x pixels. */
fun estimateConvertBytes(info: MediaInfo, mode: ConvMode, format: String, bitrate: String, quality: String, removeAudio: Boolean = false): Long? {
    if (mode == ConvMode.Audio) {
        val dur = info.durationSeconds?.takeIf { it > 0 } ?: return null
        val kbps = when (format) { "flac" -> 1000 // shortcut: typical music, real size varies
            "wav" -> 1411
            else -> bitrate.trimEnd('k').toIntOrNull() ?: 192 }
        return (kbps * 125 * dur).toLong()
    }
    if (format == "gif") {
        val dur = info.durationSeconds?.takeIf { it > 0 } ?: return null
        info.gifBytesPerSecond?.let { return (it * dur).toLong() }
        // unknown picture size counts as 16:9
        val known = info.width != null && info.height != null && info.width > 0 && info.height > 0
        val outW = if (known) minOf(GIF_WIDTH, info.width!!).toDouble() else GIF_WIDTH.toDouble() // the filter never enlarges
        val outPixels = outW * (if (known) outW * info.height!! / info.width!! else 270.0)
        val ceiling = dur * GIF_FPS * outPixels * 0.32 // grainy video, about the worst case
        // shortcut: never exact (cartoon 0.0005, real video ~0.01, grain 0.3 bytes/pixel/frame); GIF size follows how hard the source was to compress: ~2.7x its bytes scaled by pixel count. Recalibrate with more samples
        val rel = if (known && info.sizeBytes > 0) info.sizeBytes * 2.7 * outPixels / (info.width!!.toDouble() * info.height!!) else dur * GIF_FPS * outPixels * 0.08
        return minOf(rel, ceiling).toLong()
    }
    if (info.sizeBytes <= 0) return null
    val dur = info.durationSeconds?.takeIf { it > 0 } ?: return info.sizeBytes
    val srcKbps = info.sizeBytes * 8 / 1000.0 / dur
    val srcVideoKbps = (srcKbps - if (info.hasAudio) info.audioKbps ?: 128 else 0).coerceAtLeast(srcKbps / 10)
    // shortcut: bits per pixel per frame at 30 fps for each CRF preset; real output depends on the content
    val bpp = when (quality) { "high" -> 0.12; "low" -> 0.05; else -> 0.08 }
    val modelKbps = if (info.width != null && info.height != null) info.width * info.height * 30 * bpp / 1000 else srcVideoKbps
    // an already lean source does not shrink when re-encoded, so the source bitrate is the ceiling
    val videoKbps = minOf(modelKbps, srcVideoKbps)
    val audioKbps = if (removeAudio || !info.hasAudio) 0 else bitrate.trimEnd('k').toIntOrNull() ?: 192
    return ((videoKbps + audioKbps) * 125 * dur).toLong()
}

/** Total size over the files that apply to [mode] (skipped ones add nothing); null when none or any cannot be guessed. */
fun estimateTotal(infos: List<MediaInfo>, mode: ConvMode, format: String, bitrate: String, quality: String, removeAudio: Boolean): Long? {
    val sizes = infos.filter { appliesTo(it, mode) }.map { estimateConvertBytes(it, mode, format, bitrate, quality, removeAudio) }
    return if (sizes.isEmpty() || sizes.any { it == null }) null else sizes.sumOf { it!! }
}

fun fileNameOf(path: String) = path.substringAfterLast('/').substringAfterLast('\\')
fun folderOf(path: String) = path.substring(0, maxOf(path.lastIndexOf('/'), path.lastIndexOf('\\')).coerceAtLeast(0))
private fun join(dir: String, name: String) = if (dir.isEmpty()) name else dir.trimEnd('/', '\\') + (if ('\\' in dir) "\\" else "/") + name

/** State of the Convertitore screen. Conversions run in [scope]; every one (also failed or cancelled) is recorded in history. */
class ConvertState(
    private val scope: CoroutineScope,
    private val converter: MediaConverter,
    private val history: HistoryDao,
    private val settings: AppSettings,
    private val host: ConvertHost,
    private val opener: FileOpener,
) {
    val file = MutableStateFlow("")
    val probe = MutableStateFlow<Probe>(Probe.Idle)
    val mode = MutableStateFlow(ConvMode.Video)
    val formatVideo = MutableStateFlow("mp4")
    val formatAudio = MutableStateFlow("mp3")
    val bitrate = MutableStateFlow("192k")
    val quality = MutableStateFlow("medium")
    val removeAudio = MutableStateFlow(false) // shortcut: not remembered between runs (would need a settings key), add if asked
    /** Files chosen together with the first one (already read); the first one stays in [file]/[probe]. */
    val extraFiles = MutableStateFlow<List<Probe.Ready>>(emptyList())
    val extrasNote = MutableStateFlow<String?>(null)
    /** True while the other chosen files are still being read: converting now would drop them. */
    val readingExtras = MutableStateFlow(false)
    private val dirOverride = MutableStateFlow<String?>(null)
    private val defaultFolder = MutableStateFlow("")
    val ffmpegMissing = MutableStateFlow(!host.ffmpegAvailable())
    val items = MutableStateFlow<List<ConvItem>>(emptyList())
    /** Counts "Converti" requests from the Cronologia, so the shell can switch to this tab. */
    val openTick = MutableStateFlow(0)
    /** Inline message under one row (id to text). */
    val rowMessage = MutableStateFlow<Pair<Int, String>?>(null)

    /** The folder shown in "Salva in": the chosen one, else the download folder, else the folder of the source file. */
    val dir: StateFlow<String> = combine(file, dirOverride, defaultFolder) { f, o, d -> o ?: d.ifEmpty { folderOf(f) } }.stateIn(scope, SharingStarted.Eagerly, "")

    private val formatFlow get() = if (mode.value == ConvMode.Video) formatVideo else formatAudio
    val format get() = formatFlow.value
    fun formats() = if (mode.value == ConvMode.Video) VIDEO_FORMATS else AUDIO_FORMATS

    /** What the user asked for (or the remembered setting); [mode] leaves it only when no chosen file can feed it. */
    private var wanted = ConvMode.Video
    private var userChoseMode = false

    private var nextId = 1
    private var probeJob: Job? = null
    private var extrasJob: Job? = null
    private var gifJob: Job? = null
    private val gifLock = Any()
    private val gifRates = HashMap<String, Double>() // path -> measured GIF bytes per second
    private val gifFailed = HashSet<String>() // sampled without result: not retried
    /** One row's work; [replace] = the user agreed to overwrite the existing file. */
    private data class Task(val request: ConvertRequest, val summary: String, val mode: ConvMode, val duration: Double?, val replace: Boolean = false)

    /** Guards the maps below and every Queued/Conflict -> other transition: events arrive on background threads. */
    private val lock = Any()
    private val jobs = HashMap<Int, Job>() // its size is the number of running conversions
    private val tasks = HashMap<Int, Task>()
    private val historyIds = HashMap<Int, Long>()
    private val cancelRequested = HashSet<Int>() // killing ffmpeg may surface as a stream error
    /** Learned conversion speed (media seconds per second), per mode; null = not learned yet. */
    val speedVideo = MutableStateFlow<Double?>(null)
    val speedAudio = MutableStateFlow<Double?>(null)
    internal var timeSource: TimeSource = TimeSource.Monotonic

    init {
        scope.launch {
            loadDefaultFolder()
            speedVideo.value = settings.speedConvertVideo(); speedAudio.value = settings.speedConvertAudio()
            settings.converterDir()?.let { dirOverride.value = it }
            settings.converterMode()?.let { m -> ConvMode.entries.firstOrNull { it.name.lowercase() == m }?.let { if (!userChoseMode) { wanted = it; applyMode() } } }
            settings.converterFormatAudio()?.takeIf { it in AUDIO_FORMATS }?.let { formatAudio.value = it }
            settings.converterFormatVideo()?.takeIf { it in VIDEO_FORMATS }?.let { formatVideo.value = it }
            settings.converterAudioBitrate()?.takeIf { b -> AUDIO_BITRATES.any { it.first == b } }?.let { bitrate.value = it }
            settings.converterVideoQuality()?.takeIf { q -> VIDEO_QUALITIES.any { it.first == q } }?.let { quality.value = it }
        }
    }

    /** Called when the screen appears: FFmpeg may have been installed meanwhile by the Scarica tab. */
    fun refresh() { ffmpegMissing.value = !host.ffmpegAvailable(); scope.launch { loadDefaultFolder() } }

    /** Same folder as the Scarica tab (its saved setting, else the host default); the user may have changed it meanwhile. */
    private suspend fun loadDefaultFolder() {
        val d = host.defaultDir()
        defaultFolder.value = if (d.isEmpty()) "" else settings.downloadDir() ?: d
    }

    /** Cronologia "Converti": this file, ready to convert. */
    fun preselect(path: String) { setFile(path); openTick.value += 1 }

    fun chooseFile() {
        scope.launch {
            try {
                val picked = host.pickFiles()
                if (picked.isEmpty()) return@launch
                setFile(picked.first(), moreToRead = picked.size > 1)
                if (picked.size > 1) extrasJob = launch { readExtras(picked.drop(1)) }
            } catch (e: CancellationException) { throw e
            } catch (e: Exception) { host.warn("pick failed: ${e::class.simpleName}"); unreadable() }
        }
    }

    private suspend fun readExtras(paths: List<String>) {
        val ok = ArrayList<Probe.Ready>()
        for (p in paths) {
            val info = try { if (host.isFile(p)) host.probe(p) else null }
                catch (e: CancellationException) { throw e }
                catch (e: Exception) { host.warn("probe failed: ${e::class.simpleName}"); null }
            if (info == null || (!info.hasVideo && !info.hasAudio)) host.warn("a chosen file cannot be read") else ok += Probe.Ready(p, info)
        }
        extraFiles.value = ok
        applyMode()
        extrasNote.value = if (ok.size < paths.size) MSG_SOME_UNREADABLE else null
        readingExtras.value = false
    }

    /** The wanted type whenever at least one chosen file allows it, else the other one. */
    private fun applyMode() {
        val infos = listOfNotNull((probe.value as? Probe.Ready)?.info) + extraFiles.value.map { it.info }
        mode.value = if (modeAvailable(wanted, infos)) wanted else if (wanted == ConvMode.Video) ConvMode.Audio else ConvMode.Video
        sampleGif()
    }

    /** Only while a GIF is the wanted output: encodes 3 s from the middle of each video and stores the measured rate for the estimate. Never blocks converting. */
    private fun sampleGif() {
        if (mode.value != ConvMode.Video || formatVideo.value != "gif") return
        gifJob?.cancel()
        gifJob = scope.launch {
            for (r in listOfNotNull(probe.value as? Probe.Ready) + extraFiles.value) {
                val dur = r.info.durationSeconds?.takeIf { it > 0 && r.info.hasVideo } ?: continue
                if (synchronized(gifLock) { r.path in gifFailed }) continue
                val rate = synchronized(gifLock) { gifRates[r.path] } ?: run {
                    val secs = minOf(3.0, dur)
                    val bytes = try { host.gifSampleBytes(r.path, maxOf(0.0, dur / 2 - 1.5), secs) }
                        catch (e: CancellationException) { throw e }
                        catch (e: Exception) { host.warn("gif sample failed: ${e::class.simpleName}"); null }
                    synchronized(gifLock) { if (bytes == null) gifFailed += r.path else gifRates[r.path] = bytes / secs }
                    bytes?.let { it / secs }
                } ?: continue
                probe.update { p -> if (p is Probe.Ready && p.path == r.path) p.copy(info = p.info.copy(gifBytesPerSecond = rate)) else p }
                extraFiles.update { l -> l.map { if (it.path == r.path) it.copy(info = it.info.copy(gifBytesPerSecond = rate)) else it } }
            }
        }
    }

    /** The chosen file could not be copied or read: show the message under the file field. */
    fun unreadable() { probeJob?.cancel(); extrasJob?.cancel(); readingExtras.value = false; file.value = ""; probe.value = Probe.Error(MSG_FILE_UNREADABLE) }

    fun setFile(raw: String) = setFile(raw, moreToRead = false)

    private fun setFile(raw: String, moreToRead: Boolean) {
        val path = raw.trim().trim('"')
        file.value = path
        extrasJob?.cancel(); extraFiles.value = emptyList(); extrasNote.value = null
        readingExtras.value = moreToRead
        probeJob?.cancel()
        if (path.isEmpty() || !host.isFile(path)) { probe.value = if (path.isEmpty()) Probe.Idle else Probe.Error(MSG_UNREADABLE); return }
        probe.value = Probe.Reading
        refresh()
        probeJob = scope.launch {
            val info = host.probe(path)
            probe.value = when {
                info == null -> Probe.Error(MSG_UNREADABLE)
                !info.hasVideo && !info.hasAudio -> Probe.Error(MSG_NO_STREAMS)
                else -> Probe.Ready(path, info)
            }
            applyMode()
        }
    }

    fun setMode(m: ConvMode) { userChoseMode = true; wanted = m; mode.value = m; save { settings.setConverterMode(m.name.lowercase()) }; sampleGif() }

    fun setFormat(f: String) {
        formatFlow.value = f
        save { if (mode.value == ConvMode.Video) settings.setConverterFormatVideo(f) else settings.setConverterFormatAudio(f) }
        sampleGif()
    }

    fun setBitrate(b: String) { bitrate.value = b; save { settings.setConverterAudioBitrate(b) } }
    fun setQuality(q: String) { quality.value = q; save { settings.setConverterVideoQuality(q) } }
    fun setRemoveAudio(v: Boolean) { removeAudio.value = v }

    /** Remembered only when it differs from the default folder. */
    private fun dir0() = defaultFolder.value.ifEmpty { folderOf(file.value) }

    fun setDir(v: String) {
        val d = v.trim().takeIf { it.isNotEmpty() && it != dir0() }
        dirOverride.value = d
        save { settings.setConverterDir(d) }
    }

    fun chooseFolder() { scope.launch { host.pickFolder(dir.value)?.let(::setDir) } }

    private fun save(block: suspend () -> Unit) { scope.launch { block() } }

    val canConvert get() = probe.value is Probe.Ready && !ffmpegMissing.value && !readingExtras.value

    /** Enter in the file field: converts only when everything is ready (a file is chosen and read, FFmpeg present). */
    fun onEnter() { if (canConvert) convert() }

    /** Converts the chosen file and every extra one with the same settings, one row each. */
    fun convert() {
        refresh()
        val p = probe.value as? Probe.Ready ?: return
        if (!canConvert) return
        val files = listOf(p) + extraFiles.value
        synchronized(lock) { files.forEach { f -> convertOne(f, files.map { it.path }) } }
        pump()
    }

    private fun unfinished() = items.value.filterNot { it.status.isFinished }.mapNotNull { row -> tasks[row.id]?.let { row to it } }

    /** Lower-cased paths no new output may take: what unfinished rows write and read. */
    private fun busyPaths(except: Int = 0): Set<String> =
        unfinished().filter { it.first.id != except }.flatMapTo(HashSet()) { listOf(it.second.request.outputPath.lowercase(), it.second.request.inputPath.lowercase()) }

    private fun freeOutput(path: String, busy: Set<String>) = freePath(path) { it.lowercase() in busy || host.exists(it) }

    private fun convertOne(f: Probe.Ready, batch: List<String>) {
        val fmt = format
        val src = f.path
        val name = fileNameOf(src).substringBeforeLast('.', fileNameOf(src))
        var out = join(dir.value.ifEmpty { folderOf(src) }, "$name.$fmt")
        if (out.equals(src, ignoreCase = true)) out = join(folderOf(out), "${name}_converted.$fmt")
        val summary = "${fileNameOf(src).substringAfterLast('.', "").uppercase()} ➜ ${fmt.uppercase()}"
        val title = "${fileNameOf(src)} in ${fmt.uppercase()}"
        if (!appliesTo(f.info, mode.value)) {
            val why = if (mode.value == ConvMode.Video) MSG_SKIP_AUDIO_ONLY else MSG_SKIP_NO_AUDIO
            val skipped = ConvItem(nextId++, title, ConvStatus.Skipped, out, summary, percent = null, message = why)
            items.update { it + skipped }
            return
        }
        val req = ConvertRequest(0, src, out, fmt, bitrate.value, quality.value, removeAudio.value && mode.value == ConvMode.Video)
        val repeated = unfinished().any { (_, t) ->
            val r = t.request
            r.inputPath.equals(src, ignoreCase = true) && folderOf(r.outputPath).equals(folderOf(out), ignoreCase = true) &&
                r.targetFormat == req.targetFormat && r.audioBitrate == req.audioBitrate && r.videoQuality == req.videoQuality && r.removeAudio == req.removeAudio
        }
        if (repeated) return
        val busy = busyPaths() + batch.map { it.lowercase() }
        if (out.lowercase() in busy) out = freeOutput(out, busy) // no question: that file is not the user's to replace
        val id = nextId++
        tasks[id] = Task(req.copy(id = id, outputPath = out), summary, mode.value, f.info.durationSeconds)
        val status = if (host.exists(out)) ConvStatus.Conflict else ConvStatus.Queued
        items.update { it + ConvItem(id, title, status, out, summary) }
    }

    fun resolveConflict(id: Int, replace: Boolean) {
        synchronized(lock) {
            if (items.value.none { it.id == id && it.status == ConvStatus.Conflict }) return
            val t = tasks.getValue(id)
            val out = if (replace) t.request.outputPath else freeOutput(t.request.outputPath, busyPaths(except = id))
            tasks[id] = t.copy(request = t.request.copy(outputPath = out), replace = replace)
            update(id) { it.copy(status = ConvStatus.Queued, output = out) }
        }
        pump()
    }

    /** Starts the oldest waiting rows while there is a free slot. */
    private fun pump() {
        synchronized(lock) {
            while (jobs.size < MAX_RUNNING) {
                val id = items.value.firstOrNull { it.status == ConvStatus.Queued }?.id ?: break
                var t = tasks.getValue(id)
                // a file may have appeared while the row waited: nobody agreed to overwrite it
                if (!t.replace && host.exists(t.request.outputPath)) {
                    t = t.copy(request = t.request.copy(outputPath = freeOutput(t.request.outputPath, busyPaths(except = id))))
                    tasks[id] = t
                }
                update(id) { it.copy(status = ConvStatus.Running, output = t.request.outputPath) }
                start(t)
            }
        }
    }

    private fun start(task: Task) {
        val req = task.request
        val id = req.id
        val job = scope.launch {
            var started = timeSource.markNow()
            try {
                withContext(kotlinx.coroutines.Dispatchers.IO) {
                    try { host.mkdirs(folderOf(req.outputPath)) } catch (e: Exception) { host.warn("cannot create folder ${e::class.simpleName}: ${e.message}") }
                }
                started = timeSource.markNow()
                withContext(NonCancellable) { // a close in the middle of the insert must still find the id, or it stays "in_progress"
                    hist(id) {
                        history.insert(
                            HistoryEntry(
                                title = "Conversione: ${fileNameOf(req.outputPath)}", url = "", platform = "Convertitore", formatId = task.summary,
                                status = "in_progress", createdAt = Clock.System.now().toEpochMilliseconds(), kind = "conversion", sourcePath = req.inputPath,
                            ),
                        )
                    }?.let { synchronized(lock) { historyIds[id] = it } }
                }
                converter.convert(req).collect { e ->
                    when (e) {
                        is ConvertEvent.Progress -> {
                            val eta = e.percent?.takeIf { it >= 2 }?.let { formatDuration(started.elapsedNow().inWholeMilliseconds / 1000.0 * (100 - it) / it) }
                            update(id) { it.copy(percent = e.percent, eta = eta) }
                        }
                        is ConvertEvent.Done -> { learnSpeed(task, started.elapsedNow().inWholeMilliseconds / 1000.0); finish(id, req, ConvStatus.Done, "completed", e.path) }
                        is ConvertEvent.Failed -> if (cancelAsked(id)) finish(id, req, ConvStatus.Cancelled, "cancelled")
                            else finish(id, req, ConvStatus.Failed, "failed", message = e.error.message, detail = e.error.detail)
                        ConvertEvent.Cancelled -> finish(id, req, ConvStatus.Cancelled, "cancelled")
                    }
                }
            } catch (e: CancellationException) {
                withContext(NonCancellable) { finish(id, req, ConvStatus.Cancelled, "cancelled") }
                throw e
            } catch (e: Exception) {
                if (cancelAsked(id)) { finish(id, req, ConvStatus.Cancelled, "cancelled"); return@launch }
                finish(
                    id, req, ConvStatus.Failed, "failed", message = "Non sono riuscito ad avviare la conversione. Controlla che FFmpeg sia installato.",
                    detail = redactText("${e::class.simpleName}: ${e.message}"),
                )
            }
        }
        jobs[id] = job // under the lock, so the completion handler cannot run before this
        job.invokeOnCompletion { synchronized(lock) { jobs.remove(id) }; pump() } // also when cancelled before it ever ran
    }

    /** Remembers how fast this mode converted (moving average); skipped when the duration or the time is unknown. */
    private suspend fun learnSpeed(task: Task, wallSeconds: Double) {
        val m = task.mode
        val dur = task.duration
        if (dur == null || dur <= 0 || wallSeconds <= 0) return
        val flow = if (m == ConvMode.Video) speedVideo else speedAudio
        val v = blendSpeed(flow.value, dur / wallSeconds)
        flow.value = v
        try { if (m == ConvMode.Video) settings.setSpeedConvertVideo(v) else settings.setSpeedConvertAudio(v) }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) { host.warn("speed not saved: ${e::class.simpleName}") }
    }

    private fun cancelAsked(id: Int) = synchronized(lock) { id in cancelRequested }

    private fun update(id: Int, f: (ConvItem) -> ConvItem) = items.update { l -> l.map { if (it.id == id) f(it) else it } }

    /** A database error must never stop a conversion: log it, show a note under the row and go on. */
    private suspend fun <T> hist(id: Int, block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        host.warn("history write failed: ${e::class.simpleName}: ${e.message}")
        rowMessage.value = id to MSG_CONV_HISTORY_FAILED
        null
    }

    private suspend fun finish(
        id: Int, req: ConvertRequest, status: ConvStatus, historyStatus: String, path: String? = null, message: String = "", detail: String = "",
    ) {
        if (items.value.firstOrNull { it.id == id }?.status?.isFinished != false) return // already settled (e.g. cancel arrived twice) or removed
        val size = if (path != null) host.fileSize(path) else 0L
        update(id) {
            it.copy(
                status = status, percent = null, eta = null, message = message, detail = detail,
                output = path ?: it.output, // Android moves the result into the gallery: "Apri" must use where it really is
                title = if (status == ConvStatus.Done) fileNameOf(req.outputPath) else it.title,
                summary = if (status == ConvStatus.Done) "${req.outputPath.substringAfterLast('.').uppercase()} · ${formatSize(size)}" else it.summary,
            )
        }
        synchronized(lock) { historyIds[id] }?.let { hid -> hist(id) { history.update(hid, historyStatus, path, if (path != null) size else null, message.ifEmpty { null }) } }
    }

    fun cancel(id: Int) {
        synchronized(lock) {
            when (items.value.firstOrNull { it.id == id }?.status) {
                ConvStatus.Conflict -> { items.update { l -> l.filter { it.id != id } }; return }
                // never started: nothing to stop and, like a dropped conflict, nothing for the history
                ConvStatus.Queued -> { update(id) { it.copy(status = ConvStatus.Cancelled, percent = null) }; return }
                else -> {}
            }
        }
        // Also cancel the job: before ffmpeg is registered converter.cancel does nothing; flow cancellation kills it and drops the partial.
        synchronized(lock) { cancelRequested += id }
        scope.launch {
            converter.cancel(id)
            val job = synchronized(lock) { jobs[id] }
            withTimeoutOrNull(2_000) { job?.join() } // normal path: the converter reports Cancelled by itself
            job?.cancel()
        }
    }

    fun hasActiveWork() = items.value.any { !it.status.isFinished }

    /** Window close: drops rows not started yet (so none starts now), stops every running conversion and waits for its cleanup. */
    suspend fun cancelAll() {
        val running = synchronized(lock) {
            items.update { l -> l.filter { it.status != ConvStatus.Conflict && it.status != ConvStatus.Queued } }
            jobs.values.toList()
        }
        running.forEach { it.cancel() }
        running.joinAll()
    }

    fun open(item: ConvItem) {
        rowMessage.value = if (opener.exists(item.output) && opener.open(item.output)) null else item.id to MSG_OPEN_FAILED
    }

    fun showInFolder(item: ConvItem) {
        rowMessage.value = if (opener.exists(item.output) && opener.showInFolder(item.output)) null else item.id to MSG_FOLDER_FAILED
    }

    fun remove(id: Int) { items.update { l -> l.filter { it.id != id } } }
    fun clearFinished() { items.update { l -> l.filter { !it.status.isFinished } } }
}

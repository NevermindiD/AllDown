package it.uvd.app.ui.convert

import androidx.compose.ui.test.*
import it.uvd.app.App
import it.uvd.app.core.translateError
import it.uvd.app.db.AppDatabase
import it.uvd.app.db.AppSettings
import it.uvd.app.db.HistoryEntry
import it.uvd.app.db.openAppDb
import it.uvd.app.engine.ConvertEvent
import it.uvd.app.engine.ConvertRequest
import it.uvd.app.engine.EngineFiles
import it.uvd.app.engine.FfmpegConverter
import it.uvd.app.engine.MediaConverter
import it.uvd.app.ui.history.FileOpener
import it.uvd.app.ui.history.HistoryState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import java.io.File
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

internal class FakeConverter : MediaConverter {
    val requests = CopyOnWriteArrayList<ConvertRequest>()
    val channels = ConcurrentHashMap<Int, Channel<ConvertEvent>>()
    override fun convert(request: ConvertRequest): Flow<ConvertEvent> = flow {
        val ch = Channel<ConvertEvent>(Channel.UNLIMITED).also { channels[request.id] = it }
        requests += request // last: a test that sees the request may already send events and write files
        for (e in ch) { emit(e); if (e !is ConvertEvent.Progress) break }
    }
    /** Set it to make cancel break the stream instead (Android: killing ffmpeg closes its pipes). */
    var cancelFailsWith: Throwable? = null
    override suspend fun cancel(id: Int) { cancelFailsWith?.let { channels[id]?.close(it) } ?: channels[id]?.trySend(ConvertEvent.Cancelled) }
    fun send(id: Int, e: ConvertEvent) { channels[id]!!.trySend(e) }
}

internal class FakeConvertHost(
    var ffmpeg: Boolean = true, val info: MediaInfo? = VIDEO_INFO,
    val picked: List<String> = emptyList(), val infoByName: Map<String, MediaInfo?> = emptyMap(), val defDir: String = "",
    val sample: (String, Double, Double) -> Long? = { _, _, _ -> null },
) : ConvertHost {
    val sampled = CopyOnWriteArrayList<Triple<String, Double, Double>>()
    override suspend fun gifSampleBytes(path: String, startSeconds: Double, seconds: Double): Long? { sampled += Triple(path, startSeconds, seconds); return sample(path, startSeconds, seconds) }
    val made = mutableListOf<String>()
    override fun defaultDir() = defDir
    override fun mkdirs(path: String) { made.add(path); File(path).mkdirs() }
    override fun ffmpegAvailable() = ffmpeg
    override suspend fun pickFiles(): List<String> = picked
    override suspend fun pickFolder(current: String): String? = null
    override suspend fun probe(path: String) = if (File(path).name in infoByName) infoByName[File(path).name] else info
    override fun isFile(path: String) = File(path).isFile
    override fun exists(path: String) = File(path).exists()
    override fun fileSize(path: String) = File(path).length()
}

internal val VIDEO_INFO = MediaInfo(123_731_968, 754.0, 1280, 720, hasVideo = true, hasAudio = true)
private val AUDIO_INFO = MediaInfo(3_000_000, 180.0, null, null, hasVideo = false, hasAudio = true)

private class FakeOpener : FileOpener {
    val opened = mutableListOf<String>()
    override fun exists(path: String) = File(path).exists()
    override fun open(path: String) = opened.add(path)
    val shown = mutableListOf<String>()
    override fun showInFolder(path: String) = shown.add(path) && File(path).exists()
}

@OptIn(ExperimentalTestApi::class)
class ConvertStateTest {
    private val dir = Files.createTempDirectory("uvd-conv").toFile()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val converter = FakeConverter()
    private val opener = FakeOpener()
    private val db: AppDatabase = openAppDb(File(dir, "t.db").absolutePath)
    private val src = File(dir, "ragu.mp4").apply { writeText("video") }.absolutePath

    @AfterTest fun tearDown() { runBlocking { scope.coroutineContext[Job]?.cancelAndJoin() }; db.close(); dir.deleteRecursively() }

    private fun state(host: ConvertHost = FakeConvertHost()) = ConvertState(scope, converter, db.history(), AppSettings(db.settings()), host, opener)

    private fun until(what: String = "condition", c: () -> Boolean) {
        val end = System.currentTimeMillis() + 15_000 // generous: the full suite runs many UI tests in parallel
        while (!c() && System.currentTimeMillis() < end) Thread.sleep(10)
        assertTrue(c(), "timeout: $what")
    }

    private fun ready(s: ConvertState) { s.setFile(src); until("probe") { s.probe.value is Probe.Ready } }
    private fun rows(): List<HistoryEntry> = runBlocking { db.history().list(50) }
    private fun out(name: String) = File(dir, name).absolutePath

    @Test fun gifSampleFeedsTheEstimateOnlyForVideoGif() {
        val host = FakeConvertHost(sample = { _, _, _ -> 3_000_000L })
        val s = state(host); ready(s)
        s.setFormat("mp4"); s.setMode(ConvMode.Audio); s.setFormat("mp3")
        Thread.sleep(100) // negative check: nothing may start
        assertTrue(host.sampled.isEmpty())
        s.setMode(ConvMode.Video); s.setFormat("mp4")
        Thread.sleep(100)
        assertTrue(host.sampled.isEmpty())
        s.setFormat("gif")
        until("rate") { (s.probe.value as? Probe.Ready)?.info?.gifBytesPerSecond != null }
        val info = (s.probe.value as Probe.Ready).info
        assertEquals(1_000_000.0, info.gifBytesPerSecond)
        assertEquals(listOf(Triple(src, 375.5, 3.0)), host.sampled.toList())
        assertEquals(1_000_000L * 754, estimateConvertBytes(info, ConvMode.Video, "gif", "", ""))
        s.setFormat("mp4"); s.setFormat("gif") // same path again: cached, not sampled twice
        Thread.sleep(100)
        assertEquals(1, host.sampled.size)
    }

    @Test fun gifSampleFailureIsNotRetried() {
        val host = FakeConvertHost()
        val s = state(host); ready(s)
        s.setFormat("gif"); until("one try") { host.sampled.size == 1 }
        Thread.sleep(100) // let the failure be recorded
        s.setFormat("mp4"); s.setFormat("gif"); Thread.sleep(100)
        assertEquals(1, host.sampled.size); assertNull((s.probe.value as Probe.Ready).info.gifBytesPerSecond)
    }

    @Test fun progressThenDoneIsRecorded() {
        val s = state(); ready(s)
        assertEquals("118.0 MB · 12:34 · 1280×720", (s.probe.value as Probe.Ready).info.summary)
        until("default folder = the source file's folder") { s.dir.value == dir.absolutePath } // set asynchronously
        s.setMode(ConvMode.Audio); s.setFormat("mp3"); s.convert()
        until("request") { converter.requests.size == 1 }
        assertEquals(out("ragu.mp3"), converter.requests.single().outputPath)
        converter.send(1, ConvertEvent.Progress(40.0))
        until("progress") { s.items.value.single().percent == 40.0 }
        File(out("ragu.mp3")).writeText("done!!")
        converter.send(1, ConvertEvent.Done(out("ragu.mp3")))
        until("done") { s.items.value.single().status == ConvStatus.Done }
        assertEquals("ragu.mp3", s.items.value.single().title)
        until("history") { rows().singleOrNull()?.status == "completed" }
        val e = rows().single()
        assertEquals("conversion", e.kind); assertEquals("completed", e.status); assertEquals(src, e.sourcePath); assertEquals(out("ragu.mp3"), e.filePath)
        s.open(s.items.value.single()); assertEquals(listOf(out("ragu.mp3")), opener.opened)
        assertNull(runBlocking { AppSettings(db.settings()).converterDir() }) // the default folder is not remembered
    }

    @Test fun openUsesWhereTheResultWasMoved() { // Android: the converter publishes the output to the gallery
        val s = state(); ready(s)
        s.setMode(ConvMode.Audio); s.setFormat("mp3"); s.convert()
        until("request") { converter.requests.size == 1 }
        val moved = File(dir, "gallery-copy.mp3").apply { writeText("done") }.absolutePath
        converter.send(1, ConvertEvent.Done(moved))
        until("done") { s.items.value.single().status == ConvStatus.Done }
        s.open(s.items.value.single()); assertEquals(listOf(moved), opener.opened); assertNull(s.rowMessage.value)
    }

    @Test fun cancelAfterReplaceKeepsTheOldFile() {
        File(out("ragu.mp3")).writeText("old")
        val s = state(); ready(s); s.setMode(ConvMode.Audio); s.convert(); s.resolveConflict(1, replace = true)
        until("request") { converter.requests.size == 1 }
        s.cancel(1)
        until("cancelled") { s.items.value.single().status == ConvStatus.Cancelled }
        assertEquals("old", File(out("ragu.mp3")).readText())
        until("history") { rows().singleOrNull()?.status == "cancelled" }
    }

    @Test fun cancelThatBreaksTheStreamIsStillACancel() {
        converter.cancelFailsWith = java.io.IOException("Stream closed")
        val s = state(); ready(s); s.setMode(ConvMode.Audio); s.convert()
        until("request") { converter.requests.size == 1 }
        s.cancel(1)
        until("cancelled") { s.items.value.single().status == ConvStatus.Cancelled }
        assertEquals("", s.items.value.single().message)
        until("history") { rows().singleOrNull()?.status == "cancelled" }
    }

    @Test fun ffmpegMessageGoesAwayWhenTheEngineIsReady() = runComposeUiTest {
        val host = FakeConvertHost(ffmpeg = false)
        val s = state(host)
        val installing = object : it.uvd.app.ui.download.EngineSetup { // never finishes: the test drives the status
            override fun isReady() = false
            override fun install() = flow<it.uvd.app.ui.download.SetupEvent> { kotlinx.coroutines.awaitCancellation() }
        }
        val d = it.uvd.app.ui.download.DownloadState(scope, it.uvd.app.ui.download.FakeEngine(), db.history(), AppSettings(db.settings()), it.uvd.app.ui.download.FakeHost(), installing)
        until("installing") { d.engineStatus.value is it.uvd.app.ui.download.EngineStatus.Installing }
        setContent { App(dark = false, download = d, convert = s) }
        waitUntil(timeoutMillis = 5000) { s.ffmpegMissing.value }
        host.ffmpeg = true // Scarica finished installing the engine
        d.engineStatus.value = it.uvd.app.ui.download.EngineStatus.Ready
        waitUntil(timeoutMillis = 5000) { !s.ffmpegMissing.value }
    }

    @Test fun existingOutputAsksThenKeepsBoth() {
        File(out("ragu.mp3")).writeText("old")
        val s = state(); ready(s); s.setMode(ConvMode.Audio); s.convert()
        assertEquals(ConvStatus.Conflict, s.items.value.single().status)
        assertTrue(converter.requests.isEmpty())
        s.resolveConflict(1, replace = false)
        until("request") { converter.requests.size == 1 }
        assertEquals(out("ragu (1).mp3"), converter.requests.single().outputPath)
        assertEquals("old", File(out("ragu.mp3")).readText())
    }

    @Test fun existingOutputCanBeReplaced() {
        File(out("ragu.mp3")).writeText("old")
        val s = state(); ready(s); s.setMode(ConvMode.Audio); s.convert(); s.resolveConflict(1, replace = true)
        until("request") { converter.requests.size == 1 }
        assertEquals(out("ragu.mp3"), converter.requests.single().outputPath)
    }

    @Test fun sameFormatAsSourceGetsSuffix() {
        val s = state(); ready(s); s.setMode(ConvMode.Video); s.setFormat("mp4"); s.convert()
        until("request") { converter.requests.size == 1 }
        assertEquals(out("ragu_converted.mp4"), converter.requests.single().outputPath)
    }

    @Test fun failedReplaceIsRecordedAndKeepsTheOldFile() {
        File(out("ragu.mp3")).writeText("old")
        val s = state(); ready(s); s.setMode(ConvMode.Audio); s.convert(); s.resolveConflict(1, replace = true)
        until("request") { converter.requests.size == 1 }
        converter.send(1, ConvertEvent.Failed(translateError("ERROR: No space left on device")))
        until("failed") { s.items.value.single().status == ConvStatus.Failed }
        assertTrue(s.items.value.single().message.isNotEmpty())
        assertEquals("old", File(out("ragu.mp3")).readText())
        until("history") { rows().singleOrNull()?.status == "failed" }
        assertEquals("conversion", rows().single().kind); assertTrue(rows().single().errorMessage!!.isNotEmpty())
    }

    @Test fun missingFfmpegBlocksConvert() {
        val s = state(FakeConvertHost(ffmpeg = false)); ready(s); s.convert()
        assertTrue(s.items.value.isEmpty()); assertFalse(s.canConvert)
    }

    @Test fun chosenFolderIsRemembered() {
        val s = state(); ready(s)
        s.setDir(dir.absolutePath); until("noop") { true }
        assertNull(runBlocking { AppSettings(db.settings()).converterDir() })
        val other = File(dir, "other").apply { mkdir() }.absolutePath
        s.setDir(other)
        until("saved") { runBlocking { AppSettings(db.settings()).converterDir() } == other }
        assertEquals(other, s.dir.value)
    }

    @Test fun defaultFolderIsTheDownloadFolder() {
        val dl = File(dir, "dl").absolutePath
        val s = state(FakeConvertHost(defDir = dl)); ready(s)
        until("default") { s.dir.value == dl }
        s.setMode(ConvMode.Audio); s.setFormat("mp3"); s.convert()
        until("request") { converter.requests.size == 1 }
        assertEquals(File(dl, "ragu.mp3").absolutePath, File(converter.requests.single().outputPath).absolutePath)
    }

    @Test fun savedDownloadFolderBeatsTheHostDefault() {
        val saved = File(dir, "saved").absolutePath
        runBlocking { AppSettings(db.settings()).setDownloadDir(saved) }
        val s = state(FakeConvertHost(defDir = File(dir, "dl").absolutePath)); ready(s)
        until("saved default") { s.dir.value == saved }
    }

    @Test fun chosenFolderBeatsTheDownloadFolder() {
        val dl = File(dir, "dl").absolutePath; val other = File(dir, "other").absolutePath
        val s = state(FakeConvertHost(defDir = dl)); ready(s)
        s.setDir(other); until("chosen") { s.dir.value == other }
        s.convert(); until("request") { converter.requests.size == 1 }
        assertEquals(File(other, "ragu.mp4").absolutePath, File(converter.requests.single().outputPath).absolutePath)
    }

    @Test fun convertedRuleStillAppliesInTheDownloadFolder() {
        val s = state(FakeConvertHost(defDir = dir.absolutePath)); ready(s)
        until("default") { s.dir.value == dir.absolutePath }
        s.convert(); until("request") { converter.requests.size == 1 }
        assertEquals(out("ragu_converted.mp4"), converter.requests.single().outputPath)
    }

    @Test fun showInFolderUsesTheOutputPath() {
        val s = state(); ready(s)
        s.setMode(ConvMode.Audio); s.setFormat("mp3"); s.convert()
        until("request") { converter.requests.size == 1 }
        File(out("ragu.mp3")).writeText("x")
        converter.send(1, ConvertEvent.Done(out("ragu.mp3")))
        until("done") { s.items.value.single().status == ConvStatus.Done }
        s.showInFolder(s.items.value.single())
        assertEquals(listOf(out("ragu.mp3")), opener.shown); assertNull(s.rowMessage.value)
        File(out("ragu.mp3")).delete(); s.showInFolder(s.items.value.single())
        assertEquals(MSG_FOLDER_FAILED, s.rowMessage.value?.second)
    }

    @Test fun qualityOnlyWhereTheCommandUsesIt() {
        assertTrue(qualityApplies(ConvMode.Video, "mp4")); assertFalse(qualityApplies(ConvMode.Video, "gif")); assertFalse(qualityApplies(ConvMode.Video, "avi"))
        assertTrue(qualityApplies(ConvMode.Audio, "mp3")); assertFalse(qualityApplies(ConvMode.Audio, "wav")); assertFalse(qualityApplies(ConvMode.Audio, "flac"))
    }

    private fun file(name: String) = File(dir, name).apply { writeText("x") }.absolutePath

    @Test fun videoModeStaysAvailableWhenAnyChosenFileHasVideo() { // first file audio, second video
        assertTrue(modeAvailable(ConvMode.Video, listOf(AUDIO_INFO, VIDEO_INFO)))
        assertFalse(modeAvailable(ConvMode.Video, listOf(AUDIO_INFO)))
        assertTrue(modeAvailable(ConvMode.Audio, listOf(AUDIO_INFO)))
    }

    @Test fun severalFilesMakeSeveralRequestsAndSkipTheIncompatibleOne() {
        val a = file("a.mp4"); val b = file("b.mp3"); val c = file("c.mp4")
        val s = state(FakeConvertHost(picked = listOf(a, b, c, File(dir, "gone.mp4").absolutePath), infoByName = mapOf("b.mp3" to AUDIO_INFO)))
        s.chooseFile()
        until("extras") { s.extrasNote.value != null }
        assertEquals(listOf(b, c), s.extraFiles.value.map { it.path }) // the missing file is dropped with a note
        assertEquals(MSG_SOME_UNREADABLE, s.extrasNote.value)
        until("probe") { s.probe.value is Probe.Ready }
        s.setFormat("mkv"); s.setRemoveAudio(true); s.convert()
        until("requests") { converter.requests.size == 2 }
        assertEquals(setOf(out("a.mkv"), out("c.mkv")), converter.requests.map { it.outputPath }.toSet())
        assertTrue(converter.requests.all { it.removeAudio })
        val skipped = s.items.value.single { it.status == ConvStatus.Skipped }
        assertEquals(MSG_SKIP_AUDIO_ONLY, skipped.message)
        assertTrue(s.items.value.none { it.status == ConvStatus.Failed })
    }

    @Test fun audioOnlyFileBlocksVideoAndGifAndSwitchesToAudio() {
        val s = state(FakeConvertHost(info = AUDIO_INFO)); ready(s)
        assertEquals(ConvMode.Audio, s.mode.value)
        assertEquals("Questo file ha solo l'audio", modeBlockedReason(ConvMode.Video, listOf(AUDIO_INFO)))
        assertNull(modeBlockedReason(ConvMode.Audio, listOf(AUDIO_INFO)))
    }

    @Test fun videoWithoutAudioBlocksAudioAndSwitchesToVideo() {
        val silent = VIDEO_INFO.copy(hasAudio = false)
        val s = state(FakeConvertHost(info = silent)); s.setMode(ConvMode.Audio); ready(s)
        assertEquals(ConvMode.Video, s.mode.value)
        assertEquals("Questo video non ha audio", modeBlockedReason(ConvMode.Audio, listOf(silent)))
        assertEquals("Questi video non hanno audio", modeBlockedReason(ConvMode.Audio, listOf(silent, silent)))
    }

    @Test fun skippedHintCountsFilesThatDoNotFit() {
        assertEquals("2 file su 3 verranno saltati: hanno solo l'audio", skippedHint(ConvMode.Video, listOf(VIDEO_INFO, AUDIO_INFO, AUDIO_INFO)))
        assertEquals("1 file su 2 verrà saltato: ha solo l'audio", skippedHint(ConvMode.Video, listOf(VIDEO_INFO, AUDIO_INFO)))
        assertEquals("1 file su 2 verrà saltato: non ha audio", skippedHint(ConvMode.Audio, listOf(VIDEO_INFO.copy(hasAudio = false), VIDEO_INFO)))
        assertNull(skippedHint(ConvMode.Video, listOf(VIDEO_INFO, VIDEO_INFO)))
        assertNull(skippedHint(ConvMode.Video, listOf(AUDIO_INFO))) // everything skipped = mode blocked instead
    }

    @Test fun modeSwitchesWhenAnExtraFileMakesTheChoiceInvalid() {
        val a = file("a.mp3"); val b = file("b.mp3")
        val s = state(FakeConvertHost(picked = listOf(a, b), info = AUDIO_INFO))
        s.chooseFile(); until("extras") { s.extraFiles.value.isNotEmpty() }
        assertEquals(ConvMode.Audio, s.mode.value)
    }

    @Test fun longGifWarnsWithTheEstimatedSize() {
        val long = VIDEO_INFO.copy(durationSeconds = 120.0)
        val bytes = estimateConvertBytes(long, ConvMode.Video, "gif", "", "")!!
        assertEquals("GIF molto lunga: verrà circa ${it.uvd.app.core.formatSize(bytes)}. Per le GIF meglio pezzi brevi.", gifWarning(listOf(long)))
        assertNull(gifWarning(listOf(VIDEO_INFO.copy(durationSeconds = 60.0))))
    }

    @Test fun gifEstimateIgnoresAudioFiles() {
        val v = VIDEO_INFO.copy(durationSeconds = 10.0)
        val only = estimateConvertBytes(v, ConvMode.Video, "gif", "", "")
        assertEquals(only, estimateTotal(listOf(v, AUDIO_INFO), ConvMode.Video, "gif", "", "", false))
        assertNull(estimateTotal(listOf(AUDIO_INFO), ConvMode.Video, "gif", "", "", false))
    }

    @Test fun sameContainerGetsAHintButIsNotBlocked() {
        val p = Probe.Ready("/x/clip.MP4", VIDEO_INFO)
        assertEquals(MSG_SAME_FORMAT, sameFormatHint(ConvMode.Video, "mp4", listOf(p)))
        assertNull(sameFormatHint(ConvMode.Video, "mkv", listOf(p)))
        assertNull(sameFormatHint(ConvMode.Audio, "mp3", listOf(Probe.Ready("/x/a.mp3", AUDIO_INFO.copy(hasAudio = false, hasVideo = true))))) // does not apply
        assertEquals(MSG_SAME_FORMAT, sameFormatHint(ConvMode.Audio, "mp3", listOf(Probe.Ready("/x/a.mp3", AUDIO_INFO))))
    }

    @Test fun sameNameFromTwoFoldersDoesNotCollide() {
        val sub = File(dir, "sub").apply { mkdir() }
        val a = file("x.mp4"); val b = File(sub, "x.mp4").apply { writeText("x") }.absolutePath
        val s = state(FakeConvertHost(picked = listOf(a, b)))
        s.chooseFile(); until("extras") { s.extraFiles.value.isNotEmpty() }; until("probe") { s.probe.value is Probe.Ready }
        s.setFormat("mkv"); s.convert()
        until("requests") { converter.requests.size == 2 }
        assertEquals(2, converter.requests.map { it.outputPath }.toSet().size)
    }

    @Test fun extrasAreClearedByANewChoiceOrPreselect() {
        val a = file("a.mp4"); val b = file("b.mp4")
        val s = state(FakeConvertHost(picked = listOf(a, b)))
        s.chooseFile(); until("extras") { s.extraFiles.value.size == 1 }
        s.setFile(a); assertTrue(s.extraFiles.value.isEmpty())
        s.chooseFile(); until("extras again") { s.extraFiles.value.size == 1 }
        s.preselect(b); assertTrue(s.extraFiles.value.isEmpty())
    }

    @Test fun removeAudioIsIgnoredInAudioMode() {
        val s = state(); ready(s); s.setRemoveAudio(true); s.setMode(ConvMode.Audio); s.convert()
        until("request") { converter.requests.size == 1 }
        assertFalse(converter.requests.single().removeAudio)
    }

    @Test fun moreOptionsIsClosedByDefaultAndTheTickReachesTheRequest() = runComposeUiTest {
        val s = state(); show(s); s.setFile(src)
        waitUntil(timeoutMillis = 5000) { s.probe.value is Probe.Ready }
        onNodeWithTag("conv-options").assertExists()
        onNodeWithTag("opt-no-audio").assertDoesNotExist()
        onNodeWithText("Altre opzioni", substring = true).performClick()
        onNodeWithTag("opt-no-audio").performClick()
        onNodeWithTag("convert").performClick()
        waitUntil(timeoutMillis = 5000) { converter.requests.size == 1 }
        assertTrue(converter.requests.single().removeAudio)
        runOnIdle { s.setFormat("gif") }
        onNodeWithTag("conv-options").assertDoesNotExist() // gif has no audio to remove
    }

    @Test fun parsesFfmpegHeader() {
        val video = """
            Input #0, mov,mp4,m4a,3gp,3g2,mj2, from 'a.mp4':
              Duration: 00:12:34.50, start: 0.000000, bitrate: 1500 kb/s
              Stream #0:0[0x1](und): Video: h264 (High) (avc1 / 0x31637661), yuv420p(progressive), 1280x720 [SAR 1:1 DAR 16:9], 1400 kb/s, 25 fps
              Stream #0:1[0x2](und): Audio: aac (LC) (mp4a / 0x6134706d), 44100 Hz, stereo, fltp, 128 kb/s
        """.trimIndent()
        val v = parseFfmpegHeader(video, 100)!!
        assertEquals(128, v.audioKbps); assertEquals(754.5, v.durationSeconds); assertEquals(1280 to 720, v.width to v.height); assertTrue(v.hasVideo && v.hasAudio)
        val mp3 = "  Duration: 00:03:00.02, start: 0.025057, bitrate: 128 kb/s\n  Stream #0:0: Audio: mp3, 44100 Hz, stereo, fltp, 128 kb/s\n  Stream #0:1: Video: mjpeg (Baseline), yuvj420p(pc), 500x500, 90k tbr (attached pic)"
        val a = parseFfmpegHeader(mp3, 100)!!
        assertFalse(a.hasVideo); assertTrue(a.hasAudio)
        assertNull(parseFfmpegHeader("a.txt: Invalid data found when processing input", 1))
    }

    @Test fun learnsConversionSpeedFromADoneRun() {
        val s = state(); ready(s)
        val clock = kotlin.time.TestTimeSource(); s.timeSource = clock
        assertNull(s.speedVideo.value)
        s.convert(); until("request") { converter.requests.size == 1 }
        clock += kotlin.time.Duration.parse("PT7.54S") // 754 media seconds in 7.54 s = 100x
        File(out("ragu.mp4")).writeText("done!!")
        converter.send(1, ConvertEvent.Done(out("ragu.mp4")))
        until("speed") { s.speedVideo.value != null }
        assertEquals(100.0, s.speedVideo.value!!, 0.001)
        assertNull(s.speedAudio.value)
        assertEquals(100.0, runBlocking { AppSettings(db.settings()).speedConvertVideo() }!!, 0.001)
        assertEquals(100.0, state().also { until("reload") { it.speedVideo.value != null } }.speedVideo.value!!, 0.001)
    }

    // --- screen ---

    private fun ComposeUiTest.show(s: ConvertState, history: HistoryState? = null) =
        setContent { App(dark = false, convert = s, history = history) }.also { onNodeWithTag("tab-Convert").performClick() }

    @Test fun audioOnlyFileDisablesVideo() = runComposeUiTest {
        val s = state(FakeConvertHost(info = AUDIO_INFO)); show(s)
        s.setFile(src)
        waitUntil(timeoutMillis = 5000) { s.probe.value is Probe.Ready }
        onNodeWithTag("mode-Video").assertIsNotEnabled(); onNodeWithTag("mode-Audio").assertIsEnabled().assertIsSelected()
        onNodeWithTag("file-summary").assertExists()
        // mp3 uses the bitrate, wav does not: the quality list is then switched off
        runOnIdle { s.setFormat("wav") }
        onNodeWithTag("select-Qualità").assertIsNotEnabled()
        runOnIdle { s.setFormat("mp3") }
        onNodeWithTag("select-Qualità").assertIsEnabled()
    }

    @Test fun convertShowsProgressThenOpen() = runComposeUiTest {
        val s = state(); show(s); s.setFile(src)
        waitUntil(timeoutMillis = 5000) { s.probe.value is Probe.Ready }
        runOnIdle { s.setMode(ConvMode.Audio) }
        onNodeWithTag("convert").assertIsEnabled().performClick()
        waitUntil(timeoutMillis = 5000) { converter.channels.containsKey(1) }
        converter.send(1, ConvertEvent.Progress(64.0))
        waitUntil(timeoutMillis = 5000) { onAllNodesWithText("Conversione 64%", substring = true).fetchSemanticsNodes().isNotEmpty() }
        onNodeWithText("Annulla").assertExists()
        File(out("ragu.mp3")).writeText("ok")
        converter.send(1, ConvertEvent.Done(out("ragu.mp3")))
        waitUntil(timeoutMillis = 5000) { onAllNodesWithText("Apri").fetchSemanticsNodes().isNotEmpty() }
        onNodeWithText("Apri").performClick()
        assertEquals(listOf(out("ragu.mp3")), opener.opened)
        onNodeWithText("Svuota").performClick()
        waitUntil(timeoutMillis = 5000) { onAllNodesWithText("Apri").fetchSemanticsNodes().isEmpty() }
    }

    @Test fun conflictRowOffersChoice() = runComposeUiTest {
        File(out("ragu.mkv")).writeText("old")
        val s = state(); show(s); s.setFile(src)
        waitUntil(timeoutMillis = 5000) { s.probe.value is Probe.Ready }
        runOnIdle { s.setFormat("mkv") }
        onNodeWithTag("convert").performClick()
        waitUntil(timeoutMillis = 5000) { onAllNodesWithText("Sostituisci").fetchSemanticsNodes().isNotEmpty() }
        onNodeWithText("Tieni entrambi").assertExists()
        onNodeWithText("Esiste già un file con questo nome").assertExists()
    }

    @Test fun missingFfmpegShowsMessageAndDisablesConverti() = runComposeUiTest {
        val s = state(FakeConvertHost(ffmpeg = false)); show(s); s.setFile(src)
        waitUntil(timeoutMillis = 5000) { s.probe.value is Probe.Ready }
        onNodeWithText(MSG_NO_FFMPEG).assertExists()
        onNodeWithTag("convert").assertIsNotEnabled()
    }

    @Test fun historyShowsConversionsWithoutRetry() = runComposeUiTest {
        val s = state(); ready(s); s.setMode(ConvMode.Audio); s.convert()
        until("request") { converter.requests.size == 1 }
        converter.send(1, ConvertEvent.Failed(translateError("ERROR: boom")))
        until("history") { rows().singleOrNull()?.status == "failed" }
        val h = HistoryState(db.history(), scope, opener, debounceMs = 0)
        setContent { App(dark = false, convert = s, history = h) }
        onNodeWithTag("tab-History").performClick()
        waitUntil(timeoutMillis = 5000) { onAllNodesWithText("Conversione: ragu.mp3", substring = true).fetchSemanticsNodes().isNotEmpty() }
        onNodeWithText("Non riuscito").assertExists()
        onAllNodesWithText("Riprova").assertCountEquals(0)
    }

    /** Real ffmpeg, only when UVD_SMOKE_DIR points at the engine-smoke folder (needs engine/ffmpeg and an mp4 in out/). */
    @Test fun realConversionToMp3() {
        val smoke = System.getenv("UVD_SMOKE_DIR") ?: return
        val input = File(smoke, "out").listFiles { f -> f.extension == "mp4" }?.firstOrNull() ?: return
        val target = File(dir, "smoke.mp3")
        val events = runBlocking { FfmpegConverter(EngineFiles(Path.of(smoke))).convert(ConvertRequest(1, input.path, target.path, "mp3")).toList() }
        assertTrue(events.last() is ConvertEvent.Done, events.toString())
        assertTrue(target.length() > 1000)
        val info = runBlocking { DesktopConvertHost(EngineFiles(Path.of(smoke))).probe(target.path) }!!
        assertTrue(info.hasAudio && !info.hasVideo && info.durationSeconds!! > 1, info.toString())
        val vinfo = runBlocking { DesktopConvertHost(EngineFiles(Path.of(smoke))).probe(input.path) }!!
        assertTrue(vinfo.hasVideo && vinfo.width!! > 0, vinfo.toString())
    }
}

/** Writes build/shots/convert-light.png (or UVD_SHOTS_DIR) for a manual visual check against finale.png. */
class ConvertShotTest {
    @Test fun renderConvertLight() {
        val dir = File(System.getenv("UVD_SHOTS_DIR") ?: "build/shots").apply { mkdirs() }
        val tmp = Files.createTempDirectory("uvd-convshot").toFile()
        val db = openAppDb(File(tmp, "t.db").absolutePath)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val conv = FakeConverter()
        val src = File(tmp, "ragu-bolognese.mp4").apply { writeText("x") }.absolutePath
        File(tmp, "ragu-bolognese.mkv").writeText("x")
        val s = ConvertState(scope, conv, db.history(), AppSettings(db.settings()), FakeConvertHost(), FakeOpener())
        fun until(c: () -> Boolean) { val end = System.currentTimeMillis() + 5000; while (!c() && System.currentTimeMillis() < end) Thread.sleep(10) }
        s.setFile(src); until { s.probe.value is Probe.Ready }
        s.setFormat("mkv"); s.setQuality("high")
        s.convert(); s.resolveConflict(1, replace = false); until { conv.channels.containsKey(1) }
        conv.send(1, ConvertEvent.Done(File(tmp, "ragu-bolognese (1).mkv").apply { writeText("done") }.path))
        s.setMode(ConvMode.Audio); s.setFormat("mp3"); s.convert(); until { conv.channels.containsKey(2) }
        conv.send(2, ConvertEvent.Progress(64.0)); until { s.items.value.size == 2 && s.items.value[1].percent == 64.0 }
        s.setMode(ConvMode.Video); s.setFormat("mkv")
        Thread.sleep(300)
        val scene = androidx.compose.ui.ImageComposeScene(1100, 720, androidx.compose.ui.unit.Density(1f)) { App(false, convert = s) }
        scene.render() // first frame lays the nav out; switch tab and render again
        val png = run {
            val sc = androidx.compose.ui.ImageComposeScene(1100, 720, androidx.compose.ui.unit.Density(1f)) {
                it.uvd.app.ui.UvdTheme(false) { it.uvd.app.ui.ConvertScreen(true, s) }
            }
            sc.render().encodeToData(org.jetbrains.skia.EncodedImageFormat.PNG)!!.bytes.also { sc.close() }
        }
        scene.close()
        File(dir, "convert-light.png").writeBytes(png)
        runBlocking { scope.coroutineContext[Job]?.cancelAndJoin() }; db.close(); tmp.deleteRecursively()
    }
}

package it.uvd.app.ui.convert

import androidx.compose.ui.test.*
import it.uvd.app.App
import it.uvd.app.core.UserError
import it.uvd.app.db.AppSettings
import it.uvd.app.db.SettingsDao
import it.uvd.app.db.openAppDb
import it.uvd.app.engine.ConvertEvent
import it.uvd.app.engine.ConvertRequest
import it.uvd.app.engine.EngineFiles
import it.uvd.app.engine.FfmpegConverter
import it.uvd.app.engine.MSG_NOT_SAVED
import it.uvd.app.ui.history.FileOpener
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.system.exitProcess

/** Stands in for ffmpeg: writes the last argument, then ends as [mode] says. */
object FakeFfmpeg {
    @JvmStatic fun main(args: Array<String>) {
        File(args.last()).writeText("new")
        when (args[0]) { "fail" -> exitProcess(1); "hang" -> Thread.sleep(60_000) }
    }
}

private val INFO_AUDIO = MediaInfo(3_000_000, 180.0, null, null, hasVideo = false, hasAudio = true)

class FfmpegConverterTargetTest {
    private val dir = Files.createTempDirectory("uvd-convt").toFile()
    private val target = File(dir, "old.mp3").apply { writeText("old") }

    @AfterTest fun tearDown() { dir.deleteRecursively() }

    private fun converter(mode: String) = FfmpegConverter(
        EngineFiles(dir.toPath()),
        listOf(File(System.getProperty("java.home"), "bin/java").path, "-cp", System.getProperty("java.class.path"), FakeFfmpeg::class.java.name, mode),
        null,
    )
    private fun request() = ConvertRequest(1, "in.mp4", target.path, "mp3")
    private fun names() = dir.list()!!.sorted()

    @Test fun successReplacesTheTargetAndLeavesNothingElse() = runBlocking {
        val events = withTimeout(30_000) { converter("ok").convert(request()).toList() }
        assertEquals(ConvertEvent.Done(target.path), events.last())
        assertEquals("new", target.readText()); assertEquals(listOf("old.mp3"), names())
    }

    @Test fun failureKeepsTheOldFile() = runBlocking {
        val events = withTimeout(30_000) { converter("fail").convert(request()).toList() }
        assertIs<ConvertEvent.Failed>(events.last())
        assertEquals("old", target.readText()); assertEquals(listOf("old.mp3"), names())
    }

    @Test fun cancelKeepsTheOldFile() = runBlocking {
        for (byJob in listOf(false, true)) {
            val c = converter("hang")
            val job = launch(Dispatchers.Default) { c.convert(request()).toList() }
            withTimeout(30_000) { while (names().size < 2) kotlinx.coroutines.delay(10) } // the partial, next to the old file
            assertEquals("old", target.readText())
            assertTrue(names().first { it != "old.mp3" }.endsWith(".mp3"), names().toString()) // ffmpeg picks the container from it
            if (byJob) job.cancel() else c.cancel(1)
            withTimeout(30_000) { job.join() }
            assertEquals("old", target.readText()); assertEquals(listOf("old.mp3"), names())
        }
    }

    @Test fun aTargetThatCannotBeReplacedFailsAndStays() = runBlocking {
        val folder = File(dir, "busy.mp3").apply { mkdir(); File(this, "keep").writeText("k") }
        val events = withTimeout(30_000) { converter("ok").convert(ConvertRequest(1, "in.mp4", folder.path, "mp3")).toList() }
        val e = assertIs<ConvertEvent.Failed>(events.last())
        assertEquals(MSG_NOT_SAVED, e.error.message)
        assertEquals("k", File(folder, "keep").readText()); assertEquals(listOf("busy.mp3", "old.mp3"), names())
    }
}

@OptIn(ExperimentalTestApi::class)
class ConvertFixesTest {
    private val dir = Files.createTempDirectory("uvd-convf").toFile()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val converter = FakeConverter()
    private val db = openAppDb(File(dir, "t.db").absolutePath)

    @AfterTest fun tearDown() { runBlocking { scope.coroutineContext[Job]?.cancelAndJoin() }; db.close(); dir.deleteRecursively() }

    private val opener = object : FileOpener {
        override fun exists(path: String) = File(path).exists()
        override fun open(path: String) = true
        override fun showInFolder(path: String) = true
    }

    private fun state(host: ConvertHost = FakeConvertHost(), dao: SettingsDao = db.settings()) =
        ConvertState(scope, converter, db.history(), AppSettings(dao), host, opener)

    private fun file(name: String) = File(dir, name).apply { writeText("x") }.absolutePath
    private fun out(name: String) = File(dir, name).absolutePath
    private fun rows() = runBlocking { db.history().list(50) }

    private fun until(what: String = "condition", c: () -> Boolean) {
        val end = System.currentTimeMillis() + 15_000
        while (!c() && System.currentTimeMillis() < end) Thread.sleep(10)
        assertTrue(c(), "timeout: $what")
    }

    private fun ready(s: ConvertState, path: String = file("ragu.mp4")) { s.setFile(path); until("probe of $path") { (s.probe.value as? Probe.Ready)?.path == path } }

    private fun choose(s: ConvertState, extras: Int) {
        s.chooseFile()
        until("extras") { s.extraFiles.value.size == extras && !s.readingExtras.value }
        until("probe") { s.probe.value is Probe.Ready }
    }

    private fun statuses(s: ConvertState) = s.items.value.map { it.status }

    @Test fun aSecondConvertiIsIgnored() {
        val s = state(); ready(s); s.setMode(ConvMode.Audio)
        s.convert(); s.convert()
        assertEquals(1, s.items.value.size)
        s.setBitrate("320k"); s.convert() // other settings: a real second request, on a free name
        assertEquals(listOf(out("ragu.mp3"), out("ragu (1).mp3")), s.items.value.map { it.output })
        assertTrue(ConvStatus.Conflict !in statuses(s))
    }

    @Test fun neverOffersToOverwriteAnotherChosenFile() {
        val a = file("z.mp4"); val b = file("z.mkv")
        val s = state(FakeConvertHost(picked = listOf(a, b))); choose(s, 1)
        s.setFormat("mp4"); s.convert()
        assertTrue(ConvStatus.Conflict !in statuses(s), s.items.value.toString())
        assertEquals(listOf(out("z_converted.mp4"), out("z (1).mp4")), s.items.value.map { it.output })
    }

    @Test fun keepBothAvoidsTheNamesOfRunningConversions() {
        val s = state(); ready(s); s.setMode(ConvMode.Audio)
        file("ragu.mp3")
        s.convert() // conflict on ragu.mp3
        ready(s, file("ragu (1).wav")); s.convert() // runs on "ragu (1).mp3"
        s.resolveConflict(1, replace = false)
        assertEquals(out("ragu (2).mp3"), s.items.value.first().output)
    }

    private fun five(): ConvertState {
        val s = state(FakeConvertHost(picked = (1..5).map { file("v$it.mp4") }))
        choose(s, 4); s.setFormat("mkv"); s.convert()
        until("two started") { converter.requests.size == 2 }
        return s
    }

    @Test fun atMostTwoRunAtATimeOldestFirst() {
        val s = five()
        Thread.sleep(150)
        assertEquals(2, converter.requests.size)
        assertEquals(List(2) { ConvStatus.Running } + List(3) { ConvStatus.Queued }, statuses(s))
        assertTrue(s.hasActiveWork())
        s.cancel(3) // queued: never starts, nothing recorded
        assertEquals(ConvStatus.Cancelled, statuses(s)[2])
        converter.send(1, ConvertEvent.Failed(UserError("no", "")))
        until("next") { converter.requests.size == 3 }
        assertEquals(4, converter.requests.last().id)
        converter.send(2, ConvertEvent.Done(out("v2.mkv")))
        until("last") { converter.requests.size == 4 }
        s.cancel(4); s.cancel(5)
        until("all over") { s.items.value.all { it.status.isFinished } }
        until("history") { rows().size == 4 && rows().none { it.status == "in_progress" } }
    }

    @Test fun closingStartsNothingFromTheQueue() {
        val s = five()
        runBlocking { s.cancelAll() }
        Thread.sleep(150)
        assertEquals(2, converter.requests.size)
        assertTrue(!s.hasActiveWork(), s.items.value.toString())
        assertTrue(rows().none { it.status == "in_progress" })
    }

    @Test fun convertiWaitsUntilEveryChosenFileIsRead() {
        val gate = CompletableDeferred<Unit>()
        val a = file("a.mp4"); val b = file("b.mp4")
        val base = FakeConvertHost(picked = listOf(a, b))
        val s = state(object : ConvertHost by base {
            override suspend fun probe(path: String): MediaInfo? { if (path == b) gate.await(); return base.probe(path) }
        })
        s.chooseFile(); until("first read") { s.probe.value is Probe.Ready }
        s.setFormat("mkv")
        assertTrue(!s.canConvert); s.onEnter(); s.convert()
        assertTrue(s.items.value.isEmpty())
        gate.complete(Unit); until("all read") { s.canConvert }
        s.convert(); assertEquals(2, s.items.value.size)
    }

    @Test fun anAudioFileChosenFirstDoesNotChangeTheWantedType() {
        val a = file("a.mp3"); val b = file("b.mp4")
        val s = state(FakeConvertHost(picked = listOf(a, b), infoByName = mapOf("a.mp3" to INFO_AUDIO)))
        choose(s, 1)
        until("type stays Video") { s.mode.value == ConvMode.Video }
        ready(s, a); until("only audio: forced") { s.mode.value == ConvMode.Audio }
        ready(s, b); until("and back") { s.mode.value == ConvMode.Video }
    }

    @Test fun theRememberedTypeLoadedLateStillObeysTheFiles() {
        runBlocking { AppSettings(db.settings()).setConverterMode("audio") }
        val gate = CompletableDeferred<Unit>()
        val real = db.settings()
        val slow = object : SettingsDao by real {
            override suspend fun get(key: String): String? { gate.await(); return real.get(key) }
        }
        val s = state(FakeConvertHost(info = VIDEO_INFO.copy(hasAudio = false)), slow)
        ready(s)
        var seen = false
        scope.launch { s.formatVideo.collect { if (it == "mkv") seen = true } }
        runBlocking { real.put("converter_format_video", "mkv") }
        gate.complete(Unit); until("settings loaded") { seen }
        assertEquals(ConvMode.Video, s.mode.value)
    }

    @Test fun aFailedRowShowsTheDetails() = runComposeUiTest {
        val s = state(); ready(s); s.setMode(ConvMode.Audio); s.convert()
        until("request") { converter.requests.size == 1 }
        converter.send(1, ConvertEvent.Failed(UserError("Non è andata.", "boom detail")))
        until("failed") { s.items.value.single().status == ConvStatus.Failed }
        setContent { App(dark = false, convert = s) }
        onNodeWithTag("tab-Convert").performClick()
        onNodeWithText("boom detail").assertDoesNotExist()
        onNodeWithText("Mostra dettagli").performScrollTo().performClick()
        onNodeWithText("boom detail").assertExists()
        onNodeWithText("Nascondi dettagli").performScrollTo().performClick()
        onNodeWithText("boom detail").assertDoesNotExist()
    }
}

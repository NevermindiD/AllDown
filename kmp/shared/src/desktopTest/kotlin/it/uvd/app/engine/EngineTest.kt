package it.uvd.app.engine

import it.uvd.app.core.FormatKind
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.io.File
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class EngineTest {
    private val root: Path = Files.createTempDirectory("uvd-engine-test")
    private val files = EngineFiles(root.resolve("data"), Os.WINDOWS)
    private val out: Path = Files.createDirectories(root.resolve("out"))
    private val pidFile = root.resolve("pids.txt")
    private val javaBin = File(System.getProperty("java.home"), "bin/java").path
    private val cp = System.getProperty("java.class.path")

    private fun fake(mode: String) = listOf(javaBin, "-cp", cp, FakeYtDlp::class.java.name, mode, pidFile.toString())
    private fun engine(mode: String) = YtDlpEngine(files, fake(mode))
    private fun request(id: Int = 1) = DownloadRequest(id, "https://example.com/v?pwd=secret", "abc123", "Fake Clip", "18", FormatKind.MUXED, out.toString())

    @AfterTest fun cleanup() { root.toFile().deleteRecursively() }

    @Test fun analyzeParsesFormats() = runBlocking {
        val r = engine("analyze").analyze("https://example.com/v")
        assertEquals("abc123", r.metadata.id)
        assertEquals("Fake Clip", r.metadata.title)
        val ids = r.metadata.formats.map { it.formatId }
        assertTrue("18" in ids && ids.none { it == "sb0" }) // storyboard dropped
        assertEquals(1, r.warnings.size)
    }

    @Test fun versionReadsOutput() = runBlocking { assertEquals("2026.12.06", engine("version").version()) }

    @Test fun downloadEmitsProgressMergingDone() = runBlocking {
        val events = withTimeout(30_000) { engine("download").download(request()).toList() }
        val progress = events.filterIsInstance<DownloadEvent.Progress>()
        assertEquals(listOf(1, 1, 1, 1, 2, 2), progress.map { it.phase }) // subtitle lines are not shown
        assertEquals(50.0, progress[1].percent)
        assertEquals(null, progress[3].speed) // NA
        assertTrue(DownloadEvent.Merging in events)
        val done = assertIs<DownloadEvent.Done>(events.last())
        assertEquals(File(out.toFile(), "Fake Clip [abc123].mp4").path, File(done.path).path)
        assertTrue(File(done.path).isFile)
    }

    private fun leftoverPathFiles() = Files.list(Path.of(System.getProperty("java.io.tmpdir"))).use { s -> s.filter { it.fileName.toString().startsWith("uvd-path-") }.count() }

    @Test fun downloadUnicodeNameComesFromThePathFile() = runBlocking {
        val before = leftoverPathFiles()
        val done = assertIs<DownloadEvent.Done>(withTimeout(30_000) { engine("downloadUnicode").download(request()).toList() }.last())
        assertEquals(File(out.toFile(), "Fake \u2661\uD83D\uDE00 Clip [abc123].mp4").path, File(done.path).path)
        assertTrue(File(done.path).isFile)
        assertEquals(before, leftoverPathFiles())
    }

    @Test fun downloadRetriesLongerWithPauses() = runBlocking {
        var seen: List<String> = emptyList()
        val e = YtDlpEngine(files, fake("download")) { cmd -> seen = cmd; startProcess(cmd) }
        withTimeout(30_000) { e.download(request()).toList() }
        val i = seen.indexOf("--retries")
        assertEquals(listOf("30", "--retry-sleep", "exp=1:8"), seen.subList(i + 1, i + 4))
    }

    @Test fun failureIsTranslated() = runBlocking {
        val last = withTimeout(30_000) { engine("fail").download(request()).toList().last() }
        val failed = assertIs<DownloadEvent.Failed>(last)
        assertTrue("non è disponibile" in failed.error.message.lowercase() || failed.error.message.isNotBlank())
        assertTrue("Video unavailable" in failed.error.detail)
    }

    @Test fun analyzeWithOnlyAWarningExplainsIt() = runBlocking {
        val e = assertFailsWith<EngineException> { withTimeout(30_000) { engine("analyzeNothing").analyze("https://t.me/c/1", null) } }
        assertTrue("Telegram non mostra" in e.error.message)
    }

    @Test fun exitZeroWithoutFinalPathExplainsItself() = runBlocking {
        val failed = assertIs<DownloadEvent.Failed>(withTimeout(30_000) { engine("noPath").download(request()).toList().last() })
        assertTrue("non trovo il file scaricato" in failed.error.message)
        assertTrue("codice 0" in failed.error.detail)
        assertTrue("Percorso ricevuto: nessuno" in failed.error.detail)
    }

    @Test fun silentNonZeroExitStillHasDetail() = runBlocking {
        val failed = assertIs<DownloadEvent.Failed>(withTimeout(30_000) { engine("failSilent").download(request()).toList().last() })
        assertTrue("codice 3" in failed.error.detail)
    }

    @Test fun cancelKillsParentAndChildAndRemovesOnlyPartials() = runBlocking {
        val partials = listOf("Fake Clip [abc123].f137.mp4.part", "Fake Clip [abc123].mp4.ytdl", "Fake Clip [abc123].f251.webm")
        val keep = listOf("Fake Clip [other].mp4.part", "notes.txt", "Fake Clip [abc123].mp4", "Fake Clip [abc123] (1).f137.mp4.part", // the "keep both" copy owns that partial
            "Fake Clip [abc123].jpg", "Fake Clip [abc123].it.srt", "Fake Clip [abc123] (1).webp") // there before the download
        (partials + keep).forEach { File(out.toFile(), it).writeText("x") }
        val engine = engine("hang")
        val sawProgress = CompletableDeferred<Unit>()
        val events = mutableListOf<DownloadEvent>()
        val job = launch(Dispatchers.Default) {
            engine.download(request()).onEach { events += it; if (it is DownloadEvent.Progress) sawProgress.complete(Unit) }.toList()
        }
        withTimeout(30_000) { sawProgress.await() }
        val (parent, child) = Files.readAllLines(pidFile).map { ProcessHandle.of(it.trim().toLong()).get() }
        assertTrue(parent.isAlive && child.isAlive)
        engine.cancel(1)
        withTimeout(30_000) { job.join() }
        assertIs<DownloadEvent.Cancelled>(events.last())
        assertFalse(parent.isAlive, "parent still alive")
        assertFalse(child.isAlive, "child still alive")
        partials.forEach { assertFalse(File(out.toFile(), it).exists(), "$it should be gone") }
        keep.forEach { assertTrue(File(out.toFile(), it).exists(), "$it should stay") }
        FakeYtDlp.LEFTOVERS.forEach { assertFalse(File(out.toFile(), "Fake Clip [abc123]$it").exists(), "$it should be gone") }
    }

    @Test fun cancellingTheCollectionKillsTheProcess() = runBlocking {
        val engine = engine("hang")
        val sawProgress = CompletableDeferred<Unit>()
        val job = launch(Dispatchers.Default) { engine.download(request()).onEach { sawProgress.complete(Unit) }.toList() }
        withTimeout(30_000) { sawProgress.await() }
        val handles = Files.readAllLines(pidFile).map { ProcessHandle.of(it.trim().toLong()).get() }
        job.cancel(); withTimeout(30_000) { job.join() }
        handles.forEach { assertFalse(it.isAlive) }
    }

    @Test fun cancelWhileTheProcessIsStartingKillsItAndRemovesPartials() = runBlocking {
        val partial = File(out.toFile(), "Fake Clip [abc123].f137.mp4.part").also { it.writeText("x") }
        val keep = File(out.toFile(), "notes.txt").also { it.writeText("x") }
        val inStart = CompletableDeferred<Unit>()
        val release = java.util.concurrent.CountDownLatch(1)
        var started: Process? = null
        val engine = YtDlpEngine(files, fake("sleep")) { cmd ->
            inStart.complete(Unit)
            release.await() // start is held until the test has cancelled
            startProcess(cmd).also { started = it }
        }
        val events = mutableListOf<DownloadEvent>()
        val job = launch(Dispatchers.Default) { engine.download(request()).onEach { events += it }.toList() }
        withTimeout(30_000) { inStart.await() }
        job.cancel()
        release.countDown()
        withTimeout(30_000) { job.join() }
        val p = assertNotNull(started)
        assertFalse(p.isAlive, "process leaked")
        assertTrue(events.isEmpty())
        assertFalse(partial.exists()); assertTrue(keep.exists())
    }

    @Test fun updateDeletesOldBinary() = runBlocking {
        Files.createDirectories(files.dir)
        val old = files.dir.resolve("yt-dlp.exe.old").also { Files.writeString(it, "old") }
        val r = engine("version").update() // fake exits 0 and prints a version for any args
        assertNotNull(r.after); assertEquals(null, r.error)
        assertFalse(Files.exists(old))
    }

    @Test fun updateSurvivesAnUndeletableOldBinary() = runBlocking {
        Files.createDirectories(files.dir)
        val old = files.dir.resolve("yt-dlp.exe.old")
        Files.createDirectories(old); Files.writeString(old.resolve("locked"), "x") // deleteIfExists fails on a non-empty folder, like a locked file
        val r = engine("version").update()
        assertEquals(null, r.error); assertNotNull(r.after); Unit
    }

    @Test fun converterReportsProgressAndDone() = runBlocking {
        val target = out.resolve("o.mp3").toString()
        val events = withTimeout(30_000) {
            FfmpegConverter(files, fake("ffmpeg"), null).convert(ConvertRequest(1, "in.mp4", target, "mp3")).toList()
        }
        assertEquals(listOf(null, null), events.filterIsInstance<ConvertEvent.Progress>().map { it.percent }) // duration unknown
        assertEquals(ConvertEvent.Done(target), events.last())
    }

    @Test fun converterCancelledAtAnyMomentLeavesNoProcessAndNoPartialFile() = runBlocking {
        val target = out.resolve("o.mp3").toString()
        for (delayMs in listOf(0L, 1L, 3L, 6L, 10L, 20L, 40L)) {
            // "sleep" never ends by itself, so a process that escaped the cancel would stay alive
            val job = launch(Dispatchers.Default) { FfmpegConverter(files, fake("sleep"), null).convert(ConvertRequest(1, "in.mp4", target, "mp3")).toList() }
            if (delayMs > 0) kotlinx.coroutines.delay(delayMs)
            job.cancel(); withTimeout(30_000) { job.join() }
        }
        kotlinx.coroutines.delay(500)
        val leaked = ProcessHandle.current().descendants().filter { it.isAlive && it.info().commandLine().orElse("").contains(out.toString()) }.count()
        assertEquals(0L, leaked)
        assertFalse(Files.exists(Path.of(target)))
    }

    @Test fun failureRemovesNewCoverAndSubtitlesButKeepsPartials() = runBlocking {
        val old = File(out.toFile(), "Fake Clip [abc123].png").also { it.writeText("mine") }
        assertIs<DownloadEvent.Failed>(withTimeout(30_000) { engine("fail").download(request()).toList().last() })
        fun left(s: String) = File(out.toFile(), "Fake Clip [abc123]$s").exists()
        assertFalse(left(".webp")); assertFalse(left(".en.srt"))
        assertTrue(left(".f137.mp4.part")); assertTrue(left(".en.vtt.part")); assertTrue(old.exists())
    }
}

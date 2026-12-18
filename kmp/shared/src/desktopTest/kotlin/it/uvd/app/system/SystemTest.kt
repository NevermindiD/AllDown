package it.uvd.app.system

import it.uvd.app.core.FileVerdict
import it.uvd.app.engine.EngineFiles
import kotlinx.coroutines.runBlocking
import java.io.File
import java.nio.file.Files
import java.util.logging.Level
import java.util.logging.LogRecord
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SystemTest {
    private val dir = Files.createTempDirectory("uvd-sys")
    @AfterTest fun tearDown() { dir.toFile().deleteRecursively() }

    // no ffprobe in the temp engine folder: the readability step is skipped, header checks still run
    private val guard = FileGuard(EngineFiles(dir), dir.resolve("quarantine"), defender = null)

    private fun file(name: String, bytes: ByteArray) = dir.resolve(name).also { Files.write(it, bytes) }
    private fun mp4() = ByteArray(32).also { "ftypisom".toByteArray().copyInto(it, 4) }

    @Test fun probeAnswerWithoutAudioOrVideoStreamIsBlocked() {
        assertEquals(null, streamProblem(0, "video\naudio\n")); assertEquals(null, streamProblem(0, "audio\r\n"))
        assertEquals("no audio or video stream", streamProblem(0, "")); assertEquals("no audio or video stream", streamProblem(0, "subtitle\ndata\n"))
        assertEquals("ffprobe cannot read the file", streamProblem(1, "video\n"))
    }

    @Test fun validHeaderPasses() = runBlocking {
        assertEquals(FileVerdict.Ok, guard.verify(file("a.mp4", mp4()).toString()))
    }

    @Test fun fakeExecutableScriptAndWrongSignatureAreMovedNotDeleted() = runBlocking {
        for ((name, bytes) in listOf("a.mp4" to "MZ\u0090\u0000".toByteArray(), "b.mp4" to "#!/bin/sh\nrm".toByteArray(),
            "c.webm" to mp4(), "d.exe" to mp4(), "e.mkv" to "<html>".toByteArray())) {
            val src = file(name, bytes)
            val v = guard.verify(src.toString())
            assertTrue(v is FileVerdict.Blocked, name)
            assertFalse(Files.exists(src), "$name left in place")
            val moved = File(v.quarantinePath!!)
            assertTrue(moved.exists() && moved.name.endsWith("_$name.quarantined"), name)
            assertTrue(moved.readBytes().contentEquals(bytes), "$name content changed")
        }
    }

    @Test fun quarantineNeverOverwrites() {
        val q = dir.resolve("q")
        val a = quarantine(file("x.mp4", "one".toByteArray()), q)!!
        val b = quarantine(file("x.mp4", "two".toByteArray()), q)!!
        assertNotEquals(a, b)
        assertEquals("one", Files.readString(a)); assertEquals("two", Files.readString(b))
    }

    @Test fun quarantineFailureKeepsTheFile() {
        val blocker = file("not-a-dir", ByteArray(1))
        val src = file("x.mp4", ByteArray(4))
        assertNull(quarantine(src, blocker.resolve("sub")))
        assertTrue(Files.exists(src))
    }

    @Test fun secondInstanceIsRefusedUntilTheFirstReleases() {
        val first = SingleInstance(dir.toFile()); val second = SingleInstance(dir.toFile())
        assertTrue(first.tryAcquire())
        assertFalse(second.tryAcquire())
        first.release()
        assertTrue(second.tryAcquire()); second.release()
    }

    @Test fun signalWithoutListenerReturnsFalse() {
        assertFalse(SingleInstance(dir.toFile()).signalRunning())
    }

    @Test fun listenerCallsBackOnShowOnly() {
        val first = SingleInstance(dir.toFile()); val second = SingleInstance(dir.toFile())
        assertTrue(first.tryAcquire())
        val shown = java.util.concurrent.LinkedBlockingQueue<Boolean>()
        first.listen { shown.add(true) }
        val port = Files.readString(dir.resolve("app.port")).trim().toInt()
        java.net.Socket(java.net.InetAddress.getLoopbackAddress(), port).use { it.getOutputStream().write("NOPE\n".toByteArray()) }
        assertNull(shown.poll(500, java.util.concurrent.TimeUnit.MILLISECONDS))
        assertTrue(second.signalRunning())
        assertEquals(true, shown.poll(3, java.util.concurrent.TimeUnit.SECONDS))
        first.release()
    }

    @Test fun logHidesLinkSecrets() {
        val line = RedactingFormatter().format(LogRecord(Level.INFO, "fetching https://x.com/v?id=1&pwd=hunter2&token=abc"))
        assertTrue("pwd=***" in line && "token=***" in line && "hunter2" !in line, line)
    }
}

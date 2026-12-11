package it.uvd.app.engine

import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class InstallerTest {
    private val root: Path = Files.createTempDirectory("uvd-install-test")
    private val files = EngineFiles(root, Os.WINDOWS)

    @AfterTest fun cleanup() { root.toFile().deleteRecursively() }

    private fun hex(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }

    private class FakeHttp(val bodies: Map<String, ByteArray>, val texts: Map<String, String>) : HttpFetcher {
        override fun text(url: String) = texts[url]
        override fun file(url: String, dest: Path, onProgress: (Long, Long?) -> Unit) {
            val b = bodies.getValue(url); Files.write(dest, b); onProgress(b.size.toLong(), b.size.toLong())
        }
    }

    private fun zip(vararg entries: Pair<String, String>): ByteArray {
        val bo = ByteArrayOutputStream()
        ZipOutputStream(bo).use { z -> entries.forEach { (n, c) -> z.putNextEntry(ZipEntry(n)); z.write(c.toByteArray()); z.closeEntry() } }
        return bo.toByteArray()
    }

    private val ytUrl = "https://github.com/yt-dlp/yt-dlp/releases/latest/download/yt-dlp.exe"
    private val sumsUrl = "https://github.com/yt-dlp/yt-dlp/releases/latest/download/SHA2-256SUMS"

    @Test fun installsWhenChecksumMatches() = runBlocking {
        val exe = "binary".toByteArray()
        val ff = zip("ffmpeg-9.1/bin/ffmpeg.exe" to "F", "ffmpeg-9.1/bin/ffprobe.exe" to "P", "ffmpeg-9.1/bin/ffplay.exe" to "L", "../evil.txt" to "x")
        val deno = zip("deno.exe" to "D")
        val ffUrl = "https://github.com/BtbN/FFmpeg-Builds/releases/download/latest/ffmpeg-master-latest-win64-gpl.zip"
        val denoUrl = "https://github.com/denoland/deno/releases/latest/download/deno-x86_64-pc-windows-msvc.zip"
        val http = FakeHttp(
            mapOf(ytUrl to exe, ffUrl to ff, denoUrl to deno),
            mapOf(sumsUrl to "${hex("other".toByteArray())}  yt-dlp_linux\n${hex(exe)}  yt-dlp.exe\n", "https://github.com/BtbN/FFmpeg-Builds/releases/download/latest/checksums.sha256" to "${hex(ff)}  ffmpeg-master-latest-win64-gpl.zip\n"), // deno: no checksum published
        )
        val installer = EngineInstaller(files, http, "amd64")
        assertEquals(3, installer.missing().size)
        val events = installer.install().toList()
        assertEquals(3, events.count { it is InstallEvent.Installed }, events.toString())
        assertEquals("binary", Files.readString(files.ytDlp))
        assertEquals("F", Files.readString(files.ffmpeg)); assertEquals("P", Files.readString(files.ffprobe)); assertEquals("D", Files.readString(files.deno))
        assertFalse(Files.exists(files.dir.resolve("ffplay.exe")) || Files.exists(root.resolve("evil.txt")))
        assertTrue(installer.missing().isEmpty())
    }

    @Test fun rejectsChecksumMismatch() = runBlocking {
        val http = FakeHttp(mapOf(ytUrl to "tampered".toByteArray()), mapOf(sumsUrl to "${hex("real".toByteArray())}  yt-dlp.exe\n"))
        val events = EngineInstaller(files, http, "amd64").install(listOf(Component.YT_DLP)).toList()
        val failed = events.filterIsInstance<InstallEvent.Failed>().single()
        assertTrue("checksum" in failed.message)
        assertFalse(Files.exists(files.ytDlp))
        assertFalse(Files.exists(files.dir.resolve("yt-dlp.exe.download")))
    }

    @Test fun rejectsMissingRequiredChecksum() = runBlocking {
        val http = FakeHttp(mapOf(ytUrl to "x".toByteArray()), emptyMap())
        val events = EngineInstaller(files, http, "amd64").install(listOf(Component.YT_DLP)).toList()
        assertTrue(events.last() is InstallEvent.Failed)
        assertFalse(Files.exists(files.ytDlp))
    }

    @Test fun defaultDirsPerOs() {
        assertTrue(EngineFiles.defaultDataDir(Os.WINDOWS).toString().endsWith("UniversalVideoDownloader"))
        assertEquals("yt-dlp_linux", EngineFiles(root, Os.LINUX).ytDlp.fileName.toString())
        assertEquals("deno", EngineFiles(root, Os.MACOS).deno.fileName.toString())
    }
}

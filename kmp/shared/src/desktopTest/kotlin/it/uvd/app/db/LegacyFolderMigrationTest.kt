package it.uvd.app.db

import java.io.File
import java.nio.file.Files
import kotlin.test.*
import kotlinx.coroutines.runBlocking

class LegacyFolderMigrationTest {
    private val root = Files.createTempDirectory("uvd-mig").toFile()
    private val old = File(root, "old").apply { mkdirs() }
    private val new = File(root, "new")
    private val dbs = mutableListOf<AppDatabase>()
    private fun db() = openAppDb(File(root, "t.db").path).also { dbs += it }

    @AfterTest fun cleanup() { dbs.forEach { it.close() }; root.deleteRecursively() }

    private fun entry(path: String, src: String? = null) = HistoryEntry(title = "t", url = "u", platform = "p", status = "completed", createdAt = 1, filePath = path, sourcePath = src)

    @Test fun movesFilesKeepsStructureUpdatesHistoryAndSettingsAndRemovesOldFolder() = runBlocking {
        val a = File(old, "a.mp4").apply { writeText("A") }
        val b = File(old, "sub/b.mp3").apply { parentFile.mkdirs(); writeText("B") }
        val d = db(); val h = d.history(); val s = AppSettings(d.settings())
        val ia = h.insert(entry(a.path)); val ib = h.insert(entry("x", src = b.path))
        s.setDownloadDir(old.path); s.setConverterDir(old.path)
        assertEquals(2, migrateLegacyFolder(old.toPath(), new.toPath(), h, s))
        assertEquals("A", File(new, "a.mp4").readText()); assertEquals("B", File(new, "sub/b.mp3").readText())
        assertEquals(File(new, "a.mp4").path, h.get(ia)!!.filePath)
        assertEquals(File(new, "sub/b.mp3").path, h.get(ib)!!.sourcePath); assertEquals("x", h.get(ib)!!.filePath)
        assertEquals(new.path, s.downloadDir()); assertEquals(new.path, s.converterDir())
        assertFalse(old.exists())
        assertEquals(0, migrateLegacyFolder(old.toPath(), new.toPath(), h, s)) // idempotent
    }

    @Test fun clashGetsAFreeNameAndNothingIsOverwritten() = runBlocking {
        File(new, "a.mp4").apply { parentFile.mkdirs(); writeText("NEW") }
        val a = File(old, "a.mp4").apply { writeText("OLD") }
        val d = db(); val id = d.history().insert(entry(a.path))
        migrateLegacyFolder(old.toPath(), new.toPath(), d.history(), AppSettings(d.settings()))
        assertEquals("NEW", File(new, "a.mp4").readText()); assertEquals("OLD", File(new, "a (1).mp4").readText())
        assertEquals(File(new, "a (1).mp4").path, d.history().get(id)!!.filePath)
    }

    @Test fun missingOldFolderDoesNothingAndOtherSettingsStay() = runBlocking {
        old.deleteRecursively()
        val d = db(); val s = AppSettings(d.settings()); s.setDownloadDir("/mine")
        assertEquals(0, migrateLegacyFolder(old.toPath(), new.toPath(), d.history(), s))
        assertFalse(new.exists()); assertEquals("/mine", s.downloadDir())
    }

    @Test fun aFileThatCannotMoveStaysAndTheOthersStillMove() = runBlocking {
        File(old, "ok.mp4").writeText("1")
        // make the target parent unusable for one file: a regular file where a folder is needed
        File(old, "blocked").mkdirs(); File(old, "blocked/c.mp4").writeText("3"); new.mkdirs(); File(new, "blocked").writeText("not a folder")
        val d = db()
        val n = migrateLegacyFolder(old.toPath(), new.toPath(), d.history(), AppSettings(d.settings()))
        assertEquals(1, n)
        assertTrue(File(old, "blocked/c.mp4").exists()); assertTrue(File(old, "blocked").exists()) // not empty: kept
        assertEquals("1", File(new, "ok.mp4").readText())
    }
}

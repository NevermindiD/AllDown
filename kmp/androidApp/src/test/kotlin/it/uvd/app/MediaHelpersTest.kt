package it.uvd.app

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaHelpersTest {
    private val dir = Files.createTempDirectory("uvd-media").toFile()

    @Test fun copyKeepsASafeNameWithAFallback() {
        assertEquals("a_b.mp4", tempCopyFile(dir, "a/b.mp4").name)
        assertEquals("media", tempCopyFile(dir, null).name)
    }

    @Test fun twoCopiesOfTheSameNameNeverCollide() {
        val a = tempCopyFile(dir, "clip.mp4")
        val b = tempCopyFile(dir, "clip.mp4")
        assertTrue(a.path != b.path && a.name == "clip.mp4" && b.name == "clip.mp4")
        assertTrue(isInside(dir, a)); assertFalse(isInside(dir, File(dir.parentFile, "x.mp4"))); assertFalse(isInside(dir, dir))
    }

    @Test fun legacyGalleryPathMapsOnlyOurOldFolders() {
        assertEquals("Movies/AllDown/", migratedGalleryPath("Movies/Universal Video Downloader/"))
        assertEquals("Music/AllDown/sub/", migratedGalleryPath("Music/Universal Video Downloader/sub/"))
        assertEquals("Movies/AllDown", migratedGalleryPath("Movies/Universal Video Downloader"))
        assertEquals(null, migratedGalleryPath("Movies/Universal Video Downloader 2/"))
        assertEquals(null, migratedGalleryPath("Movies/AllDown/"))
        assertEquals(null, migratedGalleryPath("Download/Universal Video Downloader/"))
    }

    @Test fun purgeRemovesOnlyStaleFiles() {
        val old = File(dir, "old").apply { writeText("x"); setLastModified(1_000) }
        val fresh = File(dir, "fresh").apply { writeText("x") }
        assertEquals(1, purgeOlderThan(dir, 24 * 3600_000L, now = 1_000 + 25 * 3600_000L))
        assertFalse(old.exists()); assertTrue(fresh.exists())
        val oldCopy = File(dir, "in-1").apply { mkdirs(); File(this, "v.mp4").writeText("x"); setLastModified(1_000) }
        assertEquals(1, purgeOlderThan(dir, 24 * 3600_000L, now = 1_000 + 25 * 3600_000L)); assertFalse(oldCopy.exists())
    }
}

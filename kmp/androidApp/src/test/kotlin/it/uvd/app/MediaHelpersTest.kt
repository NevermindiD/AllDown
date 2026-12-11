package it.uvd.app

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaHelpersTest {
    private val dir = Files.createTempDirectory("uvd-media").toFile()

    @Test fun copyKeepsASafeNameAndFallsBackToTheId() {
        assertEquals("a_b.mp4", tempCopyFile(dir, "a/b.mp4", 7).name)
        assertEquals("media-7", tempCopyFile(dir, null, 7).name)
    }

    @Test fun twoCopiesOfTheSameNameNeverCollide() {
        val a = tempCopyFile(dir, "clip.mp4", 1)
        val b = tempCopyFile(dir, "clip.mp4", 1)
        assertTrue(a.path != b.path && a.name == "clip.mp4" && b.name == "clip.mp4")
        assertTrue(isInside(dir, a)); assertFalse(isInside(dir, File(dir.parentFile, "x.mp4"))); assertFalse(isInside(dir, dir))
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

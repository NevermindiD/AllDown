package it.uvd.app.db

import kotlinx.coroutines.runBlocking
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DbRecoveryTest {
    private val dir = Files.createTempDirectory("uvd-rec").toFile()
    private val opened = mutableListOf<OpenedDb>()
    @AfterTest fun cleanup() { opened.forEach { it.db.close() }; dir.deleteRecursively() }
    private fun open(f: File) = openAppDbRecovering(f.path).also { opened += it }

    @Test fun corruptFileIsMovedAsideWithSidecarsAndRecreated() {
        val f = File(dir, "uvd.db").apply { writeText("this is not a database at all, ".repeat(50)) }
        File(dir, "uvd.db-wal").writeText("wal"); File(dir, "uvd.db-shm").writeText("shm")
        val o = open(f)
        assertEquals(MSG_DB_RESET, o.notice)
        val b = assertNotNull(o.backup)
        assertTrue(b.readText().startsWith("this is not")); assertTrue(File(dir, "uvd.db-wal").let { !it.exists() || it.readText() != "wal" }) // no stale sidecar meets the new file
        assertEquals(0, runBlocking { o.db.history().count() }) // usable, empty
    }

    @Test fun healthyFileIsLeftAlone() {
        val f = File(dir, "uvd.db")
        open(f).also { runBlocking { it.db.history().insert(HistoryEntry(title = "a", url = "u", platform = "p", status = "completed", createdAt = 1)) }; it.db.close() }
        opened.clear()
        val o = open(f)
        assertNull(o.notice); assertNull(o.backup)
        assertEquals(1, runBlocking { o.db.history().count() })
        assertTrue(dir.listFiles()!!.none { ".corrupt-" in it.name })
    }

    @Test fun unreadableForOtherReasonsIsNotMoved() {
        val f = File(dir, "uvd.db").apply { mkdir() } // cannot be opened as a database, but is not "corrupt"
        val o = open(f)
        assertEquals(MSG_DB_LOCKED, o.notice); assertNull(o.backup)
        assertTrue(f.isDirectory && dir.listFiles()!!.none { ".corrupt-" in it.name })
    }
}

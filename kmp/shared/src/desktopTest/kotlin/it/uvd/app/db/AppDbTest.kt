package it.uvd.app.db

import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import java.io.File
import java.nio.file.Files
import kotlin.test.*
import kotlinx.coroutines.runBlocking

class AppDbTest {
    private val dir = Files.createTempDirectory("uvd-db").toFile()
    private val driver = BundledSQLiteDriver()
    private val dbs = mutableListOf<AppDatabase>()

    @AfterTest fun cleanup() { dbs.forEach { it.close() }; dir.deleteRecursively() }

    private fun open(name: String = "app.db") = openAppDb(File(dir, name).path).also { dbs += it }
    private fun e(i: Int, title: String, platform: String, status: String = "completed") =
        HistoryEntry(title = title, url = "https://x/$i", platform = platform, status = status, createdAt = i * 1000L)

    @Test fun dao() = runBlocking {
        val dao = open().history()
        val ids = listOf(e(1, "Alpha", "YouTube"), e(2, "Beta", "Vimeo"), e(3, "Gamma", "YouTube", "in_progress")).map { dao.insert(it) }
        assertEquals(3, dao.count())
        assertEquals(listOf("Gamma", "Beta", "Alpha"), dao.list(10, 0).map { it.title })
        assertEquals(listOf("Beta"), dao.list(1, 1).map { it.title })
        assertEquals(listOf("Gamma", "Alpha"), dao.search("tube", 10).map { it.title })
        assertEquals(listOf("Alpha"), dao.search("tube", 10, 1).map { it.title })
        assertEquals(listOf("Beta"), dao.search("bet", 10).map { it.title })
        assertEquals(1, dao.markInterrupted())
        assertEquals("interrupted", dao.get(ids[2])!!.status)
        dao.update(ids[0], "failed", errorMessage = "boom")
        dao.update(ids[0], "completed", filePath = "/f.mp4", fileSize = 9)
        dao.get(ids[0])!!.let { assertEquals("completed", it.status); assertEquals("boom", it.errorMessage); assertEquals(9L, it.fileSize); assertEquals("/f.mp4", it.filePath) }
        dao.delete(ids[1]); assertNull(dao.get(ids[1])); assertEquals(2, dao.count())
        dao.clear(); assertEquals(0, dao.count())
    }

    @Test fun settingsDefaultsAndRoundTrip() = runBlocking {
        val s = AppSettings(open().settings())
        assertNull(s.downloadDir()); assertNull(s.browser()); assertEquals(2, s.maxConcurrentDownloads())
        s.setDownloadDir("/d"); s.setMaxConcurrentDownloads(99); s.setBrowser("firefox"); s.setBrowser(null)
        assertEquals("/d", s.downloadDir()); assertEquals(6, s.maxConcurrentDownloads()); assertNull(s.browser())
    }

    private fun pythonHistory(name: String, v1: Boolean): File {
        val f = File(dir, name)
        driver.open(f.path).use { c ->
            c.execSQL("PRAGMA journal_mode=WAL"); c.execSQL("PRAGMA wal_autocheckpoint=0")
            c.execSQL("CREATE TABLE download_history (id INTEGER PRIMARY KEY AUTOINCREMENT, title TEXT NOT NULL, url TEXT NOT NULL, platform TEXT NOT NULL, format_id TEXT, file_path TEXT, file_size INTEGER DEFAULT 0, status TEXT NOT NULL, created_at TEXT NOT NULL, error_message TEXT)")
            if (v1) {
                c.execSQL("ALTER TABLE download_history ADD COLUMN kind TEXT NOT NULL DEFAULT 'download'")
                c.execSQL("ALTER TABLE download_history ADD COLUMN source_path TEXT")
                c.execSQL("PRAGMA user_version = 1")
            }
            c.execSQL("INSERT INTO download_history (title,url,platform,format_id,file_size,status,created_at) VALUES ('Clip','https://a','YouTube','137',1234,'completed','2026-05-01 09:00:00')")
            c.execSQL("INSERT INTO download_history (title,url,platform,status,created_at,error_message) VALUES ('Bad','https://b','Vimeo','failed','2026-05-02 09:00:00','boom')")
            if (v1) c.execSQL("INSERT INTO download_history (title,url,platform,status,created_at,kind,source_path) VALUES ('Conv','https://c','Local','completed','2026-05-03 10:00:00','conversion','/x/in.mp4')")
            // the connection is still open here: the rows live only in the -wal file
            assertTrue(File(f.path + "-wal").length() > 0)
            return f.also { snapshot(it) }
        }
    }

    // copy while the writer is open so -wal holds the data, as with a running Python app
    private fun snapshot(f: File) { listOf("", "-wal", "-shm").forEach { s -> File(f.path + s).takeIf { it.exists() }?.copyTo(File(dir, "snap-" + f.name + s), true) } }

    private fun importCase(v1: Boolean) = runBlocking {
        val src = File(dir, "snap-" + pythonHistory(if (v1) "v1.db" else "v0.db", v1).name)
        assertTrue(File(src.path + "-wal").exists())
        val bytes = src.readBytes(); val wal = File(src.path + "-wal").readBytes(); val mtime = src.lastModified()
        val db = open(); val dao = db.history()
        assertEquals(ImportResult(if (v1) 3 else 2, 0), importPythonHistory(db, src, "UTC"))
        assertEquals(ImportResult(0, if (v1) 3 else 2), importPythonHistory(db, src, "UTC")) // idempotent
        assertEquals(if (v1) 3 else 2, dao.count())
        val rows = dao.list(10).reversed()
        assertEquals("Clip", rows[0].title); assertEquals(1234L, rows[0].fileSize); assertEquals("137", rows[0].formatId)
        assertEquals("boom", rows[1].errorMessage); assertEquals("download", rows[1].kind)
        if (v1) { assertEquals("conversion", rows[2].kind); assertEquals("/x/in.mp4", rows[2].sourcePath) }
        assertContentEquals(bytes, src.readBytes()); assertContentEquals(wal, File(src.path + "-wal").readBytes()); assertEquals(mtime, src.lastModified())
    }

    @Test fun importV1WithWal() = importCase(true)
    @Test fun importV0WithWal() = importCase(false)

    @Test fun migrationFromVersion1KeepsRowsAndLeavesVideoIdEmpty() = runBlocking {
        val f = File(dir, "v1.db")
        driver.open(f.path).use { c -> // the exact version-1 schema (schemas/.../1.json)
            c.execSQL("CREATE TABLE `download_history` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `title` TEXT NOT NULL, `url` TEXT NOT NULL, `platform` TEXT NOT NULL, `format_id` TEXT, `file_path` TEXT, `file_size` INTEGER DEFAULT 0, `status` TEXT NOT NULL, `created_at` INTEGER NOT NULL, `error_message` TEXT, `kind` TEXT NOT NULL DEFAULT 'download', `source_path` TEXT)")
            c.execSQL("CREATE INDEX IF NOT EXISTS `idx_history_created_at` ON `download_history` (`created_at`)")
            c.execSQL("CREATE TABLE `settings` (`key` TEXT NOT NULL, `value` TEXT NOT NULL, PRIMARY KEY(`key`))")
            c.execSQL("CREATE TABLE room_master_table (id INTEGER PRIMARY KEY, identity_hash TEXT)")
            c.execSQL("INSERT OR REPLACE INTO room_master_table (id, identity_hash) VALUES (42, '64b68514cd0155de7384645176fc981b')")
            c.execSQL("INSERT INTO download_history (title,url,platform,format_id,file_path,file_size,status,created_at) VALUES ('Old','https://a','YouTube','22','/v/a.mp4',99,'completed',5)")
            c.execSQL("INSERT INTO settings VALUES ('download_dir','/d')")
            c.execSQL("PRAGMA user_version = 1")
        }
        val db = open(f.name); val dao = db.history()
        val old = dao.list(5).single()
        assertEquals("Old", old.title); assertEquals("22", old.formatId); assertEquals(99L, old.fileSize); assertEquals("completed", old.status); assertNull(old.videoId)
        assertEquals("/d", AppSettings(db.settings()).downloadDir())
        dao.insert(e(1, "New", "Web").copy(videoId = "abc")); assertEquals("abc", dao.list(5).first { it.title == "New" }.videoId)
    }

    @Test fun localToUtc() {
        assertEquals(1777626000000L, localTextToEpochMillis("2026-05-01 09:00:00", "UTC"))
        assertEquals(1777626000000L - 2 * 3600_000, localTextToEpochMillis("2026-05-01 09:00:00", "Europe/Rome")) // CEST = UTC+2
        assertEquals(localTextToEpochMillis("2026-05-03 00:00:00", "UTC"), localTextToEpochMillis("2026-05-03", "UTC"))
    }

    @Test fun importSettings() = runBlocking {
        val f = File(dir, "settings.db")
        driver.open(f.path).use { c ->
            c.execSQL("CREATE TABLE settings (key TEXT PRIMARY KEY, value TEXT NOT NULL)")
            c.execSQL("""INSERT INTO settings VALUES ('download_dir','"/home/x"'),('browser','null'),('remember_browser','true'),('max_concurrent_downloads','4'),('converter_mode','"video"')""")
        }
        val db = open(); val s = AppSettings(db.settings())
        s.setConverterMode("audio")
        assertEquals(ImportResult(2, 3), importPythonSettings(db, f))
        assertEquals("/home/x", s.downloadDir()); assertEquals(4, s.maxConcurrentDownloads())
        assertNull(s.browser()); assertEquals("audio", s.converterMode()) // existing value wins
        assertNull(db.settings().get("remember_browser"))
    }

    @Test fun importOnceFirstStart() = runBlocking {
        pythonHistory("history.db", true)
        File(dir, "history.db").let { assertTrue(it.exists()) }
        driver.open(File(dir, "settings.db").path).use { c ->
            c.execSQL("CREATE TABLE settings (key TEXT PRIMARY KEY, value TEXT NOT NULL)"); c.execSQL("""INSERT INTO settings VALUES ('browser','"firefox"')""")
        }
        val db = open("uvd.db"); db.history().insert(e(9, "Mine", "Web")) // the new DB already has rows
        assertEquals("Ho importato 3 download dalla versione precedente.", importPythonOnce(db, dir, "UTC"))
        assertEquals(4, db.history().count()); assertEquals("firefox", AppSettings(db.settings()).browser())
        assertNull(importPythonOnce(db, dir, "UTC")); assertEquals(4, db.history().count()) // flag set: nothing more
    }

    @Test fun importOnceWithoutOldDataSetsFlag() = runBlocking {
        val db = open(); assertNull(importPythonOnce(db, dir)); assertTrue(AppSettings(db.settings()).pythonImportDone())
    }

    @Test fun importOnceErrorKeepsFlagUnset() = runBlocking {
        File(dir, "history.db").writeText("not a database")
        val db = open("uvd.db")
        assertEquals(MSG_IMPORT_FAILED, importPythonOnce(db, dir)); assertFalse(AppSettings(db.settings()).pythonImportDone())
    }
}

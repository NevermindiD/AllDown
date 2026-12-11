package it.uvd.app.db

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteStatement
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.driver.bundled.SQLITE_OPEN_READONLY
import java.io.File
import java.nio.file.Files
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive

data class ImportResult(val imported: Int, val skipped: Int)

/** Copies the DB (+ -wal, -shm) to a temp dir and opens the copy read-only: the source is never touched. */
private fun <T> withPythonCopy(source: File, block: (SQLiteConnection) -> T): T {
    val tmp = Files.createTempDirectory("uvd-import").toFile()
    try {
        for (suffix in listOf("", "-wal", "-shm")) {
            val f = File(source.path + suffix)
            if (f.exists()) f.copyTo(File(tmp, source.name + suffix))
        }
        val conn = BundledSQLiteDriver().open(File(tmp, source.name).path, SQLITE_OPEN_READONLY)
        try { return block(conn) } finally { conn.close() }
    } finally {
        tmp.deleteRecursively()
    }
}

/** Reads Python history.db (user_version 0 or 1) and inserts the rows not yet present (same url+created_at+title) in one transaction. */
suspend fun importPythonHistory(db: AppDatabase, historyDb: File, zoneId: String? = null): ImportResult {
    val rows = withPythonCopy(historyDb) { conn ->
        conn.prepare("SELECT * FROM download_history ORDER BY id").use { st ->
            val cols = st.getColumnNames().withIndex().associate { it.value to it.index } // v0 has no kind/source_path
            fun SQLiteStatement.text(c: String) = cols[c]?.takeIf { !isNull(it) }?.let { getText(it) }
            buildList {
                while (st.step()) add(
                    HistoryEntry(
                        title = st.text("title")!!, url = st.text("url")!!, platform = st.text("platform")!!,
                        formatId = st.text("format_id"), filePath = st.text("file_path"),
                        fileSize = cols["file_size"]?.takeIf { !st.isNull(it) }?.let { st.getLong(it) },
                        status = st.text("status")!!, createdAt = localTextToEpochMillis(st.text("created_at")!!, zoneId),
                        errorMessage = st.text("error_message"), kind = st.text("kind") ?: "download", sourcePath = st.text("source_path"),
                    ),
                )
            }
        }
    }
    val dao = db.history()
    val known = dao.list(Int.MAX_VALUE).mapTo(HashSet()) { Triple(it.url, it.createdAt, it.title) }
    val fresh = rows.filter { known.add(Triple(it.url, it.createdAt, it.title)) }
    if (fresh.isNotEmpty()) dao.insertAll(fresh) // a single INSERT statement list = one transaction
    return ImportResult(fresh.size, rows.size - fresh.size)
}

/** Reads Python settings.db (JSON values) and adds the known keys that are not set yet; existing values win. */
suspend fun importPythonSettings(db: AppDatabase, settingsDb: File): ImportResult {
    val pairs = withPythonCopy(settingsDb) { conn ->
        conn.prepare("SELECT key, value FROM settings").use { st ->
            buildList { while (st.step()) add(st.getText(0) to st.getText(1)) }
        }
    }
    val dao = db.settings()
    var imported = 0
    for ((key, raw) in pairs) {
        if (key !in AppSettings.KEYS) continue
        val v = runCatching { Json.parseToJsonElement(raw) }.getOrNull() as? JsonPrimitive
        if (v == null || v is JsonNull || dao.get(key) != null) continue
        dao.putIfAbsent(key, v.content); imported++
    }
    return ImportResult(imported, pairs.size - imported)
}

/** Local "YYYY-MM-DD HH:MM:SS" (Python, naive local time) or date-only text to epoch millis UTC. [zoneId] null = system zone. */
fun localTextToEpochMillis(text: String, zoneId: String? = null): Long =
    java.time.LocalDateTime.parse(text.trim().replace(' ', 'T').let { if (it.length == 10) it + "T00:00:00" else it })
        .atZone(zoneId?.let(java.time.ZoneId::of) ?: java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()

const val MSG_IMPORT_FAILED = "Non sono riuscito a importare la cronologia della versione precedente: i vecchi dati restano intatti."

/**
 * First start only: imports the Python app's `history.db`/`settings.db` found in [dataDir], then sets `python_import_done`.
 * Returns the one-time banner text (null = nothing to say). On error the flag stays unset so the next start retries.
 */
suspend fun importPythonOnce(db: AppDatabase, dataDir: File, zoneId: String? = null): String? {
    val settings = AppSettings(db.settings())
    if (settings.pythonImportDone()) return null
    return try {
        val history = File(dataDir, "history.db")
        val old = File(dataDir, "settings.db")
        val n = if (history.isFile) importPythonHistory(db, history, zoneId).imported else 0
        if (old.isFile) importPythonSettings(db, old)
        settings.setPythonImportDone()
        if (n > 0) "Ho importato $n download dalla versione precedente." else null
    } catch (e: Exception) {
        java.util.logging.Logger.getLogger("PythonImport").warning("import failed: ${e.message}")
        MSG_IMPORT_FAILED
    }
}

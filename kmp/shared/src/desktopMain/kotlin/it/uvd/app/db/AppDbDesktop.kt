package it.uvd.app.db

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import kotlinx.coroutines.Dispatchers

fun openAppDb(path: String): AppDatabase =
    Room.databaseBuilder<AppDatabase>(path).setDriver(BundledSQLiteDriver()).setQueryCoroutineContext(Dispatchers.IO).build()

const val MSG_DB_RESET = "La cronologia era danneggiata: l'ho messa da parte e ne ho creata una nuova."
const val MSG_DB_LOCKED = "Non riesco ad aprire la cronologia: un altro programma la sta usando. Le nuove voci potrebbero non essere salvate."

/** [notice] = one-time banner text (null when all is well); [backup] = where a damaged file was moved. */
class OpenedDb(val db: AppDatabase, val notice: String?, val backup: java.io.File? = null)

private val log = java.util.logging.Logger.getLogger("AppDb")

/** True only for real corruption (like the Python recovery): locked, read-only or unreadable-for-other-reasons files are never moved. */
private fun isCorrupt(path: String): Boolean? = try {
    BundledSQLiteDriver().open(path).use { c ->
        c.prepare("PRAGMA quick_check").use { st -> !(st.step() && st.getText(0) == "ok") }
    }
} catch (e: Exception) {
    val m = e.message.orEmpty().lowercase()
    if ("not a database" in m || "malformed" in m || "corrupt" in m) true else { log.warning("database check failed: $m"); null }
}

/** Never deletes: the file and its -wal/-shm go to `<path>.corrupt-<time>` (sidecars first). Null when it cannot be moved. */
private fun setAside(path: String): java.io.File? = try {
    val stamp = java.text.SimpleDateFormat("yyyyMMdd-HHmmss").format(java.util.Date())
    var backup = java.io.File("$path.corrupt-$stamp")
    var n = 1
    while (backup.exists()) backup = java.io.File("$path.corrupt-$stamp-${n++}")
    for (suffix in listOf("-wal", "-shm", "")) {
        val f = java.io.File(path + suffix)
        if (f.exists()) java.nio.file.Files.move(f.toPath(), java.io.File(backup.path + suffix).toPath())
    }
    log.severe("database moved aside to ${backup.path}")
    backup
} catch (e: java.io.IOException) {
    log.warning("cannot move the database aside: ${e.message}"); null
}

fun openAppDbRecovering(path: String): OpenedDb {
    if (java.io.File(path).exists()) {
        when (isCorrupt(path)) {
            true -> {
                val backup = setAside(path)
                return OpenedDb(openAppDb(path), if (backup != null) MSG_DB_RESET else MSG_DB_LOCKED, backup)
            }
            null -> return OpenedDb(openAppDb(path), MSG_DB_LOCKED)
            false -> {}
        }
    }
    return OpenedDb(openAppDb(path), null)
}

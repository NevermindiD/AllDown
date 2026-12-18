package it.uvd.app.db

import it.uvd.app.core.freePath
import java.nio.file.Files
import java.nio.file.Path
import java.util.logging.Logger
import kotlin.io.path.exists
import kotlin.io.path.isDirectory
import kotlin.io.path.isRegularFile

private val log = Logger.getLogger("LegacyMigration")

/**
 * Moves every file of the old default folder into [newDir] (structure kept, names never overwritten), repoints history rows and
 * the folder settings, and removes [oldDir] only when it ends up empty. Safe to run at every start. Returns how many files moved.
 */
suspend fun migrateLegacyFolder(oldDir: Path, newDir: Path, history: HistoryDao, settings: AppSettings): Int {
    if (!oldDir.isDirectory()) return 0
    var moved = 0
    var failed = 0
    try {
        val files = Files.walk(oldDir).use { s -> s.filter { it.isRegularFile() }.toList() }
        for (src in files) {
            try {
                val target = Path.of(freePath(newDir.resolve(oldDir.relativize(src)).toString()) { Path.of(it).exists() })
                Files.createDirectories(target.parent)
                Files.move(src, target)
                history.movePath(src.toString(), target.toString())
                moved++
            } catch (e: Exception) {
                failed++
                log.warning("cannot move a file: ${e.javaClass.simpleName}")
            }
        }
        val old = oldDir.toString()
        if (settings.downloadDir() == old) settings.setDownloadDir(newDir.toString())
        if (settings.converterDir() == old) settings.setConverterDir(newDir.toString())
        // folders only, deepest first; delete() fails on non-empty folders, so a file that stayed is never touched
        Files.walk(oldDir).use { s -> s.filter { it.isDirectory() }.sorted(Comparator.reverseOrder()).toList() }.forEach { p -> try { Files.delete(p) } catch (_: Exception) {} }
    } catch (e: Exception) {
        log.warning("legacy folder migration failed: ${e.javaClass.simpleName}")
    }
    log.info("legacy folder: $moved files moved, $failed left")
    return moved
}

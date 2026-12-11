package it.uvd.app.system

import it.uvd.app.core.FileVerdict
import it.uvd.app.engine.EngineFiles
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.TimeUnit
import java.util.logging.Logger

/** Sanity check of a downloaded file, not an antivirus: extension, header, readability, Defender when present. */
class FileGuard(
    private val files: EngineFiles,
    private val quarantineDir: Path,
    private val defender: Path? = findDefender(),
) {
    private val log = Logger.getLogger("FileGuard")

    suspend fun verify(path: String): FileVerdict = withContext(Dispatchers.IO) {
        val file = Path.of(path)
        val reason = problem(file)
        if (reason == null) FileVerdict.Ok
        else {
            log.warning("download blocked ($reason): ${file.fileName}")
            FileVerdict.Blocked(quarantine(file, quarantineDir)?.toString())
        }
    }

    private fun problem(file: Path): String? {
        if (!Files.isRegularFile(file) || Files.size(file) == 0L) return "missing or empty"
        val ext = file.fileName.toString().substringAfterLast('.', "").lowercase()
        val header = try {
            Files.newInputStream(file).use { it.readNBytes(256) }
        } catch (e: java.io.IOException) {
            return "unreadable header: ${e.message}"
        }
        headerProblem(header, ext)?.let { return it }
        probe(file)?.let { return it }
        return scan(file)
    }

    /** ffprobe must open the file and find an audio or video stream; a timeout or a missing ffprobe is only a warning. */
    private fun probe(file: Path): String? {
        if (!Files.exists(files.ffprobe)) { log.warning("ffprobe missing: readability check skipped"); return null }
        val cmd = listOf(files.ffprobe.toString(), "-v", "error", "-show_entries", "stream=codec_type", "-of", "csv=p=0", file.toString())
        return try {
            val p = ProcessBuilder(cmd).redirectError(ProcessBuilder.Redirect.DISCARD).start().also { it.outputStream.close() }
            if (p.waitFor(10, TimeUnit.SECONDS)) streamProblem(p.exitValue(), p.inputStream.readBytes().toString(Charsets.UTF_8))
            else { p.destroyForcibly(); log.warning("ffprobe timed out"); null }
        } catch (e: java.io.IOException) {
            log.warning("ffprobe not runnable: ${e.message}"); null
        }
    }

    private fun scan(file: Path): String? {
        val exe = defender ?: return null
        // exit code 2 = threat found; its text is localized, so only the code counts
        return run(listOf(exe.toString(), "-Scan", "-ScanType", "3", "-File", file.toString(), "-DisableRemediation"), 15, "Defender")
            ?.let { if (it == 2) "Microsoft Defender found a threat" else null }
    }

    private fun run(cmd: List<String>, timeoutSec: Long, what: String): Int? = try {
        val p = ProcessBuilder(cmd).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start()
        if (p.waitFor(timeoutSec, TimeUnit.SECONDS)) p.exitValue()
        else { p.destroyForcibly(); log.warning("$what timed out"); null }
    } catch (e: java.io.IOException) {
        log.warning("$what not runnable: ${e.message}"); null
    }
}

fun findDefender(): Path? {
    if (!System.getProperty("os.name").lowercase().contains("win")) return null
    val platform = Path.of("C:/ProgramData/Microsoft/Windows Defender/Platform")
    val versions = if (Files.isDirectory(platform)) Files.list(platform).use { s -> s.toList().sortedDescending() } else emptyList()
    return (versions.map { it.resolve("MpCmdRun.exe") } +
        listOf("C:/Program Files/Windows Defender/MpCmdRun.exe", "C:/Program Files (x86)/Windows Defender/MpCmdRun.exe").map(Path::of))
        .firstOrNull { Files.exists(it) }
}

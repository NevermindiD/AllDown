package it.uvd.app.system

import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.logging.Logger

private val SAFE_EXT = setOf(
    "mp4", "m4v", "m4a", "m4b", "3gp", "mov", "webm", "weba", "mkv", "mka",
    "mp3", "aac", "flac", "wav", "ogg", "opus", "avi", "flv", "ts",
)
private val SCRIPT_STARTS = listOf("#!/", "<?php", "<html", "<script", "{\\rtf", "%PDF-").map { it.toByteArray(Charsets.ISO_8859_1) }

private fun ByteArray.starts(p: ByteArray) = size >= p.size && p.indices.all { this[it] == p[it] }
private fun ByteArray.starts(s: String) = starts(s.toByteArray(Charsets.ISO_8859_1))
private fun ByteArray.contains(s: String, within: Int): Boolean {
    val n = s.toByteArray(Charsets.ISO_8859_1)
    val end = minOf(size, within)
    return (0..end - n.size).any { i -> n.indices.all { this[i + it] == n[it] } }
}

/** Why [header] / [ext] is not an acceptable media file, or null when the cheap checks pass (port of SecurityGuard). */
fun headerProblem(header: ByteArray, ext: String): String? {
    if (ext !in SAFE_EXT) return "extension .$ext not allowed"
    if (header.isEmpty()) return "empty file"
    if (header.starts("MZ") || header.starts("\u007fELF")) return "executable header"
    if (SCRIPT_STARTS.any { header.starts(it) }) return "script or document header"
    val ts = header[0] == 0x47.toByte()
    val ok = when (ext) {
        "mp4", "m4v", "m4a", "m4b", "3gp", "mov" ->
            header.contains("ftyp", 24) || header.contains("moov", 24) || header.contains("mdat", 24) || (ext == "mp4" && ts)
        "ts" -> ts
        "webm", "weba", "mkv", "mka" -> header.starts(byteArrayOf(0x1a, 0x45, 0xdf.toByte(), 0xa3.toByte()))
        "mp3", "aac" -> header.starts("ID3") || (header.size >= 2 && header[0] == 0xFF.toByte() && (header[1].toInt() and 0xE0) == 0xE0)
        "flac" -> header.starts("fLaC")
        "wav", "avi" -> header.starts("RIFF")
        "ogg", "opus" -> header.starts("OggS")
        "flv" -> header.starts("FLV")
        else -> true
    }
    return if (ok) null else "signature does not match .$ext"
}

/** Why ffprobe's answer (exit code, one codec_type per line) says the file is not playable media, or null. */
fun streamProblem(exit: Int, output: String): String? {
    if (exit != 0) return "ffprobe cannot read the file"
    val types = output.lines().map { it.trim() }
    return if ("video" in types || "audio" in types) null else "no audio or video stream"
}

/** Moves [file] into [dir] as `<stamp>_<name>.quarantined`, never overwriting and never deleting. Returns the new path, or null if the move failed. */
fun quarantine(file: Path, dir: Path): Path? {
    val log = Logger.getLogger("FileGuard")
    return try {
        Files.createDirectories(dir)
        val stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"))
        var target = dir.resolve("${stamp}_${file.fileName}.quarantined")
        var n = 1
        while (Files.exists(target)) target = dir.resolve("${stamp}_${n++}_${file.fileName}.quarantined")
        Files.move(file, target) // no REPLACE_EXISTING: an existing file makes this throw instead of being lost
        log.warning("suspicious file moved to quarantine: $target")
        target
    } catch (e: java.io.IOException) {
        log.severe("quarantine failed for $file: ${e.message}; the file stays where it is")
        null
    }
}

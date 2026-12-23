package it.uvd.app.core

private const val WINDOWS_MAX_PATH = 260
private const val NAME_RESERVE = 60 // folder separator, " [id] (n)" and yt-dlp temp suffixes such as ".f137.mp4.part"
const val MAX_TITLE_BYTES = 200

/** How many bytes of the title fit in a file name inside [directory] (absolute path); Windows paths must stay < 260. */
fun titleBudget(directory: String, windows: Boolean): Int =
    if (!windows) MAX_TITLE_BYTES else maxOf(32, minOf(MAX_TITLE_BYTES, WINDOWS_MAX_PATH - directory.length - NAME_RESERVE))

/** [path] if unused, otherwise `name (1).ext`, `name (2).ext`, ... (first free one). */
fun freePath(path: String, exists: (String) -> Boolean): String {
    if (!exists(path)) return path
    val dot = path.lastIndexOf('.')
    val sep = maxOf(path.lastIndexOf('/'), path.lastIndexOf('\\'))
    val splitAt = if (dot > sep + 1) dot else path.length
    val base = path.substring(0, splitAt)
    val ext = path.substring(splitAt)
    var n = 1
    while (exists("$base ($n)$ext")) n++
    return "$base ($n)$ext"
}

private fun idPattern(videoId: String) =
    Regex("\\[" + Regex.escape(videoId) + "\\]( \\((\\d+)\\))?\\.([A-Za-z0-9]+)$")

/** File name already downloaded for this video id with this extension, or null. Temporary files never match. */
fun findExistingMedia(names: List<String>, videoId: String, ext: String): String? {
    if (videoId.isEmpty()) return null
    val pattern = idPattern(videoId)
    val wanted = ext.lowercase().trimStart('.')
    return names.sorted().firstOrNull { n -> pattern.find(n)?.groupValues?.get(3)?.lowercase() == wanted }
}

/** " (1)", " (2)", ... the first suffix not used by a file of this video id; "" if no file exists. */
fun nextNameSuffix(names: List<String>, videoId: String): String {
    if (videoId.isEmpty()) return ""
    val pattern = idPattern(videoId)
    val used = names.mapNotNull { pattern.find(it) }.map { it.groupValues[2].toIntOrNull() ?: 0 }.toSet()
    if (used.isEmpty()) return ""
    var n = 1
    while (n in used) n++
    return " ($n)"
}

private val ILLEGAL_CHARS = Regex("[<>:\"/\\\\|?*\\u0000-\\u001f]")

/** Makes a title safe as a file name on every system and at most [maxBytes] of UTF-8. */
fun sanitizeFileName(name: String, maxBytes: Int = MAX_TITLE_BYTES): String {
    val clean = ILLEGAL_CHARS.replace(name, "_").trim().trimEnd('.', ' ')
    val out = StringBuilder()
    var bytes = 0
    for (c in clean) {
        val size = when {
            c.code < 0x80 -> 1
            c.code < 0x800 -> 2
            c.isHighSurrogate() -> 4 // the low surrogate that follows adds 0
            c.isLowSurrogate() -> 0
            else -> 3
        }
        if (bytes + size > maxBytes) break
        out.append(c)
        bytes += size
    }
    return out.toString().trimEnd('.', ' ').ifEmpty { "video" }
}

private const val MAX_ID_LENGTH = 64

/**
 * A video id made safe for the `[id]` part of a file name: no query or fragment (`abc?utm=1` -> `abc`), no characters
 * Windows or Android reject, at most 64 chars; a short hash of the raw id when nothing is left; "" for an empty id.
 */
fun fileSafeId(rawId: String): String {
    if (rawId.isBlank()) return ""
    val clean = ILLEGAL_CHARS.replace(rawId.substringBefore('?').substringBefore('#'), "_").trim().trimEnd('.', ' ').take(MAX_ID_LENGTH)
    return clean.ifEmpty { rawId.hashCode().toUInt().toString(16) }
}

private val PARTIAL_REST = Regex("^( \\(\\d+\\))?(\\.f\\d+)?(\\.[A-Za-z0-9_-]+){0,2}(\\.part(-Frag\\d+)?|\\.ytdl|\\.temp)$")
private val UNMERGED_REST = Regex("^( \\(\\d+\\))?\\.f\\d+\\.[A-Za-z0-9]+$")

/** True for leftovers of a cancelled download of [videoId]: `.part`, `.ytdl`, `.temp`, `.f<digits>.<ext>`, `.part-Frag*`. */
fun isPartialDownload(fileName: String, videoId: String): Boolean {
    val marker = "[$videoId]"
    val at = fileName.indexOf(marker)
    if (videoId.isEmpty() || at < 0) return false
    val rest = fileName.substring(at + marker.length)
    return PARTIAL_REST.matches(rest) || UNMERGED_REST.matches(rest)
}

private val SIDE_REST = Regex("^(webp|jpe?g|png|[A-Za-z0-9_-]+\\.(srt|vtt|ass|ttml|srv[123]|json3))$", RegexOption.IGNORE_CASE)

/** True for a cover or subtitle file written beside [stem] ("Title [id]" plus the copy suffix). */
fun isSideFile(fileName: String, stem: String): Boolean =
    fileName.startsWith("$stem.") && SIDE_REST.matches(fileName.substring(stem.length + 1))

private val ABSOLUTE = Regex("""^(/|\\\\|[A-Za-z]:[\\/])""")

fun isAbsoluteFolder(dir: String): Boolean = ABSOLUTE.containsMatchIn(dir)

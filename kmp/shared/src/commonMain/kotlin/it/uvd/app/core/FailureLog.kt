package it.uvd.app.core

private const val MAX_REASON = 500
private val COOKIES_ARG = Regex("""(--cookies(?:-from-browser)?)(\s+|=)\S+""")

// yt-dlp names the folders it searched and the cookie file it could not open
private val COOKIE_DATABASE = Regex("""(cookies database (?:in|at)) .*""")
private val COOKIE_PATH = Regex("""(['"])(?=[^'"\n]*cookie)[^'"\n]*[/\\][^'"\n]*\1""", RegexOption.IGNORE_CASE)

/** yt-dlp -J printed no usable JSON: nothing, or a bare "null" (e.g. "Extractor telegram:embed returned nothing"). */
fun noAnalysisJson(out: String): Boolean = out.isBlank() || out.trim() == "null"

/** One-line, redacted reason (yt-dlp stderr tail) for the log when a yt-dlp call fails: no secret URLs, no cookie paths. */
fun failureReason(stderr: String): String {
    val oneLine = stderr.trim().lines().map { COOKIE_PATH.replace(COOKIE_DATABASE.replace(it.trim(), "$1 <hidden>"), "<hidden>") }
        .filter { it.isNotEmpty() }.joinToString(" | ")
    val clean = redactText(COOKIES_ARG.replace(oneLine) { "${it.groupValues[1]} <hidden>" })
    return if (clean.length > MAX_REASON) "..." + clean.takeLast(MAX_REASON) else clean.ifEmpty { "no message" }
}

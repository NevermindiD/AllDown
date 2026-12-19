package it.uvd.app.core

private const val MAX_REASON = 500
private val COOKIES_ARG = Regex("""(--cookies(?:-from-browser)?)(\s+|=)\S+""")

/** yt-dlp -J printed no usable JSON: nothing, or a bare "null" (e.g. "Extractor telegram:embed returned nothing"). */
fun noAnalysisJson(out: String): Boolean = out.isBlank() || out.trim() == "null"

/** One-line, redacted reason (yt-dlp stderr tail) for the log when a yt-dlp call fails: no secret URLs, no cookie paths. */
fun failureReason(stderr: String): String {
    val oneLine = stderr.trim().lines().map { it.trim() }.filter { it.isNotEmpty() }.joinToString(" | ")
    val clean = redactText(COOKIES_ARG.replace(oneLine) { "${it.groupValues[1]} <hidden>" })
    return if (clean.length > MAX_REASON) "..." + clean.takeLast(MAX_REASON) else clean.ifEmpty { "no message" }
}

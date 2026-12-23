package it.uvd.app.core

// Hides secrets carried in link query parameters (e.g. Zoom ?pwd=...) before they are stored or logged.
private val SECRET_PARAM = Regex(
    "([?&])(pwd|passwd|session|[^=&#\\s?]*(?:signature|sig|token|key|secret|password|auth|credential))=([^&#\\s'\"<>]*)",
    RegexOption.IGNORE_CASE,
)
private val USERINFO = Regex("^(https?://)[^/?#@\\s]+@", RegexOption.IGNORE_CASE)
private val URL_IN_TEXT = Regex("https?://[^\\s'\"<>]+", RegexOption.IGNORE_CASE)

/** Replaces the value of secret query parameters with ***; everything else is left untouched. */
fun redactUrl(url: String): String {
    val bare = USERINFO.replace(url, "$1***@")
    return if ('=' in bare && '?' in bare) SECRET_PARAM.replace(bare) { "${it.groupValues[1]}${it.groupValues[2]}=***" } else bare
}

/** Applies [redactUrl] to every http(s) link found in free text. */
fun redactText(text: String): String = URL_IN_TEXT.replace(text) { redactUrl(it.value) }

/** True when [url] carries a mark written by [redactUrl]: the real secret is gone, so the link cannot work. */
fun isRedacted(url: String): Boolean =
    url.substringAfter("://").startsWith("***@") || SECRET_PARAM.findAll(url).any { it.groupValues[3] == "***" }

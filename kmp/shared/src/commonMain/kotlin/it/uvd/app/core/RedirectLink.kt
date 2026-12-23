package it.uvd.app.core

/** Shown in the safety box when the typed link was only a "passage" link. */
const val MSG_REDIRECT_WRAPPER = "Link di passaggio: analizzo l'indirizzo vero del video."

private val WRAPPER_KEYS = listOf("url", "u", "to", "target", "redirect", "dest", "link", "out")

// a relative value is a passage link only on a page named like one: "watch?to=/home" is an ordinary link
private val REDIRECT_PAGES = setOf("out", "go", "redirect", "redir", "away", "exit", "click", "jump", "leave")

private fun isTrackingParam(name: String): Boolean {
    val n = name.lowercase()
    return n.startsWith("utm_") || n.startsWith("subid_") || n == "wtp" || n == "fbclid" || n == "gclid"
}

private fun percentDecode(s: String): String {
    if ('%' !in s) return s
    val bytes = ArrayList<Byte>()
    var i = 0
    while (i < s.length) {
        val h = if (s[i] == '%' && i + 3 <= s.length) s.substring(i + 1, i + 3).takeIf { p -> p.all { it.isLetterOrDigit() } }?.toIntOrNull(16) else null
        if (h != null) { bytes.add(h.toByte()); i += 3 } else {
            val n = if (s[i].isHighSurrogate() && i + 1 < s.length) 2 else 1
            s.substring(i, i + n).encodeToByteArray().forEach { bytes.add(it) }
            i += n
        }
    }
    return bytes.toByteArray().decodeToString()
}

private fun stripTracking(url: String): String {
    val hash = url.indexOf('#')
    val frag = if (hash >= 0) url.substring(hash) else ""
    val noFrag = if (hash >= 0) url.substring(0, hash) else url
    val q = noFrag.indexOf('?')
    if (q < 0) return url
    val kept = noFrag.substring(q + 1).split('&').filter { it.isNotEmpty() && !isTrackingParam(it.substringBefore('=')) }
    return noFrag.substring(0, q) + (if (kept.isEmpty()) "" else "?" + kept.joinToString("&")) + frag
}

/**
 * For a "redirect wrapper" link (`site/out?url=<encoded address or /path>`) the real address, without tracking
 * parameters; null when [url] is not one. The result is NOT validated: callers must run the normal link checks on it.
 * YouTube links are never unwrapped.
 */
fun unwrapRedirect(url: String): String? {
    val typed = url.trim()
    val host = hostOf(typed) ?: return null
    if (host == "youtu.be" || host == "youtube.com" || host.endsWith(".youtube.com")) return null
    val schemeEnd = typed.indexOf("://")
    if (schemeEnd < 0) return null
    val afterScheme = typed.substring(schemeEnd + 3)
    val authority = afterScheme.takeWhile { it != '/' && it != '?' && it != '#' }
    if ('@' in authority) return null // user info stays visible to the normal checks
    val origin = typed.substring(0, schemeEnd + 3) + authority
    val query = afterScheme.substring(authority.length).substringBefore('#').substringAfter('?', "")
    val page = afterScheme.substring(authority.length).substringBefore('?').substringBefore('#').trimEnd('/').substringAfterLast('/')
    val relativeAllowed = page.lowercase() in REDIRECT_PAGES
    for (param in query.split('&')) {
        if (param.substringBefore('=').lowercase() !in WRAPPER_KEYS) continue
        var value = param.substringAfter('=', "")
        repeat(3) { // the value may be encoded twice
            value = percentDecode(value).trim()
            if (value.startsWith("http://", true) || value.startsWith("https://", true) || (relativeAllowed && value.startsWith("/") && !value.startsWith("//"))) {
                val inner = if (value.startsWith("/")) origin + value else value
                return stripTracking(inner)
            }
        }
    }
    return null
}

package it.uvd.app.core

class UrlValidationException(message: String) : Exception(message)

const val MAX_URL_LENGTH = 2048

private val PLATFORM_PATTERNS = listOf(
    "(?:https?://)?(?:www\\.)?(?:youtube\\.com|youtu\\.be)" to "YouTube",
    "(?:https?://)?(?:www\\.)?vimeo\\.com" to "Vimeo",
    "(?:https?://)?(?:www\\.)?(?:twitter\\.com|x\\.com)" to "X (Twitter)",
    "(?:https?://)?(?:www\\.)?instagram\\.com" to "Instagram",
    "(?:https?://)?(?:www\\.)?tiktok\\.com" to "TikTok",
    "(?:https?://)?(?:www\\.)?facebook\\.com|fb\\.watch" to "Facebook",
    "(?:https?://)?(?:www\\.)?twitch\\.tv" to "Twitch",
    "(?:https?://)?(?:www\\.)?dailymotion\\.com|dai\\.ly" to "Dailymotion",
    "(?:https?://)?(?:www\\.)?reddit\\.com" to "Reddit",
    "(?:https?://)?(?:www\\.)?soundcloud\\.com" to "SoundCloud",
).map { (p, name) -> Regex(p, RegexOption.IGNORE_CASE) to name }

const val GENERIC_PLATFORM = "Web / Generico"

private data class Parts(val scheme: String, val host: String?)

private fun split(url: String): Parts {
    val scheme = url.substringBefore(':', "").takeIf { Regex("[A-Za-z][A-Za-z0-9+.-]*").matches(it) } ?: ""
    val afterScheme = when {
        "://" in url -> url.substringAfter("://")
        url.startsWith("//") -> url.substring(2)
        else -> return Parts(scheme, null)
    }
    var authority = afterScheme.takeWhile { it != '/' && it != '?' && it != '#' }
    authority = authority.substringAfterLast('@')
    val host = if (authority.startsWith("[")) {
        authority.substring(1).substringBefore(']')
    } else {
        authority.substringBeforeLast(':').takeIf { ':' in authority && authority.substringAfterLast(':').all(Char::isDigit) } ?: authority
    }
    return Parts(scheme, host.lowercase().ifEmpty { null })
}

private fun parseIpv4(s: String): List<Int>? {
    val parts = s.split('.')
    if (parts.size != 4) return null
    return parts.map { p ->
        if (p.isEmpty() || p.length > 3 || !p.all(Char::isDigit) || (p.length > 1 && p[0] == '0')) return null
        p.toInt().takeIf { it <= 255 } ?: return null
    }
}

/** Eight 16-bit groups, or null when [s] is not an IPv6 address. */
private fun parseIpv6(s: String): List<Int>? {
    if (':' !in s) return null
    var text = s.substringBefore('%')
    val v4 = text.substringAfterLast(':').let { if ('.' in it) parseIpv4(it) ?: return null else null }
    if (v4 != null) {
        text = text.substringBeforeLast(':') + ":" + ((v4[0] shl 8) or v4[1]).toString(16) + ":" + ((v4[2] shl 8) or v4[3]).toString(16)
    }
    val halves = text.split("::")
    if (halves.size > 2) return null
    fun groups(h: String): List<Int>? = if (h.isEmpty()) emptyList() else h.split(':').map { g ->
        if (g.isEmpty() || g.length > 4) return null
        g.toIntOrNull(16) ?: return null
    }
    val head = groups(halves[0]) ?: return null
    if (halves.size == 1) return head.takeIf { it.size == 8 }
    val tail = groups(halves[1]) ?: return null
    val missing = 8 - head.size - tail.size
    return if (missing < 1) null else head + List(missing) { 0 } + tail
}

private fun checkIpv4(b: List<Int>) {
    val (a, c) = b[0] to b[1]
    if (a == 127 || a == 0 && b.all { it == 0 }) throw UrlValidationException("Gli indirizzi locali (localhost / loopback) non sono consentiti.")
    val notGlobal = a == 0 || a == 10 || a == 127 || a >= 224 ||
        (a == 100 && c in 64..127) || (a == 169 && c == 254) || (a == 172 && c in 16..31) ||
        (a == 192 && c == 168) || (a == 192 && c == 0 && b[2] in listOf(0, 2)) || (a == 198 && c in 18..19) ||
        (a == 198 && c == 51 && b[2] == 100) || (a == 203 && c == 0 && b[2] == 113)
    if (notGlobal) throw UrlValidationException("L'accesso a reti private o riservate non è consentito.")
}

private fun checkIpv6(g: List<Int>) {
    if (g.take(5).all { it == 0 } && g[5] == 0xffff) return checkIpv4(listOf(g[6] shr 8, g[6] and 255, g[7] shr 8, g[7] and 255))
    if (g.all { it == 0 } || g.take(7).all { it == 0 } && g[7] == 1) {
        throw UrlValidationException("Gli indirizzi locali (localhost / loopback) non sono consentiti.")
    }
    val global = g[0] in 0x2000..0x3fff && !(g[0] == 0x2001 && g[1] == 0x0db8)
    if (!global) throw UrlValidationException("L'accesso a reti private o riservate non è consentito.")
}

private val NUMERIC_HOST = Regex("^(0x[0-9a-f]+|\\d+)(\\.(0x[0-9a-f]+|\\d+)){0,3}$", RegexOption.IGNORE_CASE)

/** Returns the trimmed link if it is http(s) and does not point to this device or a private network. */
fun validateUrl(url: String): String {
    val cleaned = url.trim()
    if (cleaned.isEmpty()) throw UrlValidationException("Il link è vuoto o non valido.")
    if (cleaned.length > MAX_URL_LENGTH) throw UrlValidationException("Il link supera la lunghezza massima consentita ($MAX_URL_LENGTH caratteri).")
    val (scheme, rawHost) = split(cleaned)
    val host = rawHost?.trimEnd('.')?.ifEmpty { null } // "localhost." is localhost
    if (scheme.lowercase() !in listOf("http", "https")) throw UrlValidationException("Il protocollo deve essere HTTP o HTTPS.")
    if (host == null) throw UrlValidationException("Il link non contiene un nome di dominio valido.")
    if (host in listOf("localhost", "127.0.0.1", "::1", "0.0.0.0") || host.endsWith(".localhost")) {
        throw UrlValidationException("Gli indirizzi locali (localhost / loopback) non sono consentiti.")
    }
    parseIpv4(host)?.let { checkIpv4(it); return cleaned }
    parseIpv6(host)?.let { checkIpv6(it); return cleaned }
    if (NUMERIC_HOST.matches(host)) {
        // decimal / octal / hex forms such as 2130706433 or 0x7f.1 are how 127.0.0.1 hides
        throw UrlValidationException("Formato di indirizzo IP non standard: usa il nome del sito o un IP nella forma 1.2.3.4.")
    }
    return cleaned
}

/** Known platform name from the link, or [GENERIC_PLATFORM]. Zoom is matched on the host name, not anywhere in the text. */
fun detectPlatform(url: String): String {
    val host = split(if ("//" in url) url else "//$url").host ?: ""
    if (host == "zoom.us" || host.endsWith(".zoom.us")) return "Zoom"
    return PLATFORM_PATTERNS.firstOrNull { (re, _) -> re.containsMatchIn(url) }?.second ?: GENERIC_PLATFORM
}

/** Lower-case host of [url] (no port, no user info), or null when there is none. */
fun hostOf(url: String): String? = split(url.trim()).host

private val URL_IN_TEXT = Regex("""https?://[^\s<>"']+""", RegexOption.IGNORE_CASE)

/** First http(s) link in shared text ("Guarda questo: https://…"), without trailing punctuation; null when there is none. */
fun extractUrl(text: String): String? = URL_IN_TEXT.find(text)?.value?.trimEnd('.', ',', ')', ';', '!')

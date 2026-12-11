package it.uvd.app.core

/** Local checks on a link and on what yt-dlp found behind it. No network: everything comes from the text and the analysis. */
enum class CheckLevel { OK, INFO, WARN, BLOCK }

/** [needsConfirm]: the Scarica button needs the explicit tick "Ho controllato, scarica comunque". */
data class SafetyCheck(val level: CheckLevel, val text: String, val needsConfirm: Boolean = false)

data class SafetyReport(val checks: List<SafetyCheck>) {
    val blocked: Boolean get() = checks.any { it.level == CheckLevel.BLOCK }
    val needsConfirm: Boolean get() = checks.any { it.needsConfirm }
    val allOk: Boolean get() = checks.all { it.level == CheckLevel.OK }
    val blockReason: String? get() = checks.firstOrNull { it.level == CheckLevel.BLOCK }?.text
}

const val MSG_NON_VIDEO = "Questo link porta a un programma o a un archivio, non a un video: non lo scarico."
const val MSG_UNKNOWN_SITE = "Sito non riconosciuto: controlla di fidarti prima di scaricare."
const val MSG_LOOKALIKE = "Il nome del sito imita un sito noto: probabilmente è falso."
const val MSG_HTTP = "Connessione non protetta (http): i dati possono essere alterati lungo la strada."
const val MSG_CONFIRM = "Ho controllato, scarica comunque"

private val NON_VIDEO_EXT = setOf(
    "exe", "msi", "scr", "bat", "cmd", "com", "ps1", "vbs", "apk", "jar", "zip", "rar", "7z", "js", "lnk", "iso", "dmg", "pkg", "deb", "rpm", "msix", "appx",
)

private val SHORTENERS = setOf(
    "bit.ly", "t.co", "tinyurl.com", "goo.gl", "ow.ly", "is.gd", "buff.ly", "cutt.ly", "rebrand.ly", "shorturl.at", "tiny.cc", "rb.gy",
)

// Genuine domains of the well-known sites; their own aliases map to the same site when comparing hosts.
private val BRAND_DOMAINS = listOf(
    "youtube.com", "youtu.be", "instagram.com", "facebook.com", "tiktok.com", "twitter.com", "x.com", "vimeo.com",
    "dailymotion.com", "twitch.tv", "reddit.com", "soundcloud.com", "zoom.us",
)
private val BRAND_TOKENS = listOf("youtube", "instagram", "facebook", "tiktok", "twitter", "vimeo", "dailymotion", "twitch", "reddit", "soundcloud", "zoom")
private val GENUINE_EXTRA = listOf("fb.watch", "dai.ly", "redd.it", "youtube-nocookie.com")
private val SITE_ALIASES = mapOf("youtu.be" to "youtube.com", "x.com" to "twitter.com", "fb.watch" to "facebook.com", "dai.ly" to "dailymotion.com")

// shortcut: a hand-written list of common two-part public suffixes instead of the full Public Suffix List; add entries if a real domain is misread.
private val TWO_PART_SUFFIX = setOf(
    "co.uk", "org.uk", "ac.uk", "gov.uk", "com.br", "com.au", "net.au", "org.au", "co.jp", "co.in", "co.nz", "co.za", "co.kr",
    "com.mx", "com.ar", "com.tr", "com.cn", "com.hk", "com.sg", "com.ua", "com.pl", "com.es", "com.pt", "com.ru",
)

private fun cleanHost(h: String) = h.removePrefix("www.").trimEnd('.')

/** Site name without sub-domains: "m.youtube.com" -> "youtube.com", "a.b.co.uk" -> "b.co.uk". */
internal fun registrableDomain(host: String): String {
    val labels = host.split('.')
    if (labels.size <= 2) return host
    val last2 = labels.takeLast(2).joinToString(".")
    return if (last2 in TWO_PART_SUFFIX) labels.takeLast(3).joinToString(".") else last2
}

private fun siteOf(host: String): String = registrableDomain(host).let { SITE_ALIASES[it] ?: it }

private fun urlExtension(url: String): String {
    val path = url.trim().substringAfter("://", "").substringAfter('/', "").substringBefore('?').substringBefore('#')
    return path.substringAfterLast('/').substringAfterLast('.', "").lowercase()
}

/** True when the link path ends in a program or archive extension (.exe, .zip, ...). */
fun isNonVideoUrl(url: String): Boolean = urlExtension(url) in NON_VIDEO_EXT

/** `https://youtube.com@evil.xyz/`: what looks like the site is only a user name; the real host comes after the "@". */
private fun hasUserInfo(url: String) = url.trim().substringAfter("://", "").substringBefore('/').substringBefore('?').substringBefore('#').contains('@')

private fun isLookalike(host: String): Boolean {
    val labels = host.split('.')
    if (labels.any { it.startsWith("xn--") }) return true
    if (labels.any(::mixesScripts)) return true
    val genuine = (BRAND_DOMAINS + GENUINE_EXTRA).any { host == it || host.endsWith(".$it") }
    if (genuine) return false
    // a brand's domain written inside another name: youtube.com.evil.xyz, instagram.com-login.io, youtube-com.xyz
    val dotted = ".$host"
    val dashed = ".${host.replace('-', '.')}"
    if (BRAND_DOMAINS.any { d -> dotted.contains(".$d.") || dotted.contains(".$d-") || (d.length > 5 && dashed.contains(".$d.")) }) return true
    // a brand's name used as a sub-domain: youtube.evil.xyz
    return labels.dropLast(registrableDomain(host).count { it == '.' } + 1).any { it in BRAND_TOKENS }
}

private fun mixesScripts(label: String): Boolean {
    val latin = label.any { it in 'a'..'z' || it.code in 0xC0..0x24F }
    val cyrillic = label.any { it.code in 0x400..0x52F }
    val greek = label.any { it.code in 0x370..0x3FF }
    return (latin && (cyrillic || greek)) || (cyrillic && greek)
}

/**
 * Checks a link: [typedUrl] as the user wrote it, plus what the analysis found ([extractor] = yt-dlp's extractor name,
 * [finalUrl] = its `webpage_url` after redirects, [extensions] = file extensions it reported). Always returns every check, passed or not.
 */
fun assessLink(typedUrl: String, extractor: String? = null, finalUrl: String? = null, extensions: List<String> = emptyList()): SafetyReport {
    val typedHost = hostOf(typedUrl)?.let(::cleanHost)
    val finalHost = finalUrl?.let(::hostOf)?.let(::cleanHost)
    val checks = mutableListOf<SafetyCheck>()
    val nonVideo = isNonVideoUrl(typedUrl) || (finalUrl != null && isNonVideoUrl(finalUrl)) ||
        extensions.any { it.trim().removePrefix(".").lowercase() in NON_VIDEO_EXT }
    checks += if (nonVideo) SafetyCheck(CheckLevel.BLOCK, MSG_NON_VIDEO) else SafetyCheck(CheckLevel.OK, "Il link porta a un video o a un audio")
    checks += if (extractor.equals("generic", ignoreCase = true)) SafetyCheck(CheckLevel.WARN, MSG_UNKNOWN_SITE, needsConfirm = true)
    else SafetyCheck(CheckLevel.OK, "Sito riconosciuto")
    checks += if (hasUserInfo(typedUrl) || listOfNotNull(typedHost, finalHost).any(::isLookalike)) SafetyCheck(CheckLevel.WARN, MSG_LOOKALIKE, needsConfirm = true)
    else SafetyCheck(CheckLevel.OK, "Il nome del sito non imita altri siti")
    checks += if (typedUrl.trim().startsWith("http://", ignoreCase = true)) SafetyCheck(CheckLevel.WARN, MSG_HTTP)
    else SafetyCheck(CheckLevel.OK, "Connessione protetta (https)")
    if (typedHost != null && finalHost != null && siteOf(typedHost) != siteOf(finalHost)) {
        checks += SafetyCheck(CheckLevel.INFO, "Il link porta a: $finalHost")
    } else if (typedHost != null && finalHost == null && siteOf(typedHost) in SHORTENERS) {
        checks += SafetyCheck(CheckLevel.INFO, "Link abbreviato: non so dove porta.")
    }
    return SafetyReport(checks)
}

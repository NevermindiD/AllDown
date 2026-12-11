package it.uvd.app.auth

/** Browsers yt-dlp can read cookies from (`--cookies-from-browser <ytDlpName>`). */
enum class Browser(val ytDlpName: String, val label: String) {
    Chrome("chrome", "Chrome"), Edge("edge", "Edge"), Firefox("firefox", "Firefox"), Brave("brave", "Brave"),
    Opera("opera", "Opera"), Vivaldi("vivaldi", "Vivaldi"), Safari("safari", "Safari"), Chromium("chromium", "Chromium"),
}

sealed interface AuthChoice {
    data object None : AuthChoice
    data class FromBrowser(val browser: Browser) : AuthChoice
    data class CookiesFile(val path: String) : AuthChoice
}

enum class Os { Windows, Linux, MacOs, Android }

fun interface DefaultBrowserDetector {
    /** The system default browser, or null when unknown or unsupported. */
    fun detect(): Browser?
}

/** Value stored in AppSettings "browser" when the user explicitly picks "Nessuno" (null = never chosen). */
const val BROWSER_NONE = "none"

/** Saved setting wins (cookie file, then browser, "none" included); else the detected default browser; else None. */
fun initialAuthChoice(savedBrowser: String?, savedCookieFile: String?, detector: DefaultBrowserDetector): AuthChoice {
    if (!savedCookieFile.isNullOrBlank()) return AuthChoice.CookiesFile(savedCookieFile)
    if (savedBrowser == BROWSER_NONE) return AuthChoice.None
    Browser.entries.firstOrNull { it.ytDlpName == savedBrowser }?.let { return AuthChoice.FromBrowser(it) }
    return detector.detect()?.let { AuthChoice.FromBrowser(it) } ?: AuthChoice.None
}

/** (browser, cookie_file) values to persist for a choice; null clears the key. */
fun AuthChoice.toSettings(): Pair<String?, String?> = when (this) {
    AuthChoice.None -> BROWSER_NONE to null
    is AuthChoice.FromBrowser -> browser.ytDlpName to null
    is AuthChoice.CookiesFile -> null to path
}

/** Plain-language warning for browser/OS pairs where reading the login is known to fail; null otherwise. */
fun knownIssue(browser: Browser, os: Os): String? = when {
    os == Os.Windows && browser != Browser.Firefox && browser != Browser.Safari ->
        "Con questo browser Windows blocca la lettura dell'accesso: usa Firefox oppure un file cookies.txt."
    os == Os.MacOs && browser == Browser.Safari ->
        "Serve dare al programma l'accesso completo al disco (Impostazioni › Privacy)."
    else -> null
}

package it.uvd.app.auth

import java.util.concurrent.TimeUnit

private val progIds = listOf(
    "ChromeHTML" to Browser.Chrome, "MSEdgeHTM" to Browser.Edge, "FirefoxURL" to Browser.Firefox,
    "BraveHTML" to Browser.Brave, "Opera" to Browser.Opera, "VivaldiHTM" to Browser.Vivaldi, "ChromiumHTM" to Browser.Chromium,
)

/** Windows ProgId (prefix match; Firefox/Opera/Vivaldi add suffixes) to browser. Only FirefoxURL verified on a real PC. */
fun browserFromProgId(progId: String): Browser? = progIds.firstOrNull { progId.startsWith(it.first, ignoreCase = true) }?.second

private val desktopFiles = listOf(
    "firefox" to Browser.Firefox, "google-chrome" to Browser.Chrome, "chromium" to Browser.Chromium,
    "brave" to Browser.Brave, "microsoft-edge" to Browser.Edge, "vivaldi" to Browser.Vivaldi, "opera" to Browser.Opera,
)

/** Linux `.desktop` file name (as printed by xdg-settings) to browser. */
fun browserFromDesktopFile(name: String): Browser? = desktopFiles.firstOrNull { name.trim().startsWith(it.first, ignoreCase = true) }?.second

private fun run(vararg cmd: String): String? = try {
    val p = ProcessBuilder(*cmd).redirectErrorStream(true).start()
    val out = p.inputStream.bufferedReader().readText()
    if (!p.waitFor(5, TimeUnit.SECONDS)) { p.destroyForcibly(); null } else if (p.exitValue() == 0) out else null
} catch (e: java.io.IOException) {
    null // command missing: browser stays undetected
}

/**
 * Detects the default browser: Windows reads the https UserChoice ProgId from the registry, Linux asks
 * `xdg-settings`. macOS returns null (no Mac to verify the lookup on), so the user picks a browser by hand.
 */
class DesktopBrowserDetector(private val osName: String = System.getProperty("os.name").orEmpty()) : DefaultBrowserDetector {
    override fun detect(): Browser? = when {
        osName.startsWith("Windows", ignoreCase = true) -> run(
            "reg", "query", "HKCU\\Software\\Microsoft\\Windows\\Shell\\Associations\\UrlAssociations\\https\\UserChoice", "/v", "ProgId",
        )?.let { out -> Regex("ProgId\\s+REG_SZ\\s+(\\S+)").find(out)?.groupValues?.get(1)?.let(::browserFromProgId) }
        osName.startsWith("Linux", ignoreCase = true) -> run("xdg-settings", "get", "default-web-browser")?.let(::browserFromDesktopFile)
        else -> null
    }
}

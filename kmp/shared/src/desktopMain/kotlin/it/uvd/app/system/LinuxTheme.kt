package it.uvd.app.system

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A `gsettings get` line ("'prefer-dark'") or `gsettings monitor` line ("color-scheme: 'prefer-dark'"): dark? null when unknown. */
fun parseColorScheme(line: String): Boolean? = when (line.substringAfter(": ").trim().trim('\'')) {
    "prefer-dark" -> true
    "prefer-light", "default" -> false
    else -> null
}

private val GSETTINGS_KEY = arrayOf("org.gnome.desktop.interface", "color-scheme")

/** Compose's isSystemInDarkTheme is always false on Linux: read the desktop's setting and follow its changes live. */
// shortcut: only desktops with GNOME's gsettings key (GNOME, Ubuntu, Cinnamon, Budgie); others keep the light default. Upgrade to the XDG settings portal if a KDE user asks.
@Composable
fun systemDarkTheme(): Boolean {
    val fallback = isSystemInDarkTheme()
    if (!System.getProperty("os.name").lowercase().contains("linux")) return fallback
    val dark by produceState<Boolean?>(null) {
        value = withContext(Dispatchers.IO) {
            runCatching { ProcessBuilder("gsettings", "get", *GSETTINGS_KEY).start().inputStream.bufferedReader().readText() }.getOrNull()?.let(::parseColorScheme)
        }
        val monitor = runCatching { ProcessBuilder("gsettings", "monitor", *GSETTINGS_KEY).start() }.getOrNull() ?: return@produceState
        launch(Dispatchers.IO) { monitor.inputStream.bufferedReader().forEachLine { line -> parseColorScheme(line)?.let { value = it } } }
        awaitDispose { monitor.destroy() }
    }
    return dark ?: fallback
}

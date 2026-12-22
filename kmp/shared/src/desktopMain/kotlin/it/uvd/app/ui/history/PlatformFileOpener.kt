package it.uvd.app.ui.history

import java.awt.Desktop
import java.io.File
import java.util.Base64
import java.util.concurrent.TimeUnit
import java.util.logging.Logger

class PlatformFileOpener : FileOpener {
    private val os = System.getProperty("os.name").lowercase()

    override fun exists(path: String) = File(path).exists()

    override fun open(path: String): Boolean = attempt {
        if (!Desktop.isDesktopSupported() || !Desktop.getDesktop().isSupported(Desktop.Action.OPEN)) return false
        Desktop.getDesktop().open(File(path)); true
    }

    override fun showInFolder(path: String): Boolean = attempt {
        // each command in turn; the first one that starts and exits fine wins (Linux: select the file, else open the folder)
        showInFolderCommands(os, path).any { cmd ->
            try {
                val p = ProcessBuilder(cmd).apply { environment()[SELECT_ENV] = path }.start()
                // shortcut: dbus-send and powershell answer in well under a second, so the caller waits (max 5 s); upgrade when callers get an async API
                if (cmd[0] !in WAITED) true
                else (p.waitFor(5, TimeUnit.SECONDS) && p.exitValue() == 0).also { if (!it) p.destroy() }
            } catch (e: Exception) {
                Logger.getLogger("FileOpener").warning("Cannot run ${cmd[0]}: $e"); false
            }
        }
    }

    private inline fun attempt(block: () -> Boolean) = try {
        block()
    } catch (e: Exception) {
        Logger.getLogger("FileOpener").warning("Cannot open file: $e"); false
    }
}

private val WAITED = setOf("dbus-send", "powershell")
private const val SELECT_ENV = "UVD_SELECT"

// Explorer selects only with the exact text /select,"<path>"; Java re-quotes any argument with spaces, so .NET passes it verbatim.
// The path travels in an environment variable, never inside the script.
private val WINDOWS_SELECT = Base64.getEncoder().encodeToString(
    "try { [void][Diagnostics.Process]::Start('explorer.exe', '/select,\"' + \$env:$SELECT_ENV + '\"'); exit 0 } catch { exit 1 }"
        .toByteArray(Charsets.UTF_16LE),
)

/**
 * Windows: PowerShell starts Explorer with the file selected; plain Explorer on the folder is the fallback.
 * Linux: the FileManager1 D-Bus call selects the file; xdg-open on the folder is the fallback.
 */
internal fun showInFolderCommands(os: String, path: String): List<List<String>> = when {
    "win" in os -> buildList {
        add(listOf("powershell", "-NoProfile", "-NonInteractive", "-EncodedCommand", WINDOWS_SELECT))
        path.substringBeforeLast('\\', "").takeIf { it.isNotEmpty() }?.let { add(listOf("explorer", it)) }
    }
    "mac" in os -> listOf(listOf("open", "-R", path))
    else -> buildList {
        add(listOf(
            "dbus-send", "--session", "--dest=org.freedesktop.FileManager1", "--type=method_call", "/org/freedesktop/FileManager1",
            "org.freedesktop.FileManager1.ShowItems", "array:string:${java.net.URI("file", "", path, null).toASCIIString()}", "string:",
        ))
        path.substringBeforeLast('/', "").takeIf { it.isNotEmpty() }?.let { add(listOf("xdg-open", it)) }
    }
}

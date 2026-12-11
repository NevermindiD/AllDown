package it.uvd.app.ui.history

import java.awt.Desktop
import java.io.File
import java.util.logging.Logger

class PlatformFileOpener : FileOpener {
    private val os = System.getProperty("os.name").lowercase()

    override fun exists(path: String) = File(path).exists()

    override fun open(path: String): Boolean = attempt {
        if (!Desktop.isDesktopSupported() || !Desktop.getDesktop().isSupported(Desktop.Action.OPEN)) return false
        Desktop.getDesktop().open(File(path)); true
    }

    override fun showInFolder(path: String): Boolean = attempt {
        ProcessBuilder(showInFolderCommand(os, path) ?: return false).start(); true
    }

    private inline fun attempt(block: () -> Boolean) = try {
        block()
    } catch (e: Exception) {
        Logger.getLogger("FileOpener").warning("Cannot open file: $e"); false
    }
}

/**
 * Windows: "/select," must be its own argument. Joined to a path with spaces, Java quotes the whole
 * "/select,C:\..." token, Explorer cannot parse it and opens Documents instead.
 */
internal fun showInFolderCommand(os: String, path: String): List<String>? = when {
    "win" in os -> listOf("explorer", "/select,", path)
    "mac" in os -> listOf("open", "-R", path)
    else -> java.io.File(path).absoluteFile.parent?.let { listOf("xdg-open", it) }
}

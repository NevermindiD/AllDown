package it.uvd.app.ui

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import java.awt.FileDialog
import java.io.File
import java.io.IOException
import javax.swing.SwingUtilities

/** Turns what a FileDialog reports (folder + names, both null when cancelled) into absolute paths. */
internal fun dialogResult(dir: String?, names: List<String>): List<String> =
    if (dir == null) emptyList() else names.map { File(dir, it).path }

private const val SEPARATOR = "\n/" // paths are absolute, so a newline inside a name is never followed by a slash

internal fun zenityCommand(title: String, multiple: Boolean, extension: String?): List<String> = buildList {
    addAll(listOf("zenity", "--file-selection", "--title=$title"))
    if (multiple) addAll(listOf("--multiple", "--separator=$SEPARATOR"))
    if (extension != null) add("--file-filter=*.$extension | *.$extension *.${extension.uppercase()}")
}

/** Exit 1 = cancelled. Every path starts with "/", so the separator is seen as "\n//". */
internal fun zenityResult(exit: Int, output: String): List<String> = when (exit) {
    0 -> output.removeSuffix("\n").split(SEPARATOR).filter { it.isNotEmpty() }
    1 -> emptyList()
    else -> throw IOException("zenity exit $exit")
}

/** Null when zenity is not installed. */
private fun pickWithZenity(title: String, multiple: Boolean, extension: String?): List<String>? {
    val p = try {
        ProcessBuilder(zenityCommand(title, multiple, extension)).redirectError(ProcessBuilder.Redirect.DISCARD)
            .apply { environment()["GDK_DEBUG"] = "no-portals" } // a broken desktop portal looks like a cancel (exit 1, no window)
            .start()
    } catch (e: IOException) {
        return null
    }
    val out = p.inputStream.readBytes().toString(Charsets.UTF_8)
    return zenityResult(p.waitFor(), out)
}

private val dialogOpen = Mutex()

/** The operating system's own open dialog (Explorer on Windows, GTK on Linux); empty list = cancelled. */
internal suspend fun pickNativeFiles(title: String, multiple: Boolean, extension: String? = null): List<String> {
    if (!dialogOpen.tryLock()) return emptyList() // zenity does not block the app window: ignore a second click
    try {
        return withContext(Dispatchers.IO) {
            // Java's GTK dialog cuts 3 chars off a path for every emoji in it, and they cannot be recovered.
            // shortcut: without zenity (not on Ubuntu) emoji names stay unreadable, bundle another dialog if users hit it
            val linux = System.getProperty("os.name").startsWith("Linux", ignoreCase = true)
            (if (linux) pickWithZenity(title, multiple, extension) else null) ?: pickWithAwt(title, multiple, extension)
        }
    } finally {
        dialogOpen.unlock()
    }
}

private fun pickWithAwt(title: String, multiple: Boolean, extension: String?): List<String> {
    var result = emptyList<String>()
    // AWT dialogs must run on the AWT thread; the caller's coroutine waits meanwhile.
    SwingUtilities.invokeAndWait {
        val d = FileDialog(null as java.awt.Frame?, title, FileDialog.LOAD).apply {
            isMultipleMode = multiple
            if (extension != null) {
                file = "*.$extension" // honoured by the Windows dialog
                setFilenameFilter { _, name -> name.endsWith(".$extension", ignoreCase = true) } // honoured on Linux
            }
            isVisible = true
        }
        result = dialogResult(d.directory, d.files.map { it.name })
    }
    return result
}

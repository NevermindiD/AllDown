package it.uvd.app.ui

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.awt.FileDialog
import java.io.File
import javax.swing.SwingUtilities

private val mangledFourByte = Regex("[ð-ô][\u0080-¿]{3}")

/** GTK's FileDialog returns 4-byte UTF-8 (emoji) one byte per char; rebuild them. Other text is untouched. */
internal fun repairMangledUtf8(s: String): String =
    mangledFourByte.replace(s) { m ->
        val fixed = String(m.value.toByteArray(Charsets.ISO_8859_1), Charsets.UTF_8)
        if (fixed.contains('�')) m.value else fixed // invalid sequence: leave as is
    }

/**
 * Turns what a FileDialog reports (folder + names, both null when cancelled) into absolute paths.
 * A mangled path is repaired only when the original does not exist and the repaired one does.
 */
internal fun dialogResult(dir: String?, names: List<String>, exists: (String) -> Boolean = { File(it).exists() }): List<String> {
    if (dir == null) return emptyList()
    return names.map { name ->
        val path = File(dir, name).path
        val fixed = File(repairMangledUtf8(dir), repairMangledUtf8(name)).path
        if (fixed != path && !exists(path) && exists(fixed)) fixed else path
    }
}

/** The operating system's own open dialog (Explorer on Windows, GTK on Linux); empty list = cancelled. */
internal suspend fun pickNativeFiles(title: String, multiple: Boolean, extension: String? = null): List<String> =
    withContext(Dispatchers.IO) {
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
        result
    }

package it.uvd.app.ui

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.awt.FileDialog
import java.io.File
import javax.swing.SwingUtilities

/** Turns what a FileDialog reports (folder + names, both null when cancelled) into absolute paths. */
internal fun dialogResult(dir: String?, names: List<String>): List<String> =
    if (dir == null) emptyList() else names.map { File(dir, it).path }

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

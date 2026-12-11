package it.uvd.app.system

import java.awt.Image
import java.awt.SystemTray
import java.awt.Taskbar
import java.awt.TrayIcon
import java.awt.Window
import java.util.logging.Logger

/** Tells the user a download finished while the window is minimized or in the background (F-417). */
class Notifier(private val icon: () -> Image?) {
    private val log = Logger.getLogger("Notifier")
    @Volatile var window: Window? = null
    private var tray: TrayIcon? = null

    fun downloadFinished(title: String) = javax.swing.SwingUtilities.invokeLater { show(title) } // AWT/tray calls belong on the EDT

    private fun show(title: String) {
        val w = window ?: return
        if (w.isActive) return
        try {
            if (Taskbar.isTaskbarSupported() && Taskbar.getTaskbar().isSupported(Taskbar.Feature.USER_ATTENTION_WINDOW)) {
                Taskbar.getTaskbar().requestWindowUserAttention(w)
            }
            val t = trayIcon() ?: return
            t.displayMessage("Download completato", title, TrayIcon.MessageType.INFO)
        } catch (e: Exception) { // a missing tray (many Linux desktops) must never break a download
            log.warning("notification failed: $e")
        }
    }

    @Synchronized private fun trayIcon(): TrayIcon? {
        tray?.let { return it }
        val img = icon() ?: return null
        if (!SystemTray.isSupported()) return null
        return TrayIcon(img, "Universal Video Downloader").apply { isImageAutoSize = true }.also {
            SystemTray.getSystemTray().add(it); tray = it
        }
    }

    /** Removes the tray icon so none is left behind after exit. */
    @Synchronized fun close() {
        tray?.let { runCatching { SystemTray.getSystemTray().remove(it) } }
        tray = null
    }
}

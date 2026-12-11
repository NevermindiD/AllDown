package it.uvd.app.system

import it.uvd.app.core.redactText
import java.io.File
import java.util.logging.FileHandler
import java.util.logging.Formatter
import java.util.logging.Level
import java.util.logging.LogRecord
import java.util.logging.Logger

/** Single-line records with every link run through [redactText]; cookies are never logged by the callers. */
class RedactingFormatter : Formatter() {
    override fun format(r: LogRecord): String {
        val text = redactText(formatMessage(r))
        val trace = r.thrown?.let { "\n" + redactText(it.stackTraceToString()) }.orEmpty()
        return "${java.time.Instant.ofEpochMilli(r.millis)} ${r.level} ${r.loggerName}: $text$trace\n"
    }
}

object AppLog {
    /** Rotating file log `<dataDir>/logs/uvd.log` (1 MB x 4); uncaught errors are logged and [onFatal] is called once. */
    fun setup(dataDir: File, onFatal: () -> Unit = {}): FileHandler {
        val dir = createPrivateDir(File(dataDir, "logs").toPath()).toFile()
        val handler = FileHandler(File(dir, "uvd.%g.log").path, 1_000_000, 4, true).apply { formatter = RedactingFormatter(); level = Level.INFO }
        Logger.getLogger("").apply { addHandler(handler); level = Level.INFO }
        var shown = false
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            Logger.getLogger("uncaught").log(Level.SEVERE, "uncaught in ${t.name}", e)
            if (!shown) { shown = true; onFatal() }
        }
        return handler
    }
}

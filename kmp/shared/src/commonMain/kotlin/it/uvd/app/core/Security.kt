package it.uvd.app.core

const val MIN_FREE_BYTES = 100L * 1024 * 1024

const val MSG_NO_SPACE = "Spazio su disco insufficiente: liberane un po' o scegli un'altra cartella."
const val MSG_BLOCKED = "Il file scaricato non sembra un video valido ed è stato messo da parte."
const val MSG_HISTORY_FAILED = "Non riesco a salvare nella cronologia: il download è comunque nel disco."

/** Free space a download needs: at least 100 MB, or 1.2 x the estimated size when that is larger. */
fun requiredFreeBytes(expectedBytes: Long?): Long = maxOf(MIN_FREE_BYTES, ((expectedBytes ?: 0L) * 1.2).toLong())

/** Outcome of the check on a downloaded file. [Blocked.quarantinePath] is null when the file could not be moved (it stays where it is). */
sealed interface FileVerdict {
    data object Ok : FileVerdict
    data class Blocked(val quarantinePath: String?) : FileVerdict
}

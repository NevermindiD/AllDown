package it.uvd.app.ui

import it.uvd.app.ui.convert.ConvertState
import it.uvd.app.ui.download.DownloadState
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

const val MSG_CLOSE_BUSY = "Ci sono download o conversioni in corso. Se chiudi vengono annullati e i file incompleti eliminati."

/** Decides whether closing the window needs a question, and stops all work (bounded wait) when the user confirms. */
class CloseGuard(private val download: DownloadState?, private val convert: ConvertState?, private val timeoutMs: Long = 10_000) {
    fun needsConfirm() = download?.hasActiveWork() == true || convert?.hasActiveWork() == true

    /** True when everything stopped in time. */
    suspend fun cancelAll(): Boolean = withTimeoutOrNull(timeoutMs) {
        coroutineScope { launch { download?.cancelAll() }; launch { convert?.cancelAll() } }
        true
    } ?: false
}

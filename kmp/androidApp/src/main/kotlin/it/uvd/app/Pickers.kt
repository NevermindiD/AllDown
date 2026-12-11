package it.uvd.app

import android.net.Uri
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Lets state holders (which outlive the Activity) ask the current Activity to open the system file picker. */
object Pickers {
    @Volatile var launch: ((Array<String>) -> Unit)? = null
    @Volatile var pending: CompletableDeferred<Uri?>? = null

    /** The chosen document, or null when cancelled (or when no screen is open to show the picker). */
    suspend fun open(types: Array<String>): Uri? {
        val d = CompletableDeferred<Uri?>()
        pending = d
        withContext(Dispatchers.Main) { launch?.invoke(types) ?: d.complete(null) }
        return d.await()
    }
}

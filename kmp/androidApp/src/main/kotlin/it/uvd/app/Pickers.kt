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
    @Volatile var launchMany: ((Array<String>) -> Unit)? = null
    @Volatile var pendingMany: CompletableDeferred<List<Uri>>? = null

    /** The chosen documents; empty when cancelled. */
    suspend fun openMany(types: Array<String>): List<Uri> {
        val d = CompletableDeferred<List<Uri>>()
        pendingMany = d
        withContext(Dispatchers.Main) { launchMany?.invoke(types) ?: d.complete(emptyList()) }
        return d.await()
    }

    suspend fun open(types: Array<String>): Uri? {
        val d = CompletableDeferred<Uri?>()
        pending = d
        withContext(Dispatchers.Main) { launch?.invoke(types) ?: d.complete(null) }
        return d.await()
    }
}

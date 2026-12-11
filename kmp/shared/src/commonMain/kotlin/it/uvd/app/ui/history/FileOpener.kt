package it.uvd.app.ui.history

/** Opens things on the user's device; each call returns false when the platform cannot do it. */
interface FileOpener {
    fun exists(path: String): Boolean
    fun open(path: String): Boolean
    fun showInFolder(path: String): Boolean
}


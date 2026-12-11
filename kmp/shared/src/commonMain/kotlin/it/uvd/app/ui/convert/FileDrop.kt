package it.uvd.app.ui.convert

import androidx.compose.ui.Modifier

/** Lets the user drop a file from the file manager onto the element (desktop only; elsewhere it does nothing). */
expect fun Modifier.fileDrop(onFile: (String) -> Unit): Modifier

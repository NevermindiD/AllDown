package it.uvd.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/** What the phone's "⋮" menu does (on desktop the same actions live in the window's menu bar). */
class AppMenu(val about: suspend () -> String, val updateEngine: () -> Unit)

/** Menu or "Informazioni" panel over a scrim; a tap outside closes it. */
@Composable
internal fun MenuOverlay(menu: AppMenu, showAbout: Boolean, onAbout: () -> Unit, onUpdate: () -> Unit, onClose: () -> Unit) {
    val c = Uvd.colors
    Box(
        Modifier.fillMaxSize().background(Color(0x66000000)).pointerInput(Unit) { detectTapGestures { onClose() } },
        contentAlignment = Alignment.Center,
    ) {
        Panel(Modifier.widthIn(max = 380.dp).padding(16.dp).pointerInput(Unit) { detectTapGestures { } }.testTag("app-menu").semantics { paneTitle = "Menu" }) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (showAbout) {
                    val about by produceState("Carico…") { value = menu.about() }
                    Column(Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(about, color = c.tx, style = UvdType.body)
                        Text("Licenze\n\n$LICENSES_TEXT", color = c.mu, style = UvdType.secondary)
                    }
                } else {
                    UvdButton("Aggiorna motore di download", onUpdate, Modifier.fillMaxWidth())
                    UvdButton("Informazioni", onAbout, Modifier.fillMaxWidth())
                }
                UvdButton("Chiudi", onClose, Modifier.fillMaxWidth())
            }
        }
    }
}

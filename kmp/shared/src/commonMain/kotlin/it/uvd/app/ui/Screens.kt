package it.uvd.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

const val GUIDE_DOWNLOAD = "Incolla il link di un video e premi Analizza."
const val GUIDE_CONVERT = "Scegli un file da convertire."
const val GUIDE_HISTORY = "Nessun download ancora. Incolla un link nella scheda Scarica."

@Composable
private fun EmptyText(text: String) {
    Text(
        text, Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 40.dp), Uvd.colors.mu,
        style = UvdType.body.copy(textAlign = TextAlign.Center),
    )
}


@Composable
private fun Title(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier.semantics { heading() }, Uvd.colors.tx, style = UvdType.screenTitle)

@Composable
private fun Label(text: String) =
    Text(text, Modifier.padding(bottom = 6.dp), Uvd.colors.mu, style = UvdType.label)

/** [phoneList]: on a phone the form and the list take turns (null = both, stacked). */
@Composable
fun DownloadScreen(wide: Boolean, state: it.uvd.app.ui.download.DownloadState?, phoneList: Boolean? = null) {
    if (state == null) return ScreenFrame("Scarica", wide) { Panel(Modifier.fillMaxWidth()) { EmptyText(GUIDE_DOWNLOAD) } } // Android: engine arrives in phase 14
    val form = @Composable { m: Modifier -> it.uvd.app.ui.download.DownloadForm(state, m) }
    val list = @Composable { m: Modifier -> it.uvd.app.ui.download.DownloadList(state, wide, m) }
    ScreenFrame("Scarica", wide, scroll = !wide) {
        if (wide) TwoPane(form, list) else Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            if (phoneList != true) form(Modifier.fillMaxWidth())
            if (phoneList != false) list(Modifier.fillMaxWidth())
        }
    }
}

@Composable
fun ConvertScreen(wide: Boolean, state: it.uvd.app.ui.convert.ConvertState? = null) {
    if (state == null) return ScreenFrame("Convertitore", wide) { // Android: engine arrives in phase 14
        Panel(Modifier.then(if (wide) Modifier.width(420.dp) else Modifier.fillMaxWidth())) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                Label("File da convertire")
                UvdButton("Scegli file", {}, icon = UvdIcons.Folder)
            }
            EmptyText(GUIDE_CONVERT)
        }
    }
    val form = @Composable { m: Modifier -> it.uvd.app.ui.convert.ConvertForm(state, m) }
    val list = @Composable { m: Modifier -> it.uvd.app.ui.convert.ConvertList(state, wide, m) }
    ScreenFrame("Convertitore", wide, scroll = !wide) {
        if (wide) TwoPane(form, list) else Column(verticalArrangement = Arrangement.spacedBy(16.dp)) { form(Modifier.fillMaxWidth()); list(Modifier.fillMaxWidth()) }
    }
}

@Composable
fun HistoryScreen(wide: Boolean, state: it.uvd.app.ui.history.HistoryState?) {
    if (state != null) return it.uvd.app.ui.history.HistoryScreen(state, wide) { Title("Cronologia", it) }
    ScreenFrame("Cronologia", wide) { Panel(Modifier.fillMaxWidth()) { EmptyText(GUIDE_HISTORY) } }
}

/** Form beside the list when there is room for both (a 420 dp form and a readable list), otherwise stacked (e.g. a phone held sideways). */
@Composable
internal fun TwoPane(form: @Composable (Modifier) -> Unit, list: @Composable (Modifier) -> Unit) = BoxWithConstraints(Modifier.fillMaxSize()) {
    if (maxWidth >= TWO_PANE_MIN) Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
        form(Modifier.width(420.dp).fillMaxHeight().verticalScroll(rememberScrollState()))
        list(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()))
    } else Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        form(Modifier.fillMaxWidth()); list(Modifier.fillMaxWidth())
    }
}

internal val TWO_PANE_MIN = 420.dp + 24.dp + 300.dp

@Composable
private fun ScreenFrame(
    title: String, wide: Boolean, headerEnd: (@Composable () -> Unit)? = null, scroll: Boolean = false, content: @Composable () -> Unit,
) {
    Column(Modifier.fillMaxSize().padding(horizontal = if (wide) 24.dp else 14.dp, vertical = 14.dp).then(if (scroll) Modifier.verticalScroll(rememberScrollState()) else Modifier)) {
        Row(Modifier.padding(bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Title(title, Modifier.weight(1f)); headerEnd?.invoke()
        }
        content()
    }
}

package it.uvd.app.ui.history

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusTarget
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import it.uvd.app.core.formatSize
import it.uvd.app.db.HistoryEntry
import it.uvd.app.ui.*

const val CONFIRM_REMOVE = "Rimuovere questa voce dalla cronologia? Il file resta sul disco."
const val CONFIRM_CLEAR = "Svuotare tutta la cronologia? I file restano sul disco."

private val MONTHS = listOf("gen", "feb", "mar", "apr", "mag", "giu", "lug", "ago", "set", "ott", "nov", "dic")

/** "08 mar 2026" in the local time zone. Civil-from-days algorithm, so no date library is needed. */
internal fun formatDate(epochMillis: Long): String {
    val z = (epochMillis + localOffsetMillis(epochMillis)).floorDiv(86_400_000L) + 719_468
    val era = z.floorDiv(146_097L)
    val doe = z - era * 146_097
    val yoe = (doe - doe / 1_460 + doe / 36_524 - doe / 146_096) / 365
    val doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
    val mp = (5 * doy + 2) / 153
    val day = doy - (153 * mp + 2) / 5 + 1
    val month = if (mp < 10) mp + 3 else mp - 9
    val year = yoe + era * 400 + if (month <= 2) 1 else 0
    return "${day.toString().padStart(2, '0')} ${MONTHS[(month - 1).toInt()]} $year"
}

/** Offset of the user's time zone from UTC at that instant. */
internal expect fun localOffsetMillis(epochMillis: Long): Long

private class StatusLook(val label: String, val icon: ImageVector, val color: Color)

@Composable
private fun statusLook(status: String): StatusLook {
    val c = Uvd.colors
    return when (status) {
        "completed" -> StatusLook("Completato", UvdIcons.Check, c.ok)
        "failed" -> StatusLook("Non riuscito", UvdIcons.Warning, c.er)
        "cancelled" -> StatusLook("Annullato", UvdIcons.Close, c.mu)
        "interrupted" -> StatusLook("Interrotto", UvdIcons.Pause, c.er)
        "blocked" -> StatusLook("Bloccato", UvdIcons.Block, c.er)
        else -> StatusLook("In corso", UvdIcons.Download, c.mu)
    }
}

private fun sizeText(e: HistoryEntry) = e.fileSize?.takeIf { it > 0 }?.let { formatSize(it) } ?: "—"

private sealed interface Confirm {
    class Remove(val entry: HistoryEntry) : Confirm
    object Clear : Confirm
}

/** Header search + clear button live in the frame of the screen (see Screens.kt), the body is [HistoryBody]. */
@Composable
fun HistoryScreen(state: HistoryState, wide: Boolean, title: @Composable (Modifier) -> Unit) {
    val query by state.query.collectAsState()
    val list by state.list.collectAsState()
    var confirm by remember { mutableStateOf<Confirm?>(null) }
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().padding(horizontal = if (wide) 24.dp else 14.dp, vertical = 14.dp)) {
            val search = @Composable { m: Modifier ->
                UvdTextField(query, { state.query.value = it }, "Cerca per titolo o sito", m, leading = UvdIcons.Search)
            }
            val clear = @Composable {
                if (list?.rows?.isNotEmpty() == true) UvdButton("Svuota", { confirm = Confirm.Clear }, icon = UvdIcons.Trash)
            }
            if (wide) Row(Modifier.padding(bottom = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                title(Modifier.weight(1f)); search(Modifier.width(300.dp)); clear()
            } else {
                Row(Modifier.padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    title(Modifier.weight(1f)); clear()
                }
                search(Modifier.fillMaxWidth().padding(bottom = 10.dp))
            }
            BoxWithConstraints(Modifier.weight(1f)) {
            val tableFits = maxWidth >= HISTORY_TABLE_MIN
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                val l = list
                Panel(Modifier.fillMaxWidth()) {
                    when {
                        l == null -> {}
                        l.rows.isEmpty() -> Text(
                            if (query.isBlank()) GUIDE_HISTORY else "Nessun risultato per «${query.trim()}»",
                            Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 40.dp), Uvd.colors.mu,
                            style = UvdType.body.copy(textAlign = TextAlign.Center),
                        )
                        else -> {
                            val roomy = wide && tableFits && LocalDensity.current.fontScale <= 1.3f // big text or narrow window: stacked rows
                            if (roomy) HeaderRow()
                            l.rows.forEachIndexed { i, e -> HistoryRow(state, e, roomy, first = i == 0 && !roomy) { confirm = Confirm.Remove(e) } }
                        }
                    }
                }
                if (l?.hasMore == true) UvdButton("Mostra altri", state::showMore, Modifier.padding(top = 12.dp).align(Alignment.CenterHorizontally))
            }
            }
        }
        confirm?.let { c ->
            ConfirmOverlay(
                if (c is Confirm.Clear) CONFIRM_CLEAR else CONFIRM_REMOVE, if (c is Confirm.Clear) "Svuota" else "Rimuovi",
                onCancel = { confirm = null },
            ) { if (c is Confirm.Remove) state.remove(c.entry) else state.clear(); confirm = null }
        }
    }
}

@Composable
fun ConfirmOverlay(text: String, action: String, onCancel: () -> Unit, cancelLabel: String = "Annulla", onConfirm: () -> Unit) {
    // A plain overlay instead of a platform dialog: same look on desktop and Android, and testable.
    // The scrim uses tap detection, not clickable: no unnamed "button" for screen readers, no extra Tab stop.
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    Box(
        Modifier.fillMaxSize().background(Color(0x66000000)).pointerInput(Unit) { detectTapGestures { onCancel() } },
        contentAlignment = Alignment.Center,
    ) {
        Panel(
            Modifier.widthIn(max = 380.dp).padding(16.dp).pointerInput(Unit) { detectTapGestures { } }.testTag("confirm")
                .focusRequester(focus).focusTarget().semantics { paneTitle = "Conferma"; liveRegion = LiveRegionMode.Assertive }
                .onPreviewKeyEvent { e -> if (e.type == KeyEventType.KeyDown && e.key == Key.Escape) { onCancel(); true } else false },
        ) {
            Text(text, Modifier.padding(20.dp), Uvd.colors.tx, style = UvdType.body)
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                UvdButton(cancelLabel, onCancel)
                UvdButton(action, onConfirm, tonal = true)
            }
        }
    }
}

private val COLS = listOf(100.dp, 84.dp, 64.dp, 124.dp, 270.dp)

/** The table needs its fixed columns, the gaps, the padding and room for a readable title; below that rows are stacked. */
internal val HISTORY_TABLE_MIN = COLS.fold(0.dp) { a, w -> a + w } + 12.dp * 5 + 32.dp + 120.dp

@Composable
private fun HeaderRow() {
    val s = UvdType.label
    val mu = Uvd.colors.mu
    Row(Modifier.fillMaxWidth().heightIn(min = 36.dp).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Data", Modifier.width(COLS[0]), mu, style = s)
        Text("Titolo", Modifier.weight(1f), mu, style = s)
        Text("Sito", Modifier.width(COLS[1]), mu, style = s)
        Text("Peso", Modifier.width(COLS[2]), mu, style = s)
        Text("Stato", Modifier.width(COLS[3]), mu, style = s)
        Spacer(Modifier.width(COLS[4]))
    }
}

@Composable
private fun Status(status: String) {
    val s = statusLook(status)
    Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(s.icon, null, Modifier.size(14.dp), tint = s.color)
        Text(s.label, color = s.color, style = UvdType.label.copy(fontSize = UvdType.secondary.fontSize), maxLines = 1, softWrap = false)
    }
}

@Composable
private fun HistoryRow(state: HistoryState, e: HistoryEntry, wide: Boolean, first: Boolean, onRemove: () -> Unit) {
    val c = Uvd.colors
    val msg by state.message.collectAsState()
    val retry = e.status in RETRYABLE && e.kind != "conversion" // a conversion has no link to retry
    val hasFile = e.status == "completed"
    Column(Modifier.fillMaxWidth().testTag("row-${e.id}")) {
        if (!first) Box(Modifier.fillMaxWidth().height(1.dp).background(c.bd))
        if (wide) Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(formatDate(e.createdAt), Modifier.width(COLS[0]), c.mu, style = UvdType.secondary)
            Text(e.title, Modifier.weight(1f), c.tx, style = UvdType.itemTitle, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(e.platform, Modifier.width(COLS[1]), c.mu, style = UvdType.secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(sizeText(e), Modifier.width(COLS[2]), c.mu, style = UvdType.secondary)
            Box(Modifier.width(COLS[3])) { Status(e.status) }
            Row(Modifier.width(COLS[4]), horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End)) {
                if (hasFile) { UvdButton("Apri", { state.open(e) }, icon = UvdIcons.Open); UvdIconButton(UvdIcons.Folder, if (Uvd.metrics.touch) "Condividi" else "Mostra nella cartella", { state.showInFolder(e) }); UvdIconButton(UvdIcons.Convert, "Converti", { state.convert(e) }) }
                if (retry) UvdButton("Riprova", { state.retry(e) }, icon = UvdIcons.Retry)
                UvdButton("Rimuovi", onRemove)
            }
        } else Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            // Narrow: text first, buttons on their own line so the title and the status word never get squeezed.
            Text(e.title, color = c.tx, style = UvdType.itemTitle, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text("${e.platform} · ${sizeText(e)} · ${formatDate(e.createdAt)}", color = c.mu, style = UvdType.secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Status(e.status)
            Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (hasFile) { UvdIconButton(UvdIcons.Open, "Apri", { state.open(e) }); UvdIconButton(UvdIcons.Folder, if (Uvd.metrics.touch) "Condividi" else "Mostra nella cartella", { state.showInFolder(e) }); UvdIconButton(UvdIcons.Convert, "Converti", { state.convert(e) }) }
                if (retry) UvdIconButton(UvdIcons.Retry, "Riprova", { state.retry(e) })
                UvdIconButton(UvdIcons.Close, "Rimuovi", onRemove)
            }
        }
        e.errorMessage?.takeIf { e.status == "failed" && it.isNotBlank() }?.let {
            // the stored message may point to a "Mostra dettagli" that only the live lists have
            Text(it.replace("; se succede ancora apri «Mostra dettagli»", ""), Modifier.padding(start = if (wide) 16.dp else 12.dp, end = 16.dp, bottom = 8.dp), c.mu, style = UvdType.secondary)
        }
        msg?.takeIf { it.first == e.id }?.let {
            Text(it.second, Modifier.live().padding(start = if (wide) 16.dp else 12.dp, end = 16.dp, bottom = 8.dp), c.er, style = UvdType.secondary)
        }
    }
}

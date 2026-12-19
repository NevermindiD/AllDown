package it.uvd.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusTarget
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

enum class Tab(val label: String, val icon: ImageVector) {
    Download("Scarica", UvdIcons.Download), Convert("Convertitore", UvdIcons.Convert), History("Cronologia", UvdIcons.History)
}

@Composable
fun AppShell(
    history: it.uvd.app.ui.history.HistoryState? = null, download: it.uvd.app.ui.download.DownloadState? = null, touch: Boolean = false,
    convert: it.uvd.app.ui.convert.ConvertState? = null, menu: AppMenu? = null,
) {
    val c = Uvd.colors
    var tab by rememberSaveable { mutableStateOf(Tab.Download) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    val linkFocus = remember { FocusRequester() }
    var linkTick by remember { mutableStateOf(0) }
    LaunchedEffect(linkTick) { if (linkTick > 0) { withFrameNanos { }; runCatching { linkFocus.requestFocus() } } } // after the frame: the field may be new
    var menuState by rememberSaveable { mutableStateOf(0) } // 0 closed, 1 menu, 2 Informazioni
    var showList by rememberSaveable { mutableStateOf(false) } // phone: the download list replaces the form
    val retries = download?.retryTick?.collectAsState()?.value ?: 0
    // the last ticks already handled survive a rotation, so turning the phone does not switch tab again
    var seenRetries by rememberSaveable { mutableStateOf(0) }
    LaunchedEffect(retries) { if (retries > seenRetries) { tab = Tab.Download; showList = false }; seenRetries = retries }
    val converts = convert?.openTick?.collectAsState()?.value ?: 0
    var seenConverts by rememberSaveable { mutableStateOf(0) }
    LaunchedEffect(converts) { if (converts > seenConverts) tab = Tab.Convert; seenConverts = converts }
    // the Convertitore's "FFmpeg non è installato" must go away as soon as Scarica finishes installing the engine
    val engine = download?.engineStatus?.collectAsState()?.value
    LaunchedEffect(engine) { convert?.refresh() }
    BoxWithConstraints(
        Modifier.fillMaxSize().background(c.bg).focusRequester(focus).focusTarget().onPreviewKeyEvent { e ->
            val idx = when (e.key) { Key.One -> 0; Key.Two -> 1; Key.Three -> 2; else -> -1 }
            val mod = e.type == KeyEventType.KeyDown && (e.isCtrlPressed || e.isMetaPressed)
            if (mod && idx >= 0) { tab = Tab.entries[idx]; true }
            else if (mod && e.key == Key.L) { tab = Tab.Download; linkTick++; true } // Ctrl+L: jump to the link field
            else false
        },
    ) {
        val wide = maxWidth >= 600.dp
        CompositionLocalProvider(LocalUvdMetrics provides if (touch) UvdMetrics.Touch else UvdMetrics.Desktop, LocalLinkFocus provides linkFocus) {
            val body = @Composable { m: Modifier ->
                Box(m) {
                    when (tab) {
                        Tab.Download -> DownloadScreen(wide, download, if (touch && !wide && download != null) showList else null)
                        Tab.Convert -> ConvertScreen(wide, convert)
                        Tab.History -> HistoryScreen(wide, history)
                    }
                }
            }
            if (wide) Row(Modifier.fillMaxSize()) {
                Column(
                    Modifier.width(84.dp * androidx.compose.ui.platform.LocalDensity.current.fontScale.coerceIn(1f, 2f)).fillMaxHeight().drawBehind { drawRect(c.bd, Offset(size.width - 1.dp.toPx(), 0f), Size(1.dp.toPx(), size.height)) }.padding(top = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Tab.entries.forEach { NavItem(it, it == tab) { t -> tab = t } }
                    if (menu != null) UvdIconButton(UvdIcons.More, "Altre opzioni", { menuState = 1 })
                }
                body(Modifier.weight(1f).fillMaxHeight())
            } else Column(Modifier.fillMaxSize()) {
                if (menu != null) Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.End) {
                    UvdIconButton(UvdIcons.More, "Altre opzioni", { menuState = 1 })
                }
                body(Modifier.weight(1f).fillMaxWidth())
                if (touch && download != null && tab == Tab.Download) DownloadsBar(download, showList) { showList = !showList }
                Row(
                    Modifier.fillMaxWidth().border(1.dp, c.bd).padding(top = 8.dp, bottom = 12.dp),
                    horizontalArrangement = Arrangement.SpaceAround,
                ) { Tab.entries.forEach { NavItem(it, it == tab) { t -> tab = t } } }
            }
            if (menu != null && menuState > 0) MenuOverlay(
                menu, menuState == 2, onAbout = { menuState = 2 }, onClose = { menuState = 0 },
                onUpdate = { menuState = 0; tab = Tab.Download; showList = false; menu.updateEngine() }, // the result shows in Scarica
            )
        }
    }
}

@Composable
private fun NavItem(tab: Tab, selected: Boolean, onSelect: (Tab) -> Unit) {
    val c = Uvd.colors
    Column(
        Modifier.defaultMinSize(minWidth = 64.dp, minHeight = 48.dp).testTag("tab-${tab.name}")
            // ring outside, then clip: hover/press follow the rounded shape; the padding keeps the ring off the text
            .focusRing(UvdShapes.navIndicator).clip(UvdShapes.navIndicator).selectable(selected, role = Role.Tab) { onSelect(tab) }
            .padding(horizontal = 4.dp, vertical = 6.dp), // vertical room for descenders (the "g" of Cronologia)
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(
            Modifier.size(56.dp, 32.dp).background(if (selected) c.pc else androidx.compose.ui.graphics.Color.Transparent, UvdShapes.navIndicator),
            contentAlignment = Alignment.Center,
        ) { Icon(tab.icon, null, Modifier.size(22.dp), tint = if (selected) c.ac else c.mu) }
        Text(tab.label, style = UvdType.label, color = if (selected) c.tx else c.mu, maxLines = 1, softWrap = false) // "Convertitore" must not break
    }
}

/** Phone: "N download · M in corso" above the navigation; a tap swaps the form for the list and back. */
@Composable
private fun DownloadsBar(download: it.uvd.app.ui.download.DownloadState, open: Boolean, onToggle: () -> Unit) {
    val c = Uvd.colors
    val items by download.items.collectAsState()
    if (items.isEmpty()) return
    val running = items.count { !it.item.status.isFinished }
    Row(
        Modifier.fillMaxWidth().background(c.pc).border(1.dp, c.bd).heightIn(min = 48.dp).testTag("downloads-bar")
            .selectable(open, role = Role.Button, onClick = onToggle).padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("${items.size} download · $running in corso", Modifier.weight(1f), style = UvdType.body, color = c.tx)
        Text(if (open) "Torna al link" else "Apri la lista", style = UvdType.secondary, color = c.ac)
    }
}

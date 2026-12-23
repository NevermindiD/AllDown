package it.uvd.app.ui.download

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.layout.ContentScale
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import it.uvd.app.core.hostOf
import it.uvd.app.core.checkSection
import it.uvd.app.core.estimateDownloadBytes
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import it.uvd.app.core.CheckLevel
import it.uvd.app.core.MSG_CONFIRM
import it.uvd.app.core.QueueStatus
import it.uvd.app.core.SafetyReport
import it.uvd.app.core.VideoFormat
import it.uvd.app.core.FormatKind
import it.uvd.app.core.VideoMetadata
import it.uvd.app.core.formatSize
import it.uvd.app.core.formatEta
import it.uvd.app.ui.*
import it.uvd.app.ui.auth.AccountSection

const val MSG_FILE_CHECKS = "Ogni file scaricato viene controllato: se non sembra un video valido viene messo da parte."
const val GUIDE_LIST = "Incolla il link di un video e premi Analizza."
const val MSG_ENGINE_PREPARING = "Preparo il motore di download (una sola volta)…"

@Composable
private fun Label(text: String) = Text(text, Modifier.padding(bottom = 6.dp), Uvd.colors.mu, style = UvdType.label)

@Composable
private fun Line() = Box(Modifier.fillMaxWidth().height(1.dp).background(Uvd.colors.bd))

/** The form column: link, analysis result, quality, folder, "Scarica" and the collapsed account section. */
@Composable
fun DownloadForm(s: DownloadState, modifier: Modifier = Modifier) {
    val c = Uvd.colors
    val link by s.link.collectAsState()
    val analysis by s.analysis.collectAsState()
    val engine by s.engineStatus.collectAsState()
    val note by s.updateNote.collectAsState()
    val banner by s.notice.collectAsState()
    val ready = engine == EngineStatus.Ready
    val clipboard = LocalClipboardManager.current
    val clipOn by s.clipboardEnabled.collectAsState()
    val windowFocused = LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(windowFocused) { if (windowFocused) s.checkClipboard(clipboard.getText()?.text) } // pastes only; never analyses
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        banner?.let { text ->
            Row(
                Modifier.fillMaxWidth().background(c.ec, UvdShapes.control).padding(12.dp).testTag("notice"),
                horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(text, Modifier.weight(1f).live(), style = UvdType.secondary, color = c.tx)
                UvdButton("Ho capito", s::dismissNotice)
            }
        }
        Panel(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                EnginePanel(engine, s::startSetup)
                note?.let { Text(it, style = UvdType.secondary, color = c.mu) }
                Column {
                    Label("Link del video")
                    UvdTextField(
                        link, s::setLink, "https://",
                        Modifier.focusRequester(LocalLinkFocus.current).onPreviewKeyEvent { e -> if (e.type == KeyEventType.KeyDown && e.key == Key.Enter) { s.analyze(); true } else false },
                        description = "Link del video",
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    UvdButton("Incolla", { clipboard.getText()?.text?.let(s::setLink) }, Modifier.weight(1f), icon = UvdIcons.Paste)
                    UvdButton("Analizza", s::analyze, Modifier.weight(1f), tonal = true, enabled = ready)
                }
                TickRow("Incolla da solo i link copiati", clipOn, Modifier.testTag("opt-clipboard")) { s.setClipboardEnabled(it) }
                val offer by s.clipboardOffer.collectAsState()
                offer?.let { url ->
                    Row(Modifier.fillMaxWidth().background(c.ec, UvdShapes.control).padding(12.dp).live().testTag("clipboard-offer"),
                        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Hai copiato un link nuovo (${hostOf(url) ?: url}): usarlo al posto di questo video?", Modifier.weight(1f), c.tx, style = UvdType.secondary)
                        UvdButton("Sì", s::acceptClipboardOffer, Modifier.testTag("clipboard-yes"))
                        UvdButton("No", s::declineClipboardOffer, Modifier.testTag("clipboard-no"))
                    }
                }
                when (val a = analysis) {
                    Analysis.Idle -> {}
                    Analysis.Running -> Row(Modifier.live(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Analisi del link…", Modifier.weight(1f), c.mu, style = UvdType.body)
                        UvdButton("Annulla", s::cancelAnalysis)
                    }
                    is Analysis.Error -> Row(Modifier.live(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(UvdIcons.Warning, null, Modifier.size(16.dp), tint = c.er)
                        Text(a.message, style = UvdType.secondary, color = c.er)
                    }
                    is Analysis.Ready, is Analysis.Playlist -> {}
                }
            }
            val a = analysis
            if (a is Analysis.Ready) {
                Line()
                Result(a.meta, a.warnings, a.safety, s)
            } else if (a is Analysis.Playlist) {
                Line()
                PlaylistPanel(a, s)
            }
        }
        AccountSection(
            s.auth.collectAsState().value, s.detectedBrowser.collectAsState().value, s.os, s::setAuth, s::pickCookies,
            sites = s.siteLogins, onLogin = s::loginToSite, expandedState = s.accountOpen, sitesState = s.sitesOpen,
        )
    }
}

@Composable
private fun EnginePanel(status: EngineStatus, onRetry: () -> Unit) {
    val c = Uvd.colors
    when (status) {
        EngineStatus.Ready -> {}
        is EngineStatus.Installing -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(MSG_ENGINE_PREPARING, style = UvdType.body, color = c.tx)
            if (status.label.isNotEmpty()) Text(status.label, style = UvdType.secondary, color = c.mu)
            UvdBar((status.fraction ?: 0.0).toFloat(), "Preparazione del motore" + (status.fraction?.let { " ${(it * 100).toInt()}%" } ?: ""))
        }
        is EngineStatus.Failed -> Column(
            Modifier.fillMaxWidth().background(c.ec, UvdShapes.control).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("Non sono riuscito a preparare il motore di download. ${status.message}", Modifier.live(), style = UvdType.secondary, color = c.er)
            UvdButton("Riprova", onRetry, icon = UvdIcons.Retry)
        }
    }
}

@Composable
private fun Result(meta: VideoMetadata, warnings: List<String>, safety: SafetyReport, s: DownloadState) {
    val c = Uvd.colors
    val selected by s.selectedFormat.collectAsState()
    val confirmed by s.confirmed.collectAsState()
    Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            val thumb by s.thumbnail.collectAsState()
            Box(Modifier.size(88.dp, 50.dp).clip(UvdShapes.control).background(c.tr).testTag("thumb"), contentAlignment = Alignment.BottomEnd) {
                thumb?.let { Image(it, null, Modifier.fillMaxSize().testTag("thumb-image"), contentScale = ContentScale.Crop) }
                Text(meta.durationFormatted.takeIf { meta.durationSeconds != null && meta.durationSeconds > 0 } ?: "", Modifier.padding(4.dp), c.tx, style = UvdType.label)
            }
            Column(Modifier.weight(1f)) {
                Text(meta.title, color = c.tx, style = UvdType.itemTitle, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(listOfNotNull(meta.platform, meta.uploader).joinToString(" · "), color = c.mu, style = UvdType.secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        warnings.firstOrNull()?.let { Text(it, style = UvdType.secondary, color = c.mu) }
        SafetyBox(safety, confirmed) { s.confirmed.value = it }
        Column {
            Label("Qualità")
            Select(
                selected ?: "", meta.formats.map { it.formatId to it.title() }, true, "Qualità", Modifier.fillMaxWidth(), { s.selectedFormat.value = it },
                detail = { id -> meta.formats.firstOrNull { it.formatId == id }?.let { f -> listOfNotNull(f.meta().ifEmpty { null }, f.filesize?.takeIf { it > 0 }?.let { "circa ${formatSize(it)}" }).joinToString(" · ") } },
            )
        }
        val kind = meta.formats.firstOrNull { it.formatId == selected }?.kind
        if (kind == FormatKind.AUDIO_EXTRACT) AudioFormatPicker(s)
        OptionsBox(s, meta, audioOnly = kind == FormatKind.AUDIO_EXTRACT || kind == FormatKind.AUDIO)
        FolderRow(s)
        val from by s.sectionFrom.collectAsState()
        val to by s.sectionTo.collectAsState()
        val section = checkSection(from, to, meta.durationSeconds)
        val rangeError = section.error
        val opts by s.options.collectAsState()
        val estimate = meta.formats.firstOrNull { it.formatId == selected }?.let {
            estimateDownloadBytes(it, meta.durationSeconds, opts.copy(startSec = section.startSec, endSec = section.endSec))
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (rangeError != null) Text(rangeError, Modifier.live(), style = UvdType.secondary, color = c.er)
            estimate?.let { Text("Peso previsto: circa ${formatSize(it)}", style = UvdType.secondary, color = c.mu) }
            val learned by s.speed.collectAsState()
            val speed = learned?.let { l -> opts.limitMBps?.let { minOf(l, it * 1024.0 * 1024.0) } ?: l }
            if (estimate != null && speed != null && speed > 0) Text("Tempo previsto: ${formatEta(estimate / speed)}", Modifier.testTag("download-time"), style = UvdType.secondary, color = c.mu)
            UvdPrimaryButton("Scarica", UvdIcons.Download, s::downloadSelected, Modifier.testTag("download-button"), enabled = !safety.blocked && (!safety.needsConfirm || confirmed) && rangeError == null)
            // the list may be below the screen (phone held sideways): the count shows at once that "Scarica" worked
            val list by s.items.collectAsState()
            val active = list.count { !it.item.status.isFinished }
            Text(if (active > 0) "In lista: $active in corso o in attesa" else "Aggiunge alla lista dei download", Modifier.live().testTag("queued-count"), style = UvdType.secondary, color = c.mu)
        }
    }
}

@Composable
internal fun FolderRow(s: DownloadState) {
    if (Uvd.metrics.touch) return // phone: files go to the gallery, there is no folder to choose
    val dir by s.dir.collectAsState()
    Column {
        Label("Salva in")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            UvdTextField(dir, s::setDir, "Cartella", Modifier.weight(1f), description = "Cartella di destinazione")
            UvdButton("Sfoglia", s::chooseFolder, icon = UvdIcons.Folder)
        }
    }
}

const val MSG_CHECKS_PASSED = "Controlli di sicurezza superati"

/** The result of each safety check as icon + words (never colour alone); one line when all pass. The tick appears when a check asks for it. */
@Composable
internal fun SafetyBox(report: SafetyReport, confirmed: Boolean, onConfirm: (Boolean) -> Unit) {
    if (report.checks.isEmpty()) return
    val c = Uvd.colors
    var open by remember(report) { mutableStateOf(!report.allOk) }
    Column(Modifier.fillMaxWidth().testTag("safety"), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        // all passed: the header stays and toggles the list (a second click closes it); otherwise the list is always open
        if (report.allOk) Row(
            Modifier.fillMaxWidth().heightIn(min = Uvd.metrics.button).focusRing(UvdShapes.control)
                .clickable(role = Role.Button, onClickLabel = if (open) "Nascondi i controlli" else "Mostra i controlli") { open = !open },
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(UvdIcons.Check, null, Modifier.size(16.dp), tint = c.ok)
            Text(MSG_CHECKS_PASSED, Modifier.weight(1f), c.tx, style = UvdType.secondary)
            Icon(if (open) UvdIcons.ChevronUp else UvdIcons.ChevronDown, null, Modifier.size(16.dp), tint = c.mu)
        } else Text("Controlli di sicurezza", Modifier.semantics { heading() }, c.mu, style = UvdType.label)
        if (open) {
            for (k in report.checks) {
                val (icon, tint, word) = when (k.level) {
                    CheckLevel.OK, CheckLevel.INFO -> Triple(UvdIcons.Check, c.ok, "Superato")
                    CheckLevel.WARN -> Triple(UvdIcons.Warning, c.er, "Attenzione")
                    CheckLevel.BLOCK -> Triple(UvdIcons.Block, c.er, "Bloccato")
                }
                Row(Modifier.fillMaxWidth().live(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
                    Icon(icon, word, Modifier.padding(top = 2.dp).size(16.dp), tint = tint)
                    Text(k.text, color = if (k.level == CheckLevel.WARN || k.level == CheckLevel.BLOCK) c.er else c.tx, style = UvdType.secondary)
                }
            }
        }
        if (report.needsConfirm && !report.blocked) Row(
            Modifier.fillMaxWidth().heightIn(min = Uvd.metrics.button).focusRing(UvdShapes.control)
                .toggleable(confirmed, role = Role.Checkbox, onValueChange = onConfirm).testTag("confirm-tick"),
            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(20.dp).border(2.dp, if (confirmed) c.ac else c.bi, UvdShapes.control), contentAlignment = Alignment.Center) {
                if (confirmed) Icon(UvdIcons.Check, null, Modifier.size(14.dp), tint = c.ac)
            }
            Text(MSG_CONFIRM, color = c.tx, style = UvdType.body)
        }
    }
}

private fun VideoFormat.title() = when {
    kind == FormatKind.AUTO_BEST || kind == FormatKind.AUDIO_EXTRACT -> resolution
    isAudio && !isVideo -> "Solo audio"
    else -> resolution
}

private fun VideoFormat.meta() = listOfNotNull(
    ext.uppercase().takeIf { kind != FormatKind.AUTO_BEST && kind != FormatKind.AUDIO_EXTRACT }, codecLabel.takeIf { it.isNotEmpty() && isVideo },
    fps?.takeIf { it > 30 }?.let { "${it.toInt()} fps" }, tbr?.takeIf { isAudio && !isVideo && it > 0 }?.let { "${it.toInt()} kbps" },
).joinToString(" · ")

/** The download list: header with count and "Svuota", then one row per queue item. */
@Composable
fun DownloadList(s: DownloadState, wide: Boolean, modifier: Modifier = Modifier) {
    val c = Uvd.colors
    val items by s.items.collectAsState()
    val roomy = wide && LocalDensity.current.fontScale <= 1.3f // big text: stack the buttons under the row
    val max by s.maxConcurrent.collectAsState()
    Column(modifier) {
        val together = @Composable {
            Text(if (wide) "Insieme" else "Quanti download insieme", color = c.mu, style = UvdType.secondary)
            UvdIconButton(UvdIcons.Remove, "Meno download insieme", { s.setMaxConcurrent(max - 1) }, Modifier.testTag("max-less"))
            Text("$max", Modifier.testTag("max-value").semantics { contentDescription = "Download insieme: $max" }, c.tx, style = UvdType.itemTitle)
            UvdIconButton(UvdIcons.Add, "Più download insieme", { s.setMaxConcurrent(max + 1) }, Modifier.testTag("max-more"))
        }
        Row(Modifier.padding(bottom = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Download", Modifier.semantics { heading() }, c.tx, style = UvdType.listTitle)
            Text(if (items.isEmpty()) "" else "${items.size} in lista", Modifier.weight(1f), c.mu, style = UvdType.secondary)
            if (wide) together()
            if (items.any { it.item.status.isFinished }) UvdButton("Svuota", s::clearFinished, icon = UvdIcons.Trash)
        }
        // phone: the "Insieme" controls get their own row, or "Svuota" squeezes the header into vertical letters
        if (!wide) Row(Modifier.padding(bottom = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) { together() }
        Panel(Modifier.fillMaxWidth()) {
            if (items.isEmpty()) Text(
                GUIDE_LIST, Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 40.dp), c.mu,
                style = UvdType.body.copy(textAlign = TextAlign.Center),
            ) else items.forEachIndexed { i, v ->
                if (i > 0) Line()
                ItemRow(s, v, roomy)
            }
        }
        Text(MSG_FILE_CHECKS, Modifier.padding(top = 8.dp), c.mu, style = UvdType.secondary)
    }
}

@Composable
private fun ItemRow(s: DownloadState, v: ItemView, wide: Boolean) {
    val c = Uvd.colors
    val item = v.item
    var showDetail by remember(item.id) { mutableStateOf(false) }
    var openFailed by remember(item.id) { mutableStateOf(false) }
    var folderFailed by remember(item.id) { mutableStateOf(false) }
    val failed = item.status == QueueStatus.FAILED
    // finished rows have 2-3 wide buttons: beside the title they squeezed it to a few letters, so they go below it
    val sideButtons = wide && !item.status.isFinished && !v.conflict
    val blocked = item.status == QueueStatus.BLOCKED
    val buttons = @Composable { m: Modifier ->
        // phone: three equal thirds pushed "Tieni entrambi" onto two lines; natural widths, wrapping only if they do not fit
        if (v.conflict && !wide) ConflictButtons(m) {
            UvdButton("Sostituisci", { s.resolveConflict(item.id, true) })
            UvdButton("Tieni entrambi", { s.resolveConflict(item.id, false) })
            UvdButton("Annulla", { s.cancel(item.id) })
        } else Row(m, horizontalArrangement = Arrangement.spacedBy(6.dp, if (wide) Alignment.End else Alignment.Start)) {
            val w = if (wide) Modifier else Modifier.weight(1f)
            when {
                v.conflict -> {
                    UvdButton("Sostituisci", { s.resolveConflict(item.id, true) }, w)
                    UvdButton("Tieni entrambi", { s.resolveConflict(item.id, false) }, w)
                    UvdButton("Annulla", { s.cancel(item.id) }, w)
                }
                !item.status.isFinished -> UvdButton("Annulla", { s.cancel(item.id) }, w)
                item.status == QueueStatus.DONE -> {
                    // narrow: text only, an icon pushed "Condividi" onto two lines
                    UvdButton("Apri", { openFailed = !s.open(item.filePath) }, w, icon = if (wide) UvdIcons.Open else null)
                    UvdButton(if (Uvd.metrics.touch) "Condividi" else "Mostra nella cartella", { folderFailed = !s.showInFolder(item.filePath) }, w, icon = if (wide) UvdIcons.Folder else null)
                    UvdButton("Rimuovi", { s.remove(item.id) }, w)
                }
                item.status == QueueStatus.BLOCKED -> {
                    UvdButton("Apri quarantena", { s.openQuarantine() }, w, icon = UvdIcons.Open)
                    UvdButton("Rimuovi", { s.remove(item.id) }, w)
                }
                else -> {
                    UvdButton("Riprova", { s.retryItem(item.id) }, w, icon = UvdIcons.Retry)
                    UvdButton("Rimuovi", { s.remove(item.id) }, w)
                }
            }
        }
    }
    Column(
        Modifier.fillMaxWidth().background(if (failed || blocked) c.ec else Color.Transparent).padding(horizontal = 16.dp, vertical = 10.dp).testTag("item-${item.id}"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(item.title, color = c.tx, style = UvdType.itemTitle, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Status(v)
                if (v.info.isNotEmpty()) Text(v.info, Modifier.live(), color = c.mu, style = UvdType.secondary)
                if (item.status == QueueStatus.RUNNING && !v.conflict) UvdBar((item.percent / 100.0).toFloat(), "${v.phase.ifEmpty { "Scaricamento" }} ${item.percent.toInt()}%")
            }
            if (sideButtons) buttons(Modifier)
        }
        if (failed) Text(
            if (showDetail) "Nascondi dettagli" else "Mostra dettagli",
            Modifier.heightIn(min = Uvd.metrics.button).clickable(role = Role.Button) { showDetail = !showDetail }.wrapContentHeight(Alignment.CenterVertically), c.ac, style = UvdType.secondary,
        )
        if (failed && showDetail) Text(v.detail, color = c.mu, style = UvdType.secondary)
        if (v.note.isNotEmpty()) Text(v.note, Modifier.live(), color = c.er, style = UvdType.secondary)
        if (openFailed) Text("Non riesco ad aprire il file: forse è stato spostato o eliminato.", Modifier.live(), color = c.er, style = UvdType.secondary)
        if (folderFailed) Text("Non riesco ad aprire la cartella: forse è stata spostata o eliminata.", Modifier.live(), color = c.er, style = UvdType.secondary)
        if (!sideButtons) buttons(Modifier.fillMaxWidth())
    }
}

@Composable
private fun Status(v: ItemView) {
    val c = Uvd.colors
    val item = v.item
    val (icon, color, text) = when {
        v.conflict -> Triple(UvdIcons.Warning, c.mu, "Esiste già un file con questo nome")
        item.status == QueueStatus.QUEUED -> Triple(UvdIcons.Download, c.mu, "In attesa")
        item.status == QueueStatus.RUNNING -> Triple(
            UvdIcons.Download, c.mu,
            listOfNotNull(
                (v.phase.ifEmpty { "Scaricamento" }) + if (v.phase == "Unione…") "" else " ${item.percent.toInt()}%",
                v.speed, v.eta?.let { "mancano $it" },
            ).joinToString(" · "),
        )
        item.status == QueueStatus.DONE -> Triple(UvdIcons.Check, c.ok, "Scaricato" + if (v.sizeBytes > 0) " · ${formatSize(v.sizeBytes)}" else "")
        item.status == QueueStatus.FAILED -> Triple(UvdIcons.Warning, c.er, item.message)
        item.status == QueueStatus.BLOCKED -> Triple(UvdIcons.Block, c.er, item.message)
        else -> Triple(UvdIcons.Close, c.mu, "Annullato")
    }
    Row(Modifier.live(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Top) {
        Icon(icon, null, Modifier.padding(top = 2.dp).size(14.dp), tint = color)
        Text(text, color = color, style = UvdType.secondary)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ConflictButtons(modifier: Modifier, content: @Composable () -> Unit) =
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { content() }

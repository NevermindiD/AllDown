package it.uvd.app.ui.convert

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import it.uvd.app.core.formatSize
import it.uvd.app.core.formatEta
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import it.uvd.app.ui.*
import it.uvd.app.ui.download.TickRow

const val GUIDE_CONVERSIONS = "Scegli un file e premi Converti: le conversioni appaiono qui."

@Composable
private fun Label(text: String) = Text(text, Modifier.padding(bottom = 6.dp), Uvd.colors.mu, style = UvdType.label)

@Composable
private fun Line() = Box(Modifier.fillMaxWidth().height(1.dp).background(Uvd.colors.bd))

@Composable
private fun Segment(text: String, selected: Boolean, enabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val c = Uvd.colors
    Box(
        modifier.alpha(if (enabled) 1f else 0.5f).heightIn(min = Uvd.metrics.field).focusRing(androidx.compose.ui.graphics.RectangleShape)
            .background(if (selected) c.pc else Color.Transparent)
            .selectable(selected, enabled, Role.RadioButton, onClick = onClick).testTag("mode-$text"),
        contentAlignment = Alignment.Center,
    ) { Text(text, style = UvdType.button, color = c.tx) }
}

@Composable
private fun Hint(text: String, tag: String) =
    Text(text, Modifier.padding(top = 4.dp).live().testTag(tag), Uvd.colors.mu, style = UvdType.secondary)

/** Collapsed "Altre opzioni" box (closed by default). */
@Composable
private fun MoreOptions(removeAudio: Boolean, onRemoveAudio: (Boolean) -> Unit) {
    val c = Uvd.colors
    var expanded by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().border(1.dp, c.bd, UvdShapes.control).testTag("conv-options")) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = Uvd.metrics.button).focusRing(UvdShapes.control)
                .clickable(role = Role.Button) { expanded = !expanded }
                .semantics { stateDescription = if (expanded) "aperto" else "chiuso" }.padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Altre opzioni" + if (removeAudio) " · senza audio" else "", Modifier.weight(1f), style = UvdType.body, color = c.tx)
            Icon(if (expanded) UvdIcons.ChevronUp else UvdIcons.ChevronDown, null, Modifier.size(18.dp), tint = c.mu)
        }
        if (expanded) Column(Modifier.padding(horizontal = 12.dp)) {
            TickRow("Togli l'audio", removeAudio, Modifier.testTag("opt-no-audio"), onRemoveAudio)
        }
    }
}

/** The form column: file, type, format and quality, folder, "Converti". */
@Composable
fun ConvertForm(s: ConvertState, modifier: Modifier = Modifier) {
    val c = Uvd.colors
    val file by s.file.collectAsState()
    val probe by s.probe.collectAsState()
    val mode by s.mode.collectAsState()
    val formatV by s.formatVideo.collectAsState()
    val formatA by s.formatAudio.collectAsState()
    val bitrate by s.bitrate.collectAsState()
    val quality by s.quality.collectAsState()
    val dir by s.dir.collectAsState()
    val extras by s.extraFiles.collectAsState()
    val extrasNote by s.extrasNote.collectAsState()
    val reading by s.readingExtras.collectAsState()
    val removeAudio by s.removeAudio.collectAsState()
    val noFfmpeg by s.ffmpegMissing.collectAsState()
    LaunchedEffect(Unit) { s.refresh() }
    val info = (probe as? Probe.Ready)?.info
    val infos = listOfNotNull(info) + extras.map { it.info } // all chosen files, not just the first
    val hasVideo = modeAvailable(ConvMode.Video, infos)
    val hasAudio = modeAvailable(ConvMode.Audio, infos)
    val format = if (mode == ConvMode.Video) formatV else formatA
    val usesQuality = qualityApplies(mode, format)
    val qualityOptions = if (mode == ConvMode.Video) VIDEO_QUALITIES else AUDIO_BITRATES
    Column(modifier) { Panel(Modifier.fillMaxWidth().fileDrop(s::setFile)) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (noFfmpeg) Row(
                Modifier.fillMaxWidth().live().background(c.ec, UvdShapes.control).padding(12.dp).testTag("no-ffmpeg"), horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(UvdIcons.Warning, null, Modifier.size(16.dp), tint = c.er)
                Text(MSG_NO_FFMPEG, style = UvdType.secondary, color = c.er)
            }
            Column {
                Label("File da convertire")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    // phone: nobody types paths, and the picked file lives in a cache folder; show just its name
                    if (Uvd.metrics.touch) Text(
                        fileNameOf(file).ifEmpty { "Nessun file scelto" }, Modifier.weight(1f).testTag("file-name"), c.tx,
                        style = UvdType.body, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    ) else UvdTextField(
                        file, s::setFile, "Scegli un file o trascinalo qui",
                        Modifier.weight(1f).onPreviewKeyEvent { e -> if (e.type == KeyEventType.KeyDown && e.key == Key.Enter) { s.onEnter(); true } else false },
                        description = "File da convertire",
                    )
                    UvdButton("Scegli file", s::chooseFile, icon = UvdIcons.Folder)
                }
                when (val p = probe) {
                    Probe.Reading -> Text("Lettura del file…", Modifier.padding(top = 4.dp).live(), c.mu, style = UvdType.secondary)
                    is Probe.Ready -> Text(p.info.summary, Modifier.padding(top = 4.dp).live().testTag("file-summary"), c.mu, style = UvdType.secondary)
                    is Probe.Error -> Row(Modifier.padding(top = 4.dp).live(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(UvdIcons.Warning, null, Modifier.size(16.dp), tint = c.er)
                        Text(p.message, style = UvdType.secondary, color = c.er)
                    }
                    Probe.Idle -> {}
                }
                if (extras.isNotEmpty()) {
                    val names = (listOf(file) + extras.map { it.path }).map(::fileNameOf)
                    Text("${names.size} file scelti", Modifier.padding(top = 4.dp).live().testTag("files-count"), c.tx, style = UvdType.secondary)
                    Text(
                        names.take(5).joinToString("\n") + if (names.size > 5) "\ne altri ${names.size - 5}" else "",
                        Modifier.testTag("files-list"), c.mu, style = UvdType.secondary,
                    )
                }
                if (reading) Text("Lettura dei file…", Modifier.padding(top = 4.dp).live().testTag("reading-files"), c.mu, style = UvdType.secondary)
                extrasNote?.let {
                    Row(Modifier.padding(top = 4.dp).live().testTag("extras-note"), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(UvdIcons.Warning, null, Modifier.size(16.dp), tint = c.er)
                        Text(it, style = UvdType.secondary, color = c.er)
                    }
                }
            }
        }
        Line()
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Column {
                Label("Tipo di conversione")
                Row(Modifier.fillMaxWidth().clip(UvdShapes.control).border(1.dp, c.bi, UvdShapes.control).selectableGroup()) {
                    Segment("Video", mode == ConvMode.Video, hasVideo, Modifier.weight(1f)) { s.setMode(ConvMode.Video) }
                    Box(Modifier.width(1.dp).height(Uvd.metrics.field).background(c.bi))
                    Segment("Audio", mode == ConvMode.Audio, hasAudio, Modifier.weight(1f)) { s.setMode(ConvMode.Audio) }
                }
                (modeBlockedReason(ConvMode.Video, infos) ?: modeBlockedReason(ConvMode.Audio, infos))?.let { Hint(it, "mode-blocked") }
                skippedHint(mode, infos)?.let { Hint(it, "skipped-hint") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f)) {
                    Label("Formato")
                    Select(format, s.formats().map { it to it.uppercase() }, true, "Formato", Modifier.fillMaxWidth(), s::setFormat)
                }
                Column(Modifier.weight(1f)) {
                    Label("Qualità")
                    Select(
                        if (mode == ConvMode.Video) quality else bitrate, qualityOptions, usesQuality, "Qualità", Modifier.fillMaxWidth(),
                        if (mode == ConvMode.Video) s::setQuality else s::setBitrate,
                    )
                }
            }
            if (mode == ConvMode.Video && format != "gif" && infos.any { it.hasAudio }) MoreOptions(removeAudio, s::setRemoveAudio) // gif has no sound anyway
            val applying = infos.filter { appliesTo(it, mode) }
            if (mode == ConvMode.Video && format == "gif") gifWarning(applying)?.let { Hint(it, "gif-warning") }
            sameFormatHint(mode, format, listOfNotNull(probe as? Probe.Ready) + extras)?.let { Hint(it, "same-format") }
        }
        if (!Uvd.metrics.touch) { // phone: the result goes to the gallery (Music or Movies)
            Line()
            Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                Label("Salva in")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    UvdTextField(dir, s::setDir, "Cartella", Modifier.weight(1f), description = "Cartella di destinazione")
                    UvdButton("Sfoglia", s::chooseFolder, icon = UvdIcons.Folder)
                }
            }
        }
        Line()
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            val enabled = probe is Probe.Ready && !noFfmpeg && !reading
            // the total only when every file can be guessed
            val applying = infos.filter { appliesTo(it, mode) } // skipped files add nothing (a GIF has no audio, an audio file no picture)
            estimateTotal(infos, mode, format, bitrate, quality, removeAudio)?.let {
                Text("Peso previsto: circa ${formatSize(it)}", Modifier.padding(bottom = 8.dp).live().testTag("convert-estimate"), c.mu, style = UvdType.secondary)
            }
            val speed by (if (mode == ConvMode.Video) s.speedVideo else s.speedAudio).collectAsState()
            val durations = applying.map { it.durationSeconds }
            if (durations.isNotEmpty() && durations.all { it != null }) speed?.takeIf { it > 0 }?.let {
                Text("Tempo previsto: ${formatEta(durations.sumOf { d -> d!! } / it)}", Modifier.padding(bottom = 8.dp).live().testTag("convert-time"), c.mu, style = UvdType.secondary)
            }
            UvdPrimaryButton("Converti", UvdIcons.Convert, s::convert, Modifier.testTag("convert"), enabled)
        }
    }
}
}

/** "Conversioni": header with count and "Svuota", then one row per conversion. */
@Composable
fun ConvertList(s: ConvertState, wide: Boolean, modifier: Modifier = Modifier) {
    val c = Uvd.colors
    val items by s.items.collectAsState()
    val roomy = wide && LocalDensity.current.fontScale <= 1.3f // big text: stack the buttons under the row
    Column(modifier) {
        Row(Modifier.padding(bottom = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Conversioni", Modifier.semantics { heading() }, c.tx, style = UvdType.listTitle)
            Text(if (items.isEmpty()) "" else "${items.size} in lista", Modifier.weight(1f), c.mu, style = UvdType.secondary)
            if (items.any { it.status.isFinished }) UvdButton("Svuota", s::clearFinished, icon = UvdIcons.Trash)
        }
        Panel(Modifier.fillMaxWidth()) {
            if (items.isEmpty()) Text(
                GUIDE_CONVERSIONS, Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 40.dp), c.mu,
                style = UvdType.body.copy(textAlign = TextAlign.Center),
            ) else items.forEachIndexed { i, v -> if (i > 0) Line(); ConvRow(s, v, roomy) }
        }
    }
}

@Composable
private fun ConvRow(s: ConvertState, v: ConvItem, wide: Boolean) {
    val c = Uvd.colors
    val msg by s.rowMessage.collectAsState()
    val failed = v.status == ConvStatus.Failed
    var showDetail by remember(v.id) { mutableStateOf(false) }
    val buttons = @Composable { m: Modifier ->
        Row(m, horizontalArrangement = Arrangement.spacedBy(6.dp, if (wide) Alignment.End else Alignment.Start)) {
            val w = if (wide) Modifier else Modifier.weight(1f)
            when (v.status) {
                ConvStatus.Conflict -> {
                    UvdButton("Sostituisci", { s.resolveConflict(v.id, true) }, w)
                    UvdButton("Tieni entrambi", { s.resolveConflict(v.id, false) }, w)
                    UvdButton("Annulla", { s.cancel(v.id) }, w)
                }
                ConvStatus.Queued, ConvStatus.Running -> UvdButton("Annulla", { s.cancel(v.id) }, w)
                ConvStatus.Done -> {
                    UvdButton("Apri", { s.open(v) }, w, icon = if (wide) UvdIcons.Open else null)
                    UvdButton(if (Uvd.metrics.touch) "Condividi" else "Mostra nella cartella", { s.showInFolder(v) }, w, icon = if (wide) UvdIcons.Folder else null)
                    UvdButton("Rimuovi", { s.remove(v.id) }, w)
                }
                else -> UvdButton("Rimuovi", { s.remove(v.id) }, w)
            }
        }
    }
    val (icon, color, text) = when (v.status) {
        ConvStatus.Queued -> Triple(UvdIcons.Convert, c.mu, "In attesa")
        ConvStatus.Conflict -> Triple(UvdIcons.Warning, c.mu, "Esiste già un file con questo nome")
        ConvStatus.Running -> Triple(
            UvdIcons.Convert, c.mu, listOfNotNull("Conversione" + (v.percent?.let { " ${it.toInt()}%" } ?: "…"), v.eta?.let { "mancano $it" }).joinToString(" · "),
        )
        ConvStatus.Done -> Triple(UvdIcons.Check, c.ok, "Convertito · ${v.summary}")
        ConvStatus.Failed -> Triple(UvdIcons.Warning, c.er, v.message)
        ConvStatus.Cancelled -> Triple(UvdIcons.Close, c.mu, "Annullato")
        ConvStatus.Skipped -> Triple(UvdIcons.Warning, c.mu, v.message)
    }
    Column(
        Modifier.fillMaxWidth().background(if (failed) c.ec else Color.Transparent).padding(horizontal = 16.dp, vertical = 10.dp).testTag("conv-${v.id}"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(v.title, color = c.tx, style = UvdType.itemTitle, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Row(Modifier.live(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Top) {
                    Icon(icon, null, Modifier.padding(top = 2.dp).size(14.dp), tint = color)
                    Text(text, color = color, style = UvdType.secondary)
                }
                if (v.status == ConvStatus.Running) {
                    val f = ((v.percent ?: 0.0) / 100.0).toFloat().coerceIn(0f, 1f)
                    UvdBar(f, "Conversione ${(f * 100).toInt()}%")
                }
            }
            if (wide) buttons(Modifier)
        }
        if (failed && v.detail.isNotEmpty()) {
            Text(
                if (showDetail) "Nascondi dettagli" else "Mostra dettagli",
                Modifier.heightIn(min = Uvd.metrics.button).clickable(role = Role.Button) { showDetail = !showDetail }.wrapContentHeight(Alignment.CenterVertically), c.ac, style = UvdType.secondary,
            )
            if (showDetail) Text(v.detail, color = c.mu, style = UvdType.secondary)
        }
        msg?.takeIf { it.first == v.id }?.let { Text(it.second, Modifier.live(), color = c.er, style = UvdType.secondary) }
        if (!wide) buttons(Modifier.fillMaxWidth())
    }
}

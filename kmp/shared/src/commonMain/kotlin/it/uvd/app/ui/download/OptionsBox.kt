package it.uvd.app.ui.download

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import it.uvd.app.core.AudioFormat
import it.uvd.app.core.SPEED_LIMITS
import it.uvd.app.core.VideoMetadata
import it.uvd.app.core.checkSection
import it.uvd.app.core.resolveSubLang
import it.uvd.app.core.subLangLabel
import it.uvd.app.ui.*

/** Checkbox row: box + words, 48 dp tall, whole row is the target. */
@Composable
internal fun TickRow(text: String, checked: Boolean, modifier: Modifier = Modifier, onChange: (Boolean) -> Unit) {
    val c = Uvd.colors
    Row(
        modifier.fillMaxWidth().heightIn(min = Uvd.metrics.button).focusRing(UvdShapes.control).toggleable(checked, role = Role.Checkbox, onValueChange = onChange),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(20.dp).border(2.dp, if (checked) c.ac else c.bi, UvdShapes.control), contentAlignment = Alignment.Center) {
            if (checked) Icon(UvdIcons.Check, null, Modifier.size(14.dp), tint = c.ac)
        }
        Text(text, Modifier.weight(1f), color = c.tx, style = UvdType.body)
    }
}

/** One choice of a group (radio behaviour): the selected one is filled and outlined, never colour alone (outline + fill). */
@Composable
internal fun Chip(text: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val c = Uvd.colors
    Box(
        modifier.heightIn(min = Uvd.metrics.button).focusRing(UvdShapes.control)
            .background(if (selected) c.pc else Color.Transparent, UvdShapes.control)
            .border(if (selected) 2.dp else 1.dp, if (selected) c.ac else c.bi, UvdShapes.control)
            .selectable(selected, role = Role.RadioButton, onClick = onClick).padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, color = c.tx, style = UvdType.body) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ChipGroup(modifier: Modifier = Modifier, content: @Composable () -> Unit) =
    FlowRow(modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }

@Composable
private fun Label(text: String) = Text(text, Modifier.padding(bottom = 6.dp), Uvd.colors.mu, style = UvdType.label)

/** "Formato audio" choice, shown under the quality list while "Solo audio" is selected. */
@Composable
internal fun AudioFormatPicker(s: DownloadState) {
    val o by s.options.collectAsState()
    Column(Modifier.testTag("audio-format")) {
        Label("Formato audio")
        ChipGroup { for (f in AudioFormat.entries) Chip(f.label, o.audioFormat == f, Modifier.testTag("audio-${f.ext}")) { s.setAudioFormat(f) } }
    }
}

/** Collapsed "Opzioni" box. [meta] is null for a playlist (subtitles and cutting are per video). [audioOnly]: the chosen quality has no video. */
@Composable
internal fun OptionsBox(s: DownloadState, meta: VideoMetadata?, audioOnly: Boolean) {
    val c = Uvd.colors
    val o by s.options.collectAsState()
    val pref by s.subPref.collectAsState()
    val from by s.sectionFrom.collectAsState()
    val to by s.sectionTo.collectAsState()
    val clip by s.clipboardEnabled.collectAsState()
    var expanded by remember { mutableStateOf(false) }
    val langs = meta?.subtitleLangs.orEmpty()
    val lang = resolveSubLang(pref, langs)
    val section = checkSection(from, to, meta?.durationSeconds)
    val summary = listOfNotNull(
        lang?.takeIf { !audioOnly }?.let { "sottotitoli: $it" }, o.limitMBps?.let { "max $it MB/s" },
        if (section.error != null) "tempo da correggere" else if (from.isNotBlank() || to.isNotBlank()) "un pezzo" else null,
    ).joinToString(", ")
    Column(Modifier.fillMaxWidth().border(1.dp, c.bd, UvdShapes.control).testTag("options")) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = Uvd.metrics.button).focusRing(UvdShapes.control)
                .clickable(role = Role.Button) { expanded = !expanded }
                .semantics { stateDescription = if (expanded) "aperto" else "chiuso" }.padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Opzioni" + if (summary.isEmpty()) "" else " · $summary", Modifier.weight(1f), style = UvdType.body, color = c.tx)
            Icon(if (expanded) UvdIcons.ChevronUp else UvdIcons.ChevronDown, null, Modifier.size(18.dp), tint = c.mu)
        }
        if (!expanded) return@Column
        Column(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            if (meta != null) Column {
                Label("Sottotitoli")
                when {
                    audioOnly -> Text("Non disponibili per il solo audio.", style = UvdType.secondary, color = c.mu)
                    langs.isEmpty() -> Text("Questo video non ha sottotitoli.", style = UvdType.secondary, color = c.mu)
                    else -> ChipGroup {
                        Chip("Nessuno", lang == null, Modifier.testTag("sub-none")) { s.setSubPref(null) }
                        // shortcut: only the first 12 languages are shown (YouTube lists over a hundred automatic ones); add a search if one is missing
                        for (l in langs.take(12)) Chip(subLangLabel(l), lang == l, Modifier.testTag("sub-$l")) { s.setSubPref(l) }
                    }
                }
            }
            TickRow("Copertina e informazioni nel file", o.embedInfo, Modifier.testTag("opt-embed")) { s.setEmbedInfo(it) }
            if (meta != null) Column {
                Label("Scarica solo un pezzo")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    UvdTextField(from, { s.sectionFrom.value = it }, "Da (0:00)", Modifier.weight(1f).testTag("section-from"), description = "Inizio del pezzo")
                    UvdTextField(to, { s.sectionTo.value = it }, "A (fine)", Modifier.weight(1f).testTag("section-to"), description = "Fine del pezzo")
                }
                section.error?.let { Text(it, Modifier.live().padding(top = 6.dp).testTag("section-error"), style = UvdType.secondary, color = c.er) }
            }
            Column {
                Label("Limita la velocità")
                ChipGroup {
                    Chip("Nessun limite", o.limitMBps == null, Modifier.testTag("limit-none")) { s.setLimit(null) }
                    for (n in SPEED_LIMITS) Chip("$n MB/s", o.limitMBps == n, Modifier.testTag("limit-$n")) { s.setLimit(n) }
                }
            }
            TickRow("Proponi il link copiato", clip, Modifier.testTag("opt-clipboard")) { s.setClipboardEnabled(it) }
        }
    }
}

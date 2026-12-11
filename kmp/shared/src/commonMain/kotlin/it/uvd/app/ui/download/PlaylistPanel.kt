package it.uvd.app.ui.download

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import it.uvd.app.core.MAX_PLAYLIST_SHOWN
import it.uvd.app.core.formatDuration
import it.uvd.app.ui.*

/** A playlist found by "Analizza": quality preset, ticked videos, folder and "Scarica i selezionati". */
@Composable
internal fun PlaylistPanel(a: Analysis.Playlist, s: DownloadState) {
    val c = Uvd.colors
    val selected by s.playlistSelected.collectAsState()
    val quality by s.playlistQuality.collectAsState()
    val confirmed by s.confirmed.collectAsState()
    val loadingMore by s.playlistLoadingMore.collectAsState()
    val note by s.playlistNote.collectAsState()
    val p = a.playlist
    Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp).testTag("playlist"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Column {
            Text(p.title, Modifier.semantics { heading() }, color = c.tx, style = UvdType.itemTitle, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                if (p.total != null && p.total > p.entries.size) "Playlist · mostro i primi ${p.entries.size} video su ${p.total}" else "Playlist · ${p.entries.size} video",
                color = c.mu, style = UvdType.secondary,
            )
        }
        SafetyBox(a.safety, confirmed) { s.confirmed.value = it }
        Column {
            Text("Qualità per tutti", Modifier.padding(bottom = 6.dp), c.mu, style = UvdType.label)
            ChipGroup { for (q in PLAYLIST_QUALITIES) Chip(q.label, q == quality, Modifier.testTag("pq-${q.label}")) { s.playlistQuality.value = q } }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            UvdButton("Seleziona tutti", s::selectAllPlaylist, Modifier.testTag("pl-all"))
            UvdButton("Nessuno", s::selectNonePlaylist, Modifier.testTag("pl-none"))
        }
        Column {
            p.entries.forEachIndexed { i, e ->
                val dur = e.durationSeconds?.takeIf { it > 0 }?.let { formatDuration(it.toDouble()) }
                val review = if (entryVerdict(e) == EntryVerdict.Review) "da controllare" else null
                TickRow(listOfNotNull(e.title, dur, review).joinToString(" · "), i in selected, Modifier.testTag("pl-$i")) { s.togglePlaylistEntry(i) }
            }
        }
        if (p.hasMore) UvdButton(if (loadingMore) "Carico…" else "Mostra altri $MAX_PLAYLIST_SHOWN", s::loadMorePlaylist, Modifier.testTag("pl-more"))
        FolderRow(s)
        note?.let { Text(it, Modifier.live(), style = UvdType.secondary, color = c.er) }
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            UvdPrimaryButton(
                if (selected.isEmpty()) "Scarica i selezionati" else "Scarica i selezionati (${selected.size})", UvdIcons.Download, s::downloadPlaylist,
                Modifier.testTag("playlist-download"), enabled = selected.isNotEmpty() && !a.safety.blocked && (!a.safety.needsConfirm || confirmed),
            )
            Text("Ogni video va nella lista dei download", style = UvdType.secondary, color = c.mu)
        }
        OptionsBox(s, null, audioOnly = quality.audio)
    }
}

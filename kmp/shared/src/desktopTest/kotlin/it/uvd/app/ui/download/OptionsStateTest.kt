package it.uvd.app.ui.download

import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.test.*
import androidx.compose.ui.text.AnnotatedString
import it.uvd.app.App
import it.uvd.app.core.AudioFormat
import it.uvd.app.core.FormatKind
import it.uvd.app.core.PlaylistEntry
import it.uvd.app.core.PlaylistInfo
import it.uvd.app.core.UserError
import it.uvd.app.core.heightSelector
import it.uvd.app.core.BEST_SELECTOR
import it.uvd.app.db.AppDatabase
import it.uvd.app.db.AppSettings
import it.uvd.app.db.openAppDb
import it.uvd.app.engine.EngineException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class OptionsStateTest {
    private val dir = Files.createTempDirectory("uvd-opt").toFile()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val db: AppDatabase = openAppDb(File(dir, "t.db").absolutePath)
    private val engine = FakeEngine()

    @AfterTest fun tearDown() { runBlocking { scope.coroutineContext[Job]!!.cancelAndJoin() }; db.close(); dir.deleteRecursively() }

    private fun state() = DownloadState(scope, engine, db.history(), AppSettings(db.settings()), FakeHost()).also { runBlocking { it.loaded.join() } }

    private fun until(what: String = "condition", cond: () -> Boolean) {
        val end = System.currentTimeMillis() + 5000
        while (!cond()) { check(System.currentTimeMillis() < end) { "timeout: $what" }; Thread.sleep(10) }
    }

    private fun DownloadState.analyzed(): DownloadState {
        engine.meta = META.copy(subtitleLangs = listOf("en", "it"))
        setLink("https://example.com/v"); analyze(); until("analysis") { analysis.value is Analysis.Ready }; return this
    }

    private fun entries(vararg urls: String) = urls.mapIndexed { i, u -> PlaylistEntry(u, "id$i", "Video $i", 60L + i) }

    private fun DownloadState.playlist(vararg urls: String): DownloadState {
        engine.analyzeError = EngineException(UserError("È una playlist", ""), PlaylistInfo("Mix", "https://example.com/pl", entries(*urls), null, "Youtube"))
        setLink("https://example.com/pl"); analyze(); until("playlist") { analysis.value is Analysis.Playlist }; return this
    }

    @Test fun optionsAreRememberedBetweenRuns() {
        val a = state()
        a.setEmbedInfo(false); a.setAudioFormat(AudioFormat.FLAC); a.setLimit(5); a.setSubPref("it"); a.setClipboardEnabled(true)
        val settings = AppSettings(db.settings())
        until("saved") { runBlocking { settings.optClipboard() && settings.optLimitMBps() == 5 && settings.optSubLang() == "it" && settings.optAudioFormat() == "flac" && settings.optEmbedInfo() == false } }
        val b = state()
        until("loaded") { b.clipboardEnabled.value }
        until("options") { b.options.value.limitMBps == 5 }
        assertEquals(false, b.options.value.embedInfo); assertEquals(AudioFormat.FLAC, b.options.value.audioFormat); assertEquals("it", b.subPref.value)
    }

    @Test fun defaultsAreCoverOnAndEverythingElseOff() {
        val s = state(); Thread.sleep(200)
        assertEquals(true, s.options.value.embedInfo); assertEquals(AudioFormat.MP3, s.options.value.audioFormat)
        assertNull(s.options.value.limitMBps); assertNull(s.subPref.value); assertEquals(false, s.clipboardEnabled.value)
    }

    @Test fun downloadCarriesTheChosenOptions() {
        val s = state().analyzed()
        s.setSubPref("fr") // not offered: falls back to Italian
        s.setLimit(2); s.sectionFrom.value = "0:10"; s.sectionTo.value = "0:20"
        s.downloadSelected()
        until("request") { engine.requests.size == 1 }
        val r = engine.requests.single()
        assertEquals("it", r.options.subLang); assertEquals(10L, r.options.startSec); assertEquals(20L, r.options.endSec)
        assertEquals(2, r.options.limitMBps); assertEquals(true, r.options.embedInfo); assertEquals("mp4", r.sourceExt)
    }

    @Test fun audioEntryUsesTheChosenFormat() {
        val s = state().analyzed()
        s.selectedFormat.value = "bestaudio/best"; s.setAudioFormat(AudioFormat.M4A)
        s.downloadSelected(); until { engine.requests.size == 1 }
        assertEquals(FormatKind.AUDIO_EXTRACT, engine.requests.single().kind)
        assertEquals(AudioFormat.M4A, engine.requests.single().options.audioFormat)
    }

    @Test fun wrongTimeRangeStartsNothing() {
        val s = state().analyzed()
        for ((from, to) in listOf("5:00" to "1:00", "x" to "", "0:10" to "20:00", "13:00" to "")) { // the clip lasts 12:34
            s.sectionFrom.value = from; s.sectionTo.value = to
            assertTrue(s.sectionCheck().error != null, "$from-$to")
            s.downloadSelected()
        }
        Thread.sleep(300)
        assertTrue(s.items.value.isEmpty() && engine.requests.isEmpty())
        s.sectionFrom.value = "0:10"; s.sectionTo.value = "12:34"
        assertNull(s.sectionCheck().error)
    }

    @Test fun newAnalysisClearsTheTimeRange() {
        val s = state().analyzed(); s.sectionFrom.value = "0:10"
        s.analyze(); until { s.analysis.value is Analysis.Ready && s.sectionFrom.value.isEmpty() }
    }

    @Test fun playlistIsListedAndSelectedEntriesEachBecomeAnItem() {
        val s = state().playlist("https://example.com/a", "https://example.com/b", "https://example.com/c")
        assertIs<Analysis.Playlist>(s.analysis.value)
        s.selectAllPlaylist(); assertEquals(setOf(0, 1, 2), s.playlistSelected.value)
        s.selectNonePlaylist(); assertTrue(s.playlistSelected.value.isEmpty())
        s.togglePlaylistEntry(0); s.togglePlaylistEntry(2)
        s.playlistQuality.value = PLAYLIST_QUALITIES.first { it.height == 720 }
        s.downloadPlaylist()
        until("two requests") { engine.requests.size == 2 }
        val r = engine.requests.sortedBy { it.id }
        assertEquals(listOf("https://example.com/a", "https://example.com/c"), r.map { it.url })
        assertEquals(listOf("id0", "id2"), r.map { it.videoId })
        assertTrue(r.all { it.formatId == heightSelector(720) && it.kind == FormatKind.AUTO_BEST && it.options.subLang == null })
        assertNull(s.playlistNote.value)
    }

    @Test fun playlistBestAndAudioPresets() {
        val s = state().playlist("https://example.com/a", "https://example.com/b")
        s.selectAllPlaylist(); s.setAudioFormat(AudioFormat.OPUS)
        s.playlistQuality.value = PLAYLIST_QUALITIES.first { it.audio }
        s.downloadPlaylist(); until { engine.requests.size == 2 }
        assertTrue(engine.requests.all { it.kind == FormatKind.AUDIO_EXTRACT && it.options.audioFormat == AudioFormat.OPUS })
        s.playlistQuality.value = PLAYLIST_QUALITIES[0]; s.selectNonePlaylist(); s.togglePlaylistEntry(0); s.downloadPlaylist()
        until { s.items.value.size == 3 }
        assertEquals(BEST_SELECTOR, s.items.value.last().item.formatId)
    }

    @Test fun everyPlaylistEntryIsCheckedAndUnsafeOnesAreLeftOut() {
        val s = state().playlist("https://example.com/a", "https://example.com/setup.exe", "http://example.com/c")
        s.selectAllPlaylist(); s.downloadPlaylist()
        until { engine.requests.size == 2 }
        assertEquals(listOf("https://example.com/a", "http://example.com/c"), engine.requests.sortedBy { it.id }.map { it.url }) // http only warns
        assertTrue(s.playlistNote.value!!.startsWith("1 video"))
    }

    @Test fun playlistDownloadNeedsASelection() {
        val s = state().playlist("https://example.com/a")
        s.downloadPlaylist(); Thread.sleep(200)
        assertTrue(s.items.value.isEmpty())
    }

    @Test fun emptyPlaylistIsAnError() {
        engine.analyzeError = EngineException(UserError("È una playlist", ""), PlaylistInfo("Vuota", "u", emptyList(), null, null))
        val s = state(); s.setLink("https://example.com/pl"); s.analyze()
        until { s.analysis.value is Analysis.Error }
    }

    @Test fun copiedLinkIsPastedOnlyWhenEnabledValidAndNeverAnalysed() {
        val s = state()
        s.checkClipboard("https://example.com/new"); assertEquals("", s.link.value) // disabled
        s.setClipboardEnabled(true)
        s.checkClipboard("hello there"); s.checkClipboard("not a link"); s.checkClipboard(null); assertEquals("", s.link.value)
        s.checkClipboard(" https://example.com/new "); assertEquals("https://example.com/new", s.link.value)
        s.setLink(""); s.checkClipboard("https://example.com/new"); assertEquals("", s.link.value) // same link is not pasted twice
        s.checkClipboard("https://example.com/other"); assertEquals("https://example.com/other", s.link.value)
        assertEquals(Analysis.Idle, s.analysis.value)
        assertTrue(engine.requests.isEmpty())
    }

    @Test fun copiedLinkOverAResultAsksFirst() {
        val s = state().analyzed(); s.setClipboardEnabled(true)
        s.checkClipboard("https://example.com/other")
        assertEquals("https://example.com/v", s.link.value); assertEquals("https://example.com/other", s.clipboardOffer.value)
        s.declineClipboardOffer() // "No": the result stays, the same link is not offered again
        assertNull(s.clipboardOffer.value); assertIs<Analysis.Ready>(s.analysis.value)
        s.checkClipboard("https://example.com/other"); assertNull(s.clipboardOffer.value)
        s.checkClipboard("https://example.com/third"); s.acceptClipboardOffer() // "Sì": replaces, never analyses
        assertEquals("https://example.com/third", s.link.value); assertEquals(Analysis.Idle, s.analysis.value)
    }

    @Test fun clipboardOfferRowAnswersYes() = runComposeUiTest {
        val s = state().analyzed(); s.setClipboardEnabled(true)
        setContent { App(dark = false, download = s) }
        s.checkClipboard("https://example.com/other")
        waitUntil(timeoutMillis = 5000) { onAllNodesWithTag("clipboard-offer").fetchSemanticsNodes().isNotEmpty() }
        onNodeWithTag("clipboard-yes").performClick()
        waitUntil(timeoutMillis = 5000) { s.link.value == "https://example.com/other" && s.analysis.value == Analysis.Idle }
        onNodeWithTag("clipboard-offer").assertDoesNotExist()
    }

    @Test fun clipboardTickIsVisibleBeforeAnyAnalysisAndPastesOnFocus() = runComposeUiTest {
        val s = state()
        setContent {
            val cb = LocalClipboardManager.current
            remember { cb.setText(AnnotatedString("https://example.com/watch?v=1")) }
            App(dark = false, download = s)
        }
        onNodeWithTag("opt-clipboard").assertExists(); onNodeWithText("Incolla da solo i link copiati").assertExists()
        onNodeWithTag("opt-clipboard").performClick()
        assertTrue(s.clipboardEnabled.value)
        s.checkClipboard("https://example.com/watch?v=1")
        waitUntil(timeoutMillis = 5000) { s.link.value == "https://example.com/watch?v=1" }
        assertEquals(Analysis.Idle, s.analysis.value)
    }

    @Test fun qualityDropDownPicksAnotherFormat() = runComposeUiTest {
        val s = state().analyzed()
        setContent { App(dark = false, download = s) }
        assertEquals("22", s.selectedFormat.value)
        onNodeWithTag("select-Qualità").performClick()
        onNodeWithText("Solo Audio").performClick()
        waitUntil(timeoutMillis = 5000) { s.selectedFormat.value == "bestaudio/best" }
    }

    @Test fun optionsBoxIsCollapsedThenChangesAreApplied() = runComposeUiTest {
        val s = state().analyzed()
        setContent { App(dark = false, download = s) }
        onNodeWithTag("options").assertExists(); onNodeWithTag("select-Limita la velocità").assertDoesNotExist()
        onNodeWithText("Opzioni").performClick()
        onNodeWithText("Nessun limite").assertExists() // closed, it shows the default
        onNodeWithTag("select-Limita la velocità").performClick(); onNodeWithText("5 MB/s").performClick(); onNodeWithTag("sub-it").performClick(); onNodeWithTag("opt-embed").performClick()
        waitUntil(timeoutMillis = 5000) { s.options.value.limitMBps == 5 && s.subPref.value == "it" && !s.options.value.embedInfo }
        onNodeWithTag("select-Limita la velocità").performClick(); onNodeWithText("Nessun limite", useUnmergedTree = true).performClick(); waitUntil(timeoutMillis = 5000) { s.options.value.limitMBps == null }
        onNodeWithTag("audio-format").assertDoesNotExist()
        s.selectedFormat.value = "bestaudio/best"
        waitUntil(timeoutMillis = 5000) { onAllNodesWithTag("audio-format").fetchSemanticsNodes().isNotEmpty() }
        onNodeWithTag("audio-flac").performClick(); waitUntil(timeoutMillis = 5000) { s.options.value.audioFormat == AudioFormat.FLAC }
        s.sectionFrom.value = "zzz"
        waitUntil(timeoutMillis = 5000) { onAllNodesWithTag("section-error").fetchSemanticsNodes().isNotEmpty() }
        onNodeWithTag("download-button").assertIsNotEnabled()
    }

    @Test fun playlistPanelListsEntriesAndEnqueuesTheTickedOnes() = runComposeUiTest {
        val s = state().playlist("https://example.com/a", "https://example.com/b")
        setContent { App(dark = false, download = s) }
        onNodeWithTag("playlist-download").assertIsNotEnabled()
        onNodeWithTag("pl-all").performClick()
        onNodeWithTag("playlist-download").assertIsEnabled()
        onNodeWithTag("pl-none").performClick(); onNodeWithTag("pl-1").performClick()
        waitUntil(timeoutMillis = 5000) { s.playlistSelected.value == setOf(1) }
        onNodeWithTag("playlist-download").performClick()
        waitUntil(timeoutMillis = 5000) { engine.requests.size == 1 }
        assertEquals("https://example.com/b", engine.requests.single().url)
    }

    @Test fun tickDoesNotSurviveANewResult() {
        engine.meta = META.copy(extractor = "generic") // unknown site: needs the tick
        val s = state(); s.setLink("https://example.com/v")
        engine.gate = kotlinx.coroutines.CompletableDeferred()
        s.analyze(); until("running") { s.analysis.value == Analysis.Running }
        s.confirmed.value = true // a tick given while the answer is on its way (e.g. for the previous report)
        engine.gate!!.complete(Unit)
        until("ready") { s.analysis.value is Analysis.Ready }
        assertEquals(false, s.confirmed.value)
        s.downloadSelected(); Thread.sleep(200)
        assertTrue(s.items.value.isEmpty())
    }

    private fun mixedPlaylist(): DownloadState {
        engine.analyzeError = EngineException(UserError("È una playlist", ""), PlaylistInfo("Mix", "https://example.com/pl", listOf(
            PlaylistEntry("https://example.com/a", "a", "A", 60, "Youtube"),
            PlaylistEntry("https://example.com/b", "b", "B", 60, "Generic"), // its own check needs a tick
            PlaylistEntry("https://example.com/c.exe", "c", "C", 60, "Youtube"),
        ), null, "Youtube"))
        val s = state(); s.setLink("https://example.com/pl"); s.analyze(); until("playlist") { s.analysis.value is Analysis.Playlist }
        return s
    }

    @Test fun playlistEntryNeedingAReviewIsNotSelectedAndNotCoveredByThePlaylistTick() {
        val s = mixedPlaylist()
        assertEquals(EntryVerdict.Review, entryVerdict((s.analysis.value as Analysis.Playlist).playlist.entries[1]))
        s.selectAllPlaylist(); assertEquals(setOf(0, 2), s.playlistSelected.value) // "da controllare" stays unticked; the blocked one is skipped at download
        s.confirmed.value = true; s.downloadPlaylist()
        until("one request") { engine.requests.size == 1 }
        assertEquals("https://example.com/a", engine.requests.single().url)
        assertTrue(s.playlistNote.value!!.startsWith("1 video"))
        s.selectNonePlaylist(); s.togglePlaylistEntry(1); s.downloadPlaylist() // ticked by hand: now it goes
        until("b queued") { engine.requests.any { it.url == "https://example.com/b" } }
    }

    @Test fun playlistPagesLoadFiftyAtATime() {
        fun page(from: Int) = (from until from + 50).map { PlaylistEntry("https://example.com/v$it", "v$it", "V$it", 10, "Youtube") }
        engine.analyzeError = EngineException(UserError("È una playlist", ""), PlaylistInfo("Big", "https://example.com/pl", page(1), 120, "Youtube"))
        engine.pages = { start -> if (start > 100) page(start).take(20) else page(start) }
        val s = state(); s.setLink("https://example.com/pl"); s.analyze(); until("playlist") { s.analysis.value is Analysis.Playlist }
        fun size() = (s.analysis.value as Analysis.Playlist).playlist.entries.size
        s.loadMorePlaylist(); until("page 2") { size() == 100 }
        s.loadMorePlaylist(); until("page 3") { size() == 120 }
        assertEquals(listOf(51, 101), engine.pageStarts.toList())
        assertEquals(false, (s.analysis.value as Analysis.Playlist).playlist.hasMore)
    }

    @Test fun playlistShowsMoreButtonOnlyWhenThereIsMore() = runComposeUiTest {
        engine.analyzeError = EngineException(UserError("È una playlist", ""), PlaylistInfo("Big", "https://example.com/pl",
            (1..50).map { PlaylistEntry("https://example.com/v$it", "v$it", "V$it", 10, "Youtube") }, 80, "Youtube"))
        val s = state(); s.setLink("https://example.com/pl"); s.analyze(); until("playlist") { s.analysis.value is Analysis.Playlist }
        setContent { App(dark = false, download = s) }
        onNodeWithTag("pl-more").assertExists()
    }
}

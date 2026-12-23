package it.uvd.app.ui.history

import androidx.compose.foundation.layout.size
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.dp
import it.uvd.app.App
import it.uvd.app.db.AppDatabase
import it.uvd.app.db.HistoryEntry
import it.uvd.app.db.openAppDb
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

private class FakeOpener(val existing: Set<String> = emptySet()) : FileOpener {
    val opened = mutableListOf<String>()
    override fun exists(path: String) = path in existing
    override fun open(path: String) = opened.add(path)
    override fun showInFolder(path: String) = false
}

@OptIn(ExperimentalTestApi::class)
class HistoryScreenTest {
    private val dir = Files.createTempDirectory("uvd-hist").toFile()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private lateinit var db: AppDatabase

    @AfterTest fun tearDown() { runBlocking { scope.coroutineContext[kotlinx.coroutines.Job]?.cancelAndJoin() }; db.close(); dir.deleteRecursively() }

    private fun entry(title: String, status: String = "completed", platform: String = "YouTube", t: Long, path: String? = null, fmt: String? = "22") =
        HistoryEntry(title = title, url = "https://x/$title", platform = platform, formatId = fmt, filePath = path, fileSize = 1_000_000, status = status, createdAt = t)

    private fun setup(rows: List<HistoryEntry>, opener: FileOpener = FakeOpener(), retried: MutableList<HistoryEntry> = mutableListOf()): HistoryState {
        db = openAppDb(File(dir, "t.db").absolutePath)
        runBlocking { db.history().insertAll(rows) }
        return HistoryState(db.history(), scope, opener, { retried += it }, debounceMs = 0)
    }

    private fun ComposeUiTest.show(state: HistoryState) = setContent { App(dark = false, history = state) }
        .also { onNodeWithTag("tab-History").performClick() }

    private fun ComposeUiTest.waitText(t: String) = waitUntil(timeoutMillis = 5000) { onAllNodesWithText(t, substring = true).fetchSemanticsNodes().isNotEmpty() }
    private fun ComposeUiTest.waitGone(t: String) = waitUntil(timeoutMillis = 5000) { onAllNodesWithText(t, substring = true).fetchSemanticsNodes().isEmpty() }

    @Test fun listAndSearch() = runComposeUiTest {
        show(setup(listOf(entry("Alpha video", t = 1), entry("Beta clip", platform = "Vimeo", t = 2))))
        waitText("Alpha video"); onNodeWithText("Beta clip").assertExists()
        onAllNodesWithText("Completato").assertCountEquals(2)
        onNode(hasContentDescription("Cerca per titolo o sito")).performTextInput("vimeo")
        waitGone("Alpha video"); onNodeWithText("Beta clip").assertExists()
        onNode(hasContentDescription("Cerca per titolo o sito")).performTextInput("zzz")
        waitText("Nessun risultato per «vimeozzz»")
    }

    @Test fun emptyState() = runComposeUiTest {
        show(setup(emptyList())); waitText("Nessun download ancora. Incolla un link nella scheda Scarica.")
    }

    @Test fun removeAsksThenDeletes() = runComposeUiTest {
        val s = setup(listOf(entry("Alpha video", t = 1), entry("Beta clip", t = 2)))
        show(s); waitText("Alpha video")
        onAllNodesWithText("Rimuovi")[1].performClick() // second row = Alpha (oldest last)
        onNodeWithText("Rimuovere questa voce dalla cronologia? Il file resta sul disco.").assertExists()
        onNodeWithText("Annulla").performClick()
        onNodeWithText("Alpha video").assertExists()
        onAllNodesWithText("Rimuovi")[1].performClick()
        onAllNodesWithText("Rimuovi").filter(hasAnyAncestor(hasTestTag("confirm"))).onFirst().performClick()
        waitGone("Alpha video"); onNodeWithText("Beta clip").assertExists()
    }

    @Test fun clearAll() = runComposeUiTest {
        show(setup(listOf(entry("Alpha video", t = 1))))
        waitText("Alpha video")
        onNodeWithText("Svuota").performClick()
        onNodeWithText("Svuotare tutta la cronologia? I file restano sul disco.").assertExists()
        onAllNodesWithText("Svuota").filter(hasAnyAncestor(hasTestTag("confirm"))).onFirst().performClick()
        waitText("Nessun download ancora")
    }

    @Test fun retryOnlyOnFailedAndPassesFormat() = runComposeUiTest {
        val retried = mutableListOf<HistoryEntry>()
        show(setup(listOf(entry("Good", t = 1), entry("Bad", "failed", t = 2, fmt = "137")), retried = retried))
        waitText("Bad")
        onAllNodesWithText("Riprova").assertCountEquals(1)
        onNodeWithText("Riprova").performClick()
        assertEquals(listOf("137"), retried.map { it.formatId }); assertEquals("download", retried.single().kind)
    }

    @Test fun missingFileShowsInlineMessage() = runComposeUiTest {
        val ok = File(dir, "a.mp4").apply { writeText("x") }.absolutePath
        val opener = FakeOpener(existing = setOf(ok))
        show(setup(listOf(entry("Present", t = 2, path = ok), entry("Gone", t = 1, path = "/nope.mp4")), opener))
        waitText("Gone")
        onAllNodesWithText("Apri")[1].performClick()
        onNodeWithText(MSG_MISSING).assertExists()
        onAllNodesWithText("Apri")[0].performClick()
        assertEquals(listOf(ok), opener.opened)
    }

    @Test fun narrowShowsCards() = runComposeUiTest {
        val s = setup(listOf(entry("Alpha video", t = 1)))
        setContent { androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.size(androidx.compose.ui.unit.DpSize(360.dp, 780.dp))) { App(dark = false, history = s) } }
        onNodeWithTag("tab-History").performClick(); waitText("Alpha video")
        onNode(hasContentDescription("Rimuovi")).assertExists()
    }

    @Test fun failedRowShowsWhyItFailed() = runComposeUiTest {
        show(setup(listOf(entry("Bad", "failed", t = 1).copy(errorMessage = "Motivo del fallimento"))))
        waitText("Bad")
        onNodeWithText("Motivo del fallimento").assertExists()
    }

    @Test fun failedRowNeverPointsToAMissingDetailsButton() = runComposeUiTest {
        val stored = it.uvd.app.core.translateError("something unknown").message
        show(setup(listOf(entry("Bad", "failed", t = 1).copy(errorMessage = stored))))
        waitText("Bad")
        onNodeWithText("Qualcosa è andato storto. Riprova.").assertExists()
    }
}

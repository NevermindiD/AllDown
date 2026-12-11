package it.uvd.app.ui.convert

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import it.uvd.app.ui.AppMenu
import kotlin.test.assertEquals
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.Density
import it.uvd.app.App
import it.uvd.app.db.AppSettings
import it.uvd.app.db.HistoryEntry
import it.uvd.app.db.openAppDb
import it.uvd.app.engine.ConvertEvent
import it.uvd.app.ui.GUIDE_CONVERT
import it.uvd.app.ui.GUIDE_DOWNLOAD
import it.uvd.app.ui.ShotTest
import it.uvd.app.ui.Tab
import it.uvd.app.ui.history.FileOpener
import it.uvd.app.ui.history.HistoryState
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
import kotlin.test.assertTrue

private object NoOpener : FileOpener {
    override fun exists(path: String) = false
    override fun open(path: String) = false
    override fun showInFolder(path: String) = false
}

/** Keyboard, names, sizes and progress semantics (task 12.6). */
@OptIn(ExperimentalTestApi::class)
class A11yTest {
    private val dir = Files.createTempDirectory("uvd-a11y").toFile()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val db = openAppDb(File(dir, "t.db").absolutePath)

    @AfterTest fun tearDown() { runBlocking { scope.coroutineContext[Job]?.cancelAndJoin() }; db.close(); dir.deleteRecursively() }

    private fun history(): HistoryState {
        val t = 1_772_928_000_000L
        runBlocking {
            db.history().insertAll(listOf("completed", "failed", "cancelled", "interrupted", "blocked").mapIndexed { i, st ->
                HistoryEntry(title = "Video $st", url = "https://x/$i", platform = "YouTube", formatId = "22", fileSize = 1_000_000, status = st, createdAt = t - i)
            })
        }
        return HistoryState(db.history(), scope, NoOpener, {}, debounceMs = 0)
    }

    private fun convert(): ConvertState {
        val src = File(dir, "a.mp4").apply { writeText("video") }.absolutePath
        val conv = FakeConverter()
        val s = ConvertState(scope, conv, db.history(), AppSettings(db.settings()), FakeConvertHost(), NoOpener)
        fun until(c: () -> Boolean) { val end = System.currentTimeMillis() + 5000; while (!c() && System.currentTimeMillis() < end) Thread.sleep(10) }
        s.setFile(src); until { s.probe.value is Probe.Ready }
        s.setMode(ConvMode.Audio); s.convert(); until { conv.channels.containsKey(1) }
        conv.send(1, ConvertEvent.Progress(40.0)); until { s.items.value.firstOrNull()?.percent == 40.0 }
        return s
    }

    private fun ComposeUiTest.press(key: Key, ctrl: Boolean = false) =
        onRoot().performKeyInput { if (ctrl) keyDown(Key.CtrlLeft); pressKey(key); if (ctrl) keyUp(Key.CtrlLeft) }

    @Test fun ctrlNumbersSwitchTabsAndCtrlLFocusesLink() = runComposeUiTest {
        val dl = ShotTest().sampleDownloadState()
        setContent { App(dark = false, download = dl) }
        waitForIdle()
        press(ctrl = true, key = Key.Two); onNodeWithText(GUIDE_CONVERT).assertExists()
        press(ctrl = true, key = Key.Three); onNodeWithText("Nessun download", substring = true).assertExists()
        press(ctrl = true, key = Key.L)
        waitForIdle()
        onNode(hasContentDescription("Link del video")).assertIsFocused()
        press(ctrl = true, key = Key.One); onNodeWithText(GUIDE_DOWNLOAD).assertDoesNotExist() // real state, not the empty guide
    }

    @Test fun escClosesConfirmation() = runComposeUiTest {
        val h = history()
        setContent { App(dark = false, history = h) }
        onNodeWithTag("tab-History").performClick()
        waitUntil(timeoutMillis = 5000) { onAllNodesWithText("Svuota").fetchSemanticsNodes().isNotEmpty() }
        onNodeWithText("Svuota").performClick()
        onNodeWithTag("confirm").assertExists()
        press(Key.Escape)
        onNodeWithTag("confirm").assertDoesNotExist()
    }

    @Test fun spaceAndEnterActivateAButton() = runComposeUiTest {
        val h = history()
        setContent { App(dark = false, history = h) }
        onNodeWithTag("tab-History").performClick()
        waitUntil(timeoutMillis = 5000) { onAllNodesWithText("Svuota").fetchSemanticsNodes().isNotEmpty() }
        onNodeWithText("Svuota").requestFocus()
        onNodeWithText("Svuota").performKeyInput { pressKey(Key.Spacebar) }
        onNodeWithTag("confirm").assertExists()
    }

    /** Every clickable node must have a name (TalkBack) and be at least [min] px high. */
    private fun ComposeUiTest.checkClickables(where: String, min: Int, minNodes: Int = 3) {
        val nodes = onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.OnClick)).fetchSemanticsNodes()
        assertTrue(nodes.size > minNodes, "$where: only ${nodes.size} clickable nodes")
        for (n in nodes) {
            val c = n.config
            val name = c.getOrNull(SemanticsProperties.ContentDescription)?.joinToString("").orEmpty() +
                c.getOrNull(SemanticsProperties.Text)?.joinToString("").orEmpty() + c.getOrNull(SemanticsProperties.EditableText)?.text.orEmpty()
            assertTrue(name.isNotBlank(), "$where: clickable node without a name at ${n.boundsInRoot}")
            assertTrue(n.size.height >= min, "$where: '$name' is ${n.size.height}px high, need $min")
        }
    }

    // [phone] squeezes the window to 400x800 dp (phone layout, with the "⋮" menu); density is 1, so px == dp.
    private fun sweep(touch: Boolean, phone: Boolean = false) = runComposeUiTest {
        val dl = ShotTest().sampleDownloadState(); val h = history(); val cv = convert()
        setContent {
            Box(if (phone) Modifier.size(400.dp, 800.dp) else Modifier.fillMaxSize()) {
                App(dark = false, history = h, download = dl, convert = cv, touch = touch, menu = if (phone) AppMenu({ "Versione di prova" }, {}) else null)
            }
        }
        val min = if (touch) 48 else 32
        for (tab in Tab.entries) {
            onNodeWithTag("tab-${tab.name}").performClick(); waitForIdle()
            checkClickables(tab.name, min)
        }
        if (phone) {
            onNodeWithContentDescription("Altre opzioni").performClick(); waitForIdle()
            checkClickables("menu", min, minNodes = 2)
            onNodeWithText("Informazioni").performClick(); waitForIdle()
            checkClickables("informazioni", min, minNodes = 0)
        }
    }

    @Test fun phoneMenuUpdatesTheEngineAndShowsVersionAndLicences() = runComposeUiTest {
        var updated = 0
        setContent { Box(Modifier.size(400.dp, 800.dp)) { App(dark = false, touch = true, menu = AppMenu({ "Versione di prova" }, { updated++ })) } }
        onNodeWithContentDescription("Altre opzioni").performClick()
        onNodeWithText("Informazioni").performClick()
        waitUntil(timeoutMillis = 5000) { onAllNodesWithText("Versione di prova").fetchSemanticsNodes().isNotEmpty() }
        onNodeWithText("yt-dlp - Unlicense", substring = true).assertExists()
        onNodeWithText("Chiudi").performClick()
        onNodeWithTag("app-menu").assertDoesNotExist()
        onNodeWithContentDescription("Altre opzioni").performClick()
        onNodeWithText("Aggiorna motore di download").performClick()
        onNodeWithTag("app-menu").assertDoesNotExist()
        assertEquals(1, updated)
    }

    @Test fun everyClickableHasANameAndDesktopSize() = sweep(touch = false)
    @Test fun everyClickableHasANameAndTouchSize() = sweep(touch = true)

    @Test fun progressBarsExposeLabelAndFraction() = runComposeUiTest {
        val dl = ShotTest().sampleDownloadState(); val cv = convert()
        setContent { App(dark = false, download = dl, convert = cv) }
        onNode(hasContentDescription("Scaricamento 42%")).assert(
            SemanticsMatcher.expectValue(SemanticsProperties.ProgressBarRangeInfo, ProgressBarRangeInfo(0.42f, 0f..1f)),
        )
        onNodeWithTag("tab-Convert").performClick()
        onNode(hasContentDescription("Conversione 40%")).assertExists()
    }

    @Test fun scaricaSurvivesFontScale200() = runComposeUiTest {
        val dl = ShotTest().sampleDownloadState()
        setContent { CompositionLocalProvider(LocalDensity provides Density(1f, fontScale = 2f)) { App(dark = false, download = dl) } }
        waitForIdle()
        onNodeWithText("Analizza").assertExists(); onNodeWithText("Incolla").assertExists()
    }
}

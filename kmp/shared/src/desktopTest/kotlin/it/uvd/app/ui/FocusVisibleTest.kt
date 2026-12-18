package it.uvd.app.ui

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.runComposeUiTest
import it.uvd.app.App
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class FocusVisibleTest {
    @Test fun ringOnlyAfterKeyboardNavigation() = runComposeUiTest {
        setContent { App(dark = false) }
        onNodeWithText("Convertitore").performClick()
        waitForIdle(); assertFalse(FocusVisible.keyboard) // a click never shows the ring
        onRoot().performKeyInput { pressKey(Key.Tab) }
        waitForIdle(); assertTrue(FocusVisible.keyboard)
        onNodeWithText("Cronologia").performClick()
        waitForIdle(); assertFalse(FocusVisible.keyboard)
    }
}

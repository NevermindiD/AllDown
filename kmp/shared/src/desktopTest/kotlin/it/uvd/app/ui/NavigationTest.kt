package it.uvd.app.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import it.uvd.app.App
import kotlin.test.Test

@OptIn(ExperimentalTestApi::class)
class NavigationTest {
    @Test
    fun tabsSwitchAndShowEmptyStates() = runComposeUiTest {
        setContent { App(dark = false) }
        onNodeWithText(GUIDE_DOWNLOAD).assertExists()
        for ((tab, text) in listOf(Tab.Convert to GUIDE_CONVERT, Tab.History to GUIDE_HISTORY, Tab.Download to GUIDE_DOWNLOAD)) {
            onNodeWithTag("tab-${tab.name}").performClick()
            onNodeWithText(text).assertExists()
        }
    }
}

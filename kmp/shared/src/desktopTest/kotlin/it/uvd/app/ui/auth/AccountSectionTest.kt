package it.uvd.app.ui.auth

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import it.uvd.app.auth.AuthChoice
import it.uvd.app.auth.Browser
import it.uvd.app.auth.Os
import it.uvd.app.ui.UvdTheme
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class AccountSectionTest {
    @Test
    fun expandChooseAndWarn() = runComposeUiTest {
        var choice by mutableStateOf<AuthChoice>(AuthChoice.FromBrowser(Browser.Firefox))
        val seen = mutableListOf<AuthChoice>()
        var picks = 0
        setContent {
            UvdTheme(dark = false) {
                AccountSection(choice, Browser.Firefox, Os.Windows, { seen += it; choice = it }, { picks++ })
            }
        }
        onNodeWithText("Accesso con account · Browser: Firefox, rilevato").performClick()
        onNodeWithText("Serve solo per video privati", substring = true).assertExists()
        onNodeWithText("Con questo browser Windows", substring = true).assertDoesNotExist()
        onNodeWithContentDescription("Browser: Firefox").performClick()
        onNodeWithContentDescription("Edge").performClick()
        assertEquals(listOf<AuthChoice>(AuthChoice.FromBrowser(Browser.Edge)), seen)
        onNodeWithText("Con questo browser Windows", substring = true).assertExists()
        onNodeWithText("Usa un file cookies.txt…").performClick()
        assertEquals(1, picks)
        choice = AuthChoice.CookiesFile("C:\\tmp\\cookies.txt")
        onNodeWithText("cookies.txt", substring = false).assertExists()
        onNodeWithText("Rimuovi").performClick()
        assertEquals(AuthChoice.None, seen.last())
        choice = AuthChoice.CookiesFile("/data/site-login.txt")
        onNodeWithText("Accesso fatto nell'app").assertExists()
        onNodeWithText("Fatto: i download usano l'accesso", substring = true).assertExists()
    }
}

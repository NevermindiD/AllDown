package it.uvd.app.auth

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class AuthTest {
    private fun det(b: Browser?) = DefaultBrowserDetector { b }

    @Test fun savedCookieFileWins() =
        assertEquals(AuthChoice.CookiesFile("/a/c.txt"), initialAuthChoice("firefox", "/a/c.txt", det(Browser.Edge)))

    @Test fun savedBrowserWinsOverDetected() =
        assertEquals(AuthChoice.FromBrowser(Browser.Firefox), initialAuthChoice("firefox", null, det(Browser.Edge)))

    @Test fun savedNoneStaysNone() = assertEquals(AuthChoice.None, initialAuthChoice(BROWSER_NONE, null, det(Browser.Edge)))

    @Test fun detectedUsedWhenNothingSaved() =
        assertEquals(AuthChoice.FromBrowser(Browser.Edge), initialAuthChoice(null, " ", det(Browser.Edge)))

    @Test fun noneWhenNothingAtAll() = assertEquals(AuthChoice.None, initialAuthChoice("bogus", null, det(null)))

    @Test fun settingsRoundTrip() {
        for (c in listOf(AuthChoice.None, AuthChoice.FromBrowser(Browser.Brave), AuthChoice.CookiesFile("/x"))) {
            val (b, f) = c.toSettings()
            assertEquals(c, initialAuthChoice(b, f, det(Browser.Edge)))
        }
    }

    @Test fun knownIssues() {
        for (b in Browser.entries.filter { it != Browser.Firefox && it != Browser.Safari }) assertNotNull(knownIssue(b, Os.Windows), b.name)
        assertNull(knownIssue(Browser.Firefox, Os.Windows))
        assertNull(knownIssue(Browser.Chrome, Os.Linux))
        assertNotNull(knownIssue(Browser.Safari, Os.MacOs))
    }
}

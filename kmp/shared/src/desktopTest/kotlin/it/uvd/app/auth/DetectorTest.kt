package it.uvd.app.auth

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DetectorTest {
    @Test fun progIds() {
        val t = mapOf(
            "ChromeHTML" to Browser.Chrome, "MSEdgeHTM" to Browser.Edge, "FirefoxURL-308046B0AF4A39CB" to Browser.Firefox,
            "BraveHTML" to Browser.Brave, "OperaStable" to Browser.Opera, "OperaGXStable" to Browser.Opera,
            "VivaldiHTM.ABC" to Browser.Vivaldi, "ChromiumHTM" to Browser.Chromium,
        )
        for ((k, v) in t) assertEquals(v, browserFromProgId(k), k)
        assertNull(browserFromProgId("IE.HTTPS"))
        assertNull(browserFromProgId("AppXq0fevzme2pys62n3e0fbqa7peapykr8v"))
    }

    @Test fun desktopFiles() {
        val t = mapOf(
            "firefox.desktop\n" to Browser.Firefox, "firefox_firefox.desktop" to Browser.Firefox,
            "google-chrome.desktop" to Browser.Chrome, "chromium_chromium.desktop" to Browser.Chromium,
            "brave-browser.desktop" to Browser.Brave, "microsoft-edge.desktop" to Browser.Edge,
            "vivaldi-stable.desktop" to Browser.Vivaldi, "opera.desktop" to Browser.Opera,
        )
        for ((k, v) in t) assertEquals(v, browserFromDesktopFile(k), k)
        assertNull(browserFromDesktopFile("epiphany.desktop"))
    }

    @Test fun macReturnsNull() = assertNull(DesktopBrowserDetector("Mac OS X").detect())
}

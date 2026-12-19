package it.uvd.app.ui.history

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ShowInFolderTest {
    @Test fun windowsKeepsSelectSeparateFromAPathWithSpaces() {
        val p = """C:\Users\me\Videos\Universal Video Downloader\clip [abc].mp4"""
        assertEquals(listOf(listOf("explorer", "/select,", p)), showInFolderCommands("windows 11", p))
    }

    @Test fun linuxSelectsTheFileThenFallsBackToTheFolder() {
        val cmds = showInFolderCommands("linux", "/home/me/Video/clip uno.mp4")
        assertEquals("dbus-send", cmds[0][0])
        assertTrue("array:string:file:///home/me/Video/clip%20uno.mp4" in cmds[0])
        assertEquals(listOf("xdg-open", "/home/me/Video"), cmds[1])
    }
}

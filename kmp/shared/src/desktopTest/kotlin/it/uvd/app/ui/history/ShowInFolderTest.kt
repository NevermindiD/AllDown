package it.uvd.app.ui.history

import java.util.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ShowInFolderTest {
    @Test fun windowsSelectsThroughPowershellWithThePathOutsideTheScript() {
        val p = """C:\Users\me\Videos\AllDown\clip ♡ 'uno' 😀 & [abc].mp4"""
        val cmds = showInFolderCommands("windows 11", p)
        assertEquals(listOf("powershell", "-NoProfile", "-NonInteractive", "-EncodedCommand"), cmds[0].dropLast(1))
        val script = String(Base64.getDecoder().decode(cmds[0].last()), Charsets.UTF_16LE)
        assertTrue("""'/select,"' + ${'$'}env:UVD_SELECT + '"'""" in script)
        assertTrue(cmds[0].none { "clip" in it }) // the path goes in the environment, never in the command
        assertEquals(listOf("explorer", """C:\Users\me\Videos\AllDown"""), cmds[1])
    }

    @Test fun linuxSelectsTheFileThenFallsBackToTheFolder() {
        val cmds = showInFolderCommands("linux", "/home/me/Video/clip uno.mp4")
        assertEquals("dbus-send", cmds[0][0])
        assertTrue("array:string:file:///home/me/Video/clip%20uno.mp4" in cmds[0])
        assertEquals(listOf("xdg-open", "/home/me/Video"), cmds[1])
    }
}

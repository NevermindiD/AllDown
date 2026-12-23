package it.uvd.app.ui

import java.io.File
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class NativeFileDialogTest {
    @Test fun cancelledGivesEmpty() {
        assertEquals(emptyList(), dialogResult(null, emptyList()))
        assertEquals(emptyList(), zenityResult(1, ""))
    }

    @Test fun joinsDirectoryAndNames() =
        assertEquals(listOf(File("/v", "a.mp4").path, File("/v", "b.mkv").path), dialogResult("/v", listOf("a.mp4", "b.mkv")))

    @Test fun zenityPathsKeepEmojiSpacesAndNewlines() {
        assertEquals(listOf("/v 😀/a 🎉.mp4"), zenityResult(0, "/v 😀/a 🎉.mp4\n"))
        assertEquals(listOf("/v/a\nb.mp4", "/v/c|d.mp4"), zenityResult(0, "/v/a\nb.mp4\n//v/c|d.mp4\n"))
    }

    @Test fun zenityFailureIsNotACancel() { assertFailsWith<IOException> { zenityResult(255, "") } }

    @Test fun zenityOptionsFollowTheRequest() {
        val many = zenityCommand("t", multiple = true, extension = null)
        assertTrue("--multiple" in many)
        assertFalse(many.any { it.startsWith("--file-filter") })
        val one = zenityCommand("t", multiple = false, extension = "txt")
        assertFalse("--multiple" in one)
        assertTrue("--file-filter=*.txt | *.txt *.TXT" in one)
    }
}

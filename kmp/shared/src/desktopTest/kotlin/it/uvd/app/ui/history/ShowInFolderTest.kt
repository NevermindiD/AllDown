package it.uvd.app.ui.history

import kotlin.test.Test
import kotlin.test.assertEquals

class ShowInFolderTest {
    @Test fun windowsKeepsSelectSeparateFromAPathWithSpaces() {
        val p = """C:\Users\me\Videos\Universal Video Downloader\clip [abc].mp4"""
        assertEquals(listOf("explorer", "/select,", p), showInFolderCommand("windows 11", p))
    }
}

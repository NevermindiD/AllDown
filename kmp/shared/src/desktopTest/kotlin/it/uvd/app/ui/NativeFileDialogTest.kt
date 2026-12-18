package it.uvd.app.ui

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

class NativeFileDialogTest {
    @Test fun cancelledGivesEmpty() = assertEquals(emptyList(), dialogResult(null, emptyList()))

    @Test fun joinsDirectoryAndNames() =
        assertEquals(listOf(File("/v", "a.mp4").path, File("/v", "b.mkv").path), dialogResult("/v", listOf("a.mp4", "b.mkv")))
}

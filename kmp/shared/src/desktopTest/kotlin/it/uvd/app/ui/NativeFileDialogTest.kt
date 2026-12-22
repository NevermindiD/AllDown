package it.uvd.app.ui

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

class NativeFileDialogTest {
    @Test fun cancelledGivesEmpty() = assertEquals(emptyList(), dialogResult(null, emptyList()))

    @Test fun joinsDirectoryAndNames() =
        assertEquals(listOf(File("/v", "a.mp4").path, File("/v", "b.mkv").path), dialogResult("/v", listOf("a.mp4", "b.mkv")))

    // What GTK hands back: UTF-8 bytes, one per char.
    private fun mangle(s: String) = String(s.toByteArray(Charsets.UTF_8), Charsets.ISO_8859_1)

    @Test fun repairsEmojiMixedWithOtherText() {
        val good = "a😀 ♡ caffè 🎉.mp4"
        assertEquals(good, repairMangledUtf8(mangle("a😀 ") + "♡ caffè " + mangle("🎉") + ".mp4"))
    }

    @Test fun leavesNormalNamesAlone() {
        for (n in listOf("plain.mp4", "caffè ♡.mp4", "😀.mp4", "ð x.mp4")) assertEquals(n, repairMangledUtf8(n))
    }

    @Test fun repairsDirectoryAndNameOnlyWhenRepairedPathExists() {
        val dir = mangle("/v/😀")
        val name = mangle("🎉") + ".mp4"
        val real = File("/v/😀", "🎉.mp4").path
        assertEquals(listOf(real), dialogResult(dir, listOf(name)) { it == real })
        assertEquals(listOf(File(dir, name).path), dialogResult(dir, listOf(name)) { false })
        assertEquals(listOf(File(dir, name).path), dialogResult(dir, listOf(name)) { true })
    }
}

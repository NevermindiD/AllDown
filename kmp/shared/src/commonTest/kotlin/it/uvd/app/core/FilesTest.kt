package it.uvd.app.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FilesTest {
    @Test fun freePathSameWhenUnused() = assertEquals("/o/a.mp3", freePath("/o/a.mp3") { false })

    @Test fun freePathSkipsExistingNames() {
        val taken = setOf("/o/a.mp3", "/o/a (1).mp3")
        assertEquals("/o/a (2).mp3", freePath("/o/a.mp3") { it in taken })
        assertEquals("/o.d/a (1)", freePath("/o.d/a") { it == "/o.d/a" })
    }

    @Test fun existingMediaFoundByIdAndExtension() {
        val names = listOf("Il mio video è bello [abc123].mp4", "Il mio video è bello [abc123].mp3", "other [zzz].mp4")
        assertTrue(findExistingMedia(names, "abc123", "mp4")!!.endsWith("bello [abc123].mp4"))
        assertTrue(findExistingMedia(names, "abc123", ".MP3")!!.endsWith("[abc123].mp3"))
        assertNull(findExistingMedia(names, "abc123", "webm")); assertNull(findExistingMedia(names, "nope", "mp4"))
    }

    @Test fun temporaryFilesNeverCountAsExisting() {
        val tmp = listOf("T [abc].f137.mp4", "T [abc].mp4.part", "T [abc].mp4.ytdl", "T [abc].f140.m4a")
        assertNull(findExistingMedia(tmp, "abc", "mp4")); assertEquals("", nextNameSuffix(tmp, "abc"))
    }

    @Test fun idWithRegexCharactersMatchedLiterally() {
        assertTrue(findExistingMedia(listOf("T [a.b+c].mp4"), "a.b+c", "mp4") != null)
        assertNull(findExistingMedia(listOf("T [a.b+c].mp4"), "aXb+c", "mp4"))
    }

    @Test fun nextSuffixSkipsNumbersInUse() {
        assertEquals("", nextNameSuffix(emptyList(), "id1"))
        assertEquals(" (1)", nextNameSuffix(listOf("T [id1].mp4"), "id1"))
        assertEquals(" (3)", nextNameSuffix(listOf("T [id1].mp4", "T [id1] (1).mp4", "T [id1] (2).mp3"), "id1"))
    }

    @Test fun titleBudget() {
        assertEquals(200, titleBudget("/home/u/Video", windows = false))
        assertEquals(192, titleBudget("C:\\Video", windows = true))
        assertEquals(260 - 100 - 60, titleBudget("C".repeat(100), windows = true))
        assertEquals(32, titleBudget("C".repeat(250), windows = true))
    }

    @Test fun sanitizeFileName() {
        assertEquals("a_b_c_d", sanitizeFileName("a/b:c*d"))
        assertEquals("video", sanitizeFileName("  ... "))
        assertEquals("ciao", sanitizeFileName("ciao. "))
        assertEquals(5, sanitizeFileName("è".repeat(10), maxBytes = 10).length) // 2 bytes each
        assertEquals(2, sanitizeFileName("😀😀😀", maxBytes = 8).length / 2)    // 4 bytes each
    }

    @Test fun partialDownloadsOfACancelledVideo() {
        for (n in listOf("T [abc].f134.mp4.part", "T [abc].mp4.part", "T [abc].mp4.ytdl", "T [abc].f140.m4a", "T [abc].f1.mp4.part-Frag3", "T [abc] (1).mp4.part"))
            assertTrue(isPartialDownload(n, "abc"), n)
        for (n in listOf("T [abc].mp4", "T [abc] (1).mp3", "T [abd].mp4.part", "other.part"))
            assertFalse(isPartialDownload(n, "abc"), n)
    }

    @Test fun fileSafeIdDropsQueryAndIllegalChars() {
        assertEquals("five-gang-4dTxuM", fileSafeId("five-gang-4dTxuM?utm_content=gold&wtp=abc-1"))
        assertEquals("a_b", fileSafeId("a:b#frag"))
        assertEquals("a_b_c", fileSafeId("a<b|c"))
        assertEquals("abc", fileSafeId("abc"))
        assertEquals("", fileSafeId(""))
        assertEquals(64, fileSafeId("x".repeat(200)).length)
    }

    @Test fun fileSafeIdFallsBackToHash() {
        val id = fileSafeId("?only=query")
        assertTrue(id.isNotEmpty() && '?' !in id)
        assertEquals(id, fileSafeId("?only=query"))
    }

    @Test fun sideFilesOfThisDownloadOnly() {
        val stem = "Clip [abc] (1)"
        listOf(".webp", ".JPG", ".jpeg", ".png", ".en.srt", ".en-orig.vtt", ".zh-Hans.ass", ".it.json3", ".en.srv3", ".en.ttml")
            .forEach { assertTrue(isSideFile(stem + it, stem), it) }
        listOf(".mp4", ".srt", ".en.txt", ".mp4.part", ".en.vtt.part", ".my.cover.png").forEach { assertFalse(isSideFile(stem + it, stem), it) }
        assertFalse(isSideFile("Clip [abc].webp", stem))
        assertFalse(isSideFile("Other [abc] (1).webp", stem))
        assertTrue(isPartialDownload("Clip [abc].en.vtt.part", "abc"))
        assertTrue(isPartialDownload("Clip [abc].zh-Hans.vtt.part", "abc"))
    }

    @Test fun absoluteFolders() {
        listOf("/home/x", "\\\\server\\share", "C:\\", "c:/video").forEach { assertTrue(isAbsoluteFolder(it), it) }
        listOf("", "  ", "Video", "./x", "C:", "C:video").forEach { assertFalse(isAbsoluteFolder(it), it) }
    }
}

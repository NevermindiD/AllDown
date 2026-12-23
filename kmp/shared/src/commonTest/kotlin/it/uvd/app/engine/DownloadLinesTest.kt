package it.uvd.app.engine

import it.uvd.app.core.extractUrl
import it.uvd.app.core.galleryTarget
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DownloadLinesTest {
    @Test fun progressPhaseMergeAndNoise() {
        val m = DownloadLines()
        assertEquals(DownloadEvent.Progress(62.2, "1.20MiB/s", "00:05", 1), m.map("[download]  62.2% of ~  10.00MiB at    1.20MiB/s ETA 00:05 (frag 105/171)"))
        assertEquals(DownloadEvent.Progress(100.0, "1.3MiB/s", null, 1), m.map("[download] 100% of   10.00MiB in 00:00:07 at 1.3MiB/s"))
        assertEquals(DownloadEvent.Progress(5.0, null, null, 1), m.map("[download]   5.0% of 2.00MiB at Unknown B/s ETA Unknown")) // a drop alone (a retry) is not a new stream
        assertEquals(DownloadEvent.Merging, m.map("[Merger] Merging formats into \"x.mp4\""))
        assertNull(m.map("[ExtractAudio] again")) // only the first merge line counts
        assertNull(m.map("[youtube] Extracting URL"))
    }

    @Test fun galleryFolders() {
        assertEquals("Movies/AllDown", galleryTarget("a [id].mp4").relativePath)
        assertEquals("video/x-matroska", galleryTarget("a.MKV").mime)
        val a = galleryTarget("song.mp3")
        assertEquals(true, a.audio); assertEquals("Music/AllDown", a.relativePath); assertEquals("audio/mpeg", a.mime)
    }

    @Test fun gifGoesToPicturesAsImage() {
        val g = galleryTarget("clip [id].GIF")
        assertEquals("image/gif", g.mime); assertEquals("Pictures/AllDown", g.relativePath); assertEquals(true, g.image); assertEquals(false, g.audio)
        assertEquals(false, galleryTarget("a.mp4").image)
    }

    @Test fun sharedTextLink() {
        assertEquals("https://youtu.be/abc?t=5", extractUrl("Guarda questo: https://youtu.be/abc?t=5."))
        assertNull(extractUrl("nessun link qui"))
    }

    @Test fun phaseCountsStreamFilesNotSubtitles() {
        val m = DownloadLines()
        fun phase() = (m.map("[download]  10.0% of 1.00MiB at 1.0MiB/s ETA 00:01") as DownloadEvent.Progress?)?.phase
        m.map("[download] Destination: /d/a [id].en.vtt"); assertNull(phase())
        m.map("[download] Destination: /d/a [id].f137.mp4"); assertEquals(1, phase())
        m.map("[download] Destination: /d/a [id].f137.mp4"); assertEquals(1, phase())
        m.map("[download] Destination: /d/a [id].f140.m4a"); assertEquals(2, phase())
        val resumed = DownloadLines()
        resumed.map("[download] /d/a [id].f137.mp4 has already been downloaded")
        resumed.map("[download] Destination: /d/a [id].f140.m4a")
        assertEquals(2, (resumed.map("[download]  1.0% of 1.00MiB") as DownloadEvent.Progress).phase)
    }
}

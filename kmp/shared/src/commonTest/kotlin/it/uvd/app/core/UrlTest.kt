package it.uvd.app.core

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

private fun rejects(url: String, containing: String? = null) {
    val e = assertFailsWith<UrlValidationException>(url) { validateUrl(url) }
    if (containing != null) assertTrue(containing in e.message!!, e.message)
}

class UrlTest {
    @Test fun validUrls() {
        assertEquals("https://www.youtube.com/watch?v=dQw4w9WgXcQ", validateUrl("  https://www.youtube.com/watch?v=dQw4w9WgXcQ "))
        assertEquals("http://vimeo.com/1234567", validateUrl("http://vimeo.com/1234567"))
        assertEquals("https://user@example.com:8080/v", validateUrl("https://user@example.com:8080/v"))
        assertEquals("https://[2606:4700::1111]/v", validateUrl("https://[2606:4700::1111]/v"))
    }

    @Test fun rejectsEmptyOrNonHttp() {
        rejects(""); rejects("ftp://example.com/video.mp4"); rejects("file:///C:/video.mp4"); rejects("example.com/v")
        rejects("https://example.com/" + "a".repeat(MAX_URL_LENGTH))
    }

    @Test fun rejectsLocalhostAndPrivateIps() {
        rejects("http://localhost/video", "Gli indirizzi locali")
        rejects("http://127.0.0.1:8000/video", "Gli indirizzi locali")
        rejects("http://192.168.1.100/video", "reti private")
    }

    @Test fun hiddenOrPrivateIpFormsAreRejected() {
        for (u in listOf("http://2130706433/", "http://0x7f.0.0.1/", "http://0177.0.0.1/", "http://127.1/", "http://[::1]/",
            "http://[::ffff:127.0.0.1]/", "http://0.0.0.0/", "http://169.254.169.254/latest/meta-data", "http://100.64.0.1/",
            "http://10.0.0.5/", "http://172.16.0.1/", "http://[fe80::1]/", "http://[fd00::1]/", "http://[::ffff:7f00:1]/")) rejects(u)
    }

    @Test fun platformDetection() {
        val expected = mapOf(
            "https://www.youtube.com/watch?v=123" to "YouTube", "https://youtu.be/123" to "YouTube", "https://vimeo.com/123" to "Vimeo",
            "https://twitter.com/user/status/123" to "X (Twitter)", "https://x.com/user/status/123" to "X (Twitter)",
            "https://www.tiktok.com/@user/video/123" to "TikTok", "https://example.com/some-clip" to "Web / Generico",
        )
        for ((u, p) in expected) assertEquals(p, detectPlatform(u))
    }

    @Test fun zoomDetectionIsAnchored() {
        for ((u, zoom) in listOf("https://us02web.zoom.us/rec/share/abc" to true, "https://zoom.us/j/123" to true,
            "https://evilzoom.us/x" to false, "https://example.com/?u=zoom.us" to false, "zoom.us/j/1" to true)) {
            assertEquals(zoom, detectPlatform(u) == "Zoom", u)
        }
    }

    @Test fun trailingDotsAndLocalhostSubdomainsAreRefused() {
        listOf("http://127.0.0.1./", "http://localhost./", "http://localhost../x", "http://foo.localhost/", "http://foo.localhost./", "http://192.168.1.1./", "http://./")
            .forEach { assertTrue(runCatching { validateUrl(it) }.exceptionOrNull() is UrlValidationException, it) }
        validateUrl("https://example.com./v")
    }
}

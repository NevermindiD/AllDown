package it.uvd.app.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LinkSafetyTest {
    private fun report(url: String, extractor: String? = "Youtube", final: String? = null, ext: List<String> = emptyList()) = assessLink(url, extractor, final, ext)
    private fun lookalike(url: String) = report(url).checks.single { it.text == MSG_LOOKALIKE || it.text == "Il nome del sito non imita altri siti" }.level == CheckLevel.WARN

    @Test fun realSitesAreNotLookalikes() {
        for (h in listOf("youtube.com", "www.youtube.com", "m.youtube.com", "music.youtube.com", "youtu.be", "vimeo.com", "x.com", "twitter.com", "fb.watch",
            "www.instagram.com", "zoom.us", "us02web.zoom.us", "example.com", "box.com", "x.company", "redditgifts.com", "youtube.community", "bbc.co.uk", "old.reddit.com")) {
            assertFalse(lookalike("https://$h/v"), h)
        }
    }

    @Test fun fakeDomainsAreLookalikes() {
        for (h in listOf("youtube.com.evil.xyz", "youtube-com.xyz", "instagram.com-login.io", "youtube.evil.xyz", "xn--youtub-9na.com", "x.com-login.io",
            "\u0443outube.com", "g\u03bfogle.net", "evil.vimeo.com.evil.xyz")) {
            assertTrue(lookalike("https://$h/v"), h)
        }
    }

    @Test fun userInfoInTheLinkNeedsTheTick() {
        for (u in listOf("https://youtube.com@evil.xyz/v", "https://user:pass@example.com/v", "https://www.youtube.com:443@evil.xyz/v")) {
            assertTrue(lookalike(u), u)
            assertTrue(report(u).needsConfirm, u)
        }
        assertFalse(lookalike("https://example.com/v?next=a@b.c")) // an "@" after the path is harmless
    }

    @Test fun hostSpellingDoesNotHideALookalike() {
        assertFalse(lookalike("https://WWW.YouTube.COM/v")); assertFalse(lookalike("https://youtube.com./v")); assertFalse(lookalike("https://youtube.com:8080/v"))
        assertTrue(lookalike("https://YOUTUBE.COM.EVIL.XYZ/v")); assertTrue(lookalike("https://youtube.com.evil.xyz./v")); assertTrue(lookalike("https://youtube.com.evil.xyz:8443/v"))
    }

    @Test fun lookalikeNeedsTheTickButIsNotBlocked() {
        val r = report("https://youtube.com.evil.xyz/v")
        assertTrue(r.needsConfirm); assertFalse(r.blocked)
        assertTrue(MSG_LOOKALIKE in r.checks.map { it.text })
    }

    @Test fun lookalikeInTheFinalAddressIsFlaggedToo() {
        assertTrue(report("https://bit.ly/abc", final = "https://youtube.com.evil.xyz/v").needsConfirm)
    }

    @Test fun programAndArchiveLinksAreRefused() {
        for (ext in listOf("exe", "msi", "scr", "bat", "cmd", "com", "ps1", "vbs", "apk", "jar", "zip", "rar", "7z", "js", "lnk", "iso", "dmg", "pkg", "deb", "rpm", "msix", "appx", "EXE")) {
            assertTrue(isNonVideoUrl("https://a.com/files/setup.$ext?token=1#x"), ext)
            assertTrue(report("https://a.com/setup.$ext").blocked, ext)
        }
        assertEquals(MSG_NON_VIDEO, report("https://a.com/setup.exe").blockReason)
    }

    @Test fun videoLinksAreNotRefused() {
        for (u in listOf("https://a.com/v.mp4", "https://a.com/watch?v=1&file=x.exe", "https://x.com/video", "https://a.com/clip.ts", "https://a.com/a.mp3", "https://example.com")) {
            assertFalse(isNonVideoUrl(u), u)
        }
        assertFalse(report("https://a.com/v.mp4", ext = listOf("mp4", "m4a", "mhtml")).blocked)
    }

    @Test fun analysisExtensionOrFinalAddressAlsoRefuses() {
        assertTrue(report("https://a.com/download?id=1", ext = listOf("exe")).blocked)
        assertTrue(report("https://a.com/download?id=1", ext = listOf(".ZIP")).blocked)
        assertTrue(report("https://bit.ly/x", final = "https://a.com/setup.msi").blocked)
    }

    @Test fun unknownSiteNeedsTheTick() {
        for (x in listOf("Generic", "generic")) report("https://a.com/v", extractor = x).let {
            assertTrue(it.needsConfirm && !it.blocked); assertTrue(MSG_UNKNOWN_SITE in it.checks.map { c -> c.text })
        }
        assertFalse(report("https://a.com/v", extractor = "Youtube").needsConfirm)
        assertFalse(report("https://a.com/v", extractor = null).needsConfirm)
    }

    @Test fun plainHttpWarnsWithoutTheTick() {
        val r = report("http://a.com/v")
        assertTrue(MSG_HTTP in r.checks.map { it.text }); assertFalse(r.needsConfirm); assertFalse(r.blocked)
        assertFalse(MSG_HTTP in report("https://a.com/v").checks.map { it.text })
    }

    @Test fun shortenerShowsWhereItLeads() {
        for (s in listOf("bit.ly", "t.co", "tinyurl.com", "goo.gl", "ow.ly", "is.gd", "buff.ly", "cutt.ly", "rebrand.ly", "shorturl.at", "tiny.cc", "rb.gy")) {
            val r = report("https://$s/abc", final = "https://www.vimeo.com/123")
            assertEquals("Il link porta a: vimeo.com", r.checks.last().text, s); assertEquals(CheckLevel.INFO, r.checks.last().level)
        }
        assertEquals("Link abbreviato: non so dove porta.", report("https://bit.ly/abc").checks.last().text)
    }

    @Test fun sameSiteRedirectsAreSilent() {
        assertTrue(report("https://youtu.be/abc", final = "https://www.youtube.com/watch?v=abc").allOk)
        assertTrue(report("https://m.youtube.com/watch?v=abc", final = "https://www.youtube.com/watch?v=abc").allOk)
        assertTrue(report("https://twitter.com/a/status/1", final = "https://x.com/a/status/1").allOk)
        assertEquals(4, report("https://www.bbc.co.uk/a", final = "https://news.bbc.co.uk/a").checks.size)
        assertEquals(5, report("https://a.com/v", final = "https://b.org/v").checks.size)
    }

    @Test fun goodLinkPassesEveryCheck() {
        val r = report("https://www.youtube.com/watch?v=1", final = "https://www.youtube.com/watch?v=1", ext = listOf("mp4", "webm"))
        assertTrue(r.allOk); assertFalse(r.needsConfirm); assertNull(r.blockReason)
    }

    @Test fun registrableDomain() {
        assertEquals("youtube.com", registrableDomain("music.youtube.com"))
        assertEquals("b.co.uk", registrableDomain("a.b.co.uk")); assertEquals("zoom.us", registrableDomain("us02web.zoom.us"))
    }

    @Test fun analysisJsonCarriesExtractorFinalUrlAndExtensions() {
        val m = analyzeJson("""{"id":"1","title":"t","extractor_key":"Generic","webpage_url":"https://a.com/x","ext":"exe","formats":[{"format_id":"0","ext":"exe"}]}""", "https://bit.ly/x", true)
        assertEquals("Generic", m.extractor); assertEquals("https://a.com/x", m.finalUrl); assertEquals(listOf("exe", "exe"), m.extensions)
        assertTrue(assessLink("https://bit.ly/x", m.extractor, m.finalUrl, m.extensions).blocked)
    }
}

package it.uvd.app.core

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class RedirectLinkTest {
    @Test fun relativePathIsResolvedAndTrackingStripped() {
        val u = "https://ita.xhamster.com/fh/out?url=%2Fvideos%2Ffive-4dTxuM%3Futm_content%3Dgold%26wtp%3DChBy%26k%3D1&subid_1=%7Caccounts.google.com%7C"
        assertEquals("https://ita.xhamster.com/videos/five-4dTxuM?k=1", unwrapRedirect(u))
    }

    @Test fun absoluteAndDoubleEncoded() {
        assertEquals("https://video.example/watch?id=7", unwrapRedirect("https://a.example/go?to=https%3A%2F%2Fvideo.example%2Fwatch%3Fid%3D7"))
        assertEquals("https://video.example/v/1", unwrapRedirect("https://a.example/go?u=https%253A%252F%252Fvideo.example%252Fv%252F1"))
    }

    @Test fun otherHostStillGoesThroughValidation() {
        val inner = unwrapRedirect("https://a.example/out?url=http%3A%2F%2F127.0.0.1%2Fx")!!
        assertFailsWith<UrlValidationException> { validateUrl(inner) }
    }

    @Test fun plainAndYoutubeLinksUntouched() {
        assertNull(unwrapRedirect("https://site.example/videos/abc?utm_source=x"))
        assertNull(unwrapRedirect("https://www.youtube.com/watch?v=abc&u=https%3A%2F%2Fx.example"))
        assertNull(unwrapRedirect("https://youtu.be/abc?url=%2Fx"))
        assertNull(unwrapRedirect("https://a.example/out?url=notalink"))
        assertNull(unwrapRedirect("https://a.example/out?url=%2F%2Fevil.example%2Fx"))
    }

    @Test fun relativeValuesOnlyFromRedirectPages() {
        assertNull(unwrapRedirect("https://site.example/watch?id=5&to=/home"))
        assertNull(unwrapRedirect("https://site.example/?url=%2Fv"))
        assertEquals("https://site.example/v", unwrapRedirect("https://site.example/x/Redirect/?url=%2Fv"))
        assertEquals("https://site.example/v", unwrapRedirect("https://site.example/leave?url=%2Fv#frag"))
    }
}

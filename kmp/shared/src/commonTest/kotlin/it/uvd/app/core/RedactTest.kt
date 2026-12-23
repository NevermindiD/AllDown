package it.uvd.app.core

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.assertEquals

class RedactTest {
    private val zoom = "https://us02web.zoom.us/rec/share/abc?pwd=XyZ123"

    @Test fun redactUrl() {
        assertEquals("https://us02web.zoom.us/rec/share/abc?pwd=***", redactUrl(zoom))
        assertEquals("https://x.com/v?sig=***&expires=99#t=5", redactUrl("https://x.com/v?sig=AAA&expires=99#t=5"))
        assertEquals("https://x.com/v?PWD=***&a=1", redactUrl("https://x.com/v?PWD=s&a=1"))
        assertEquals("https://x.com/watch", redactUrl("https://x.com/watch"))
        assertEquals("plain text", redactUrl("plain text"))
    }

    @Test fun redactsUserinfoAndSignedParams() {
        assertEquals("https://***@x.com/v", redactUrl("https://user:pass@x.com/v"))
        assertEquals("https://x.com/v?X-Amz-Signature=***&X-Amz-Credential=***&access_token=***&API_KEY=***&id=7",
            redactUrl("https://x.com/v?X-Amz-Signature=a&X-Amz-Credential=b&access_token=c&API_KEY=d&id=7"))
        assertEquals("https://x.com/v?monkey=***&keyboard=1", redactUrl("https://x.com/v?monkey=1&keyboard=1"))
    }

    @Test fun redactText() = assertEquals("fail on https://us02web.zoom.us/rec/share/abc?pwd=*** now", redactText("fail on $zoom now"))

    @Test fun redactedLinksAreRecognised() {
        listOf("https://x.example/v?pwd=secret", "https://x.example/v?a=1&access_token=abc#t", "https://user:pw@x.example/v")
            .forEach { assertFalse(isRedacted(it), it); assertTrue(isRedacted(redactUrl(it)), it) }
        assertFalse(isRedacted("https://x.example/v?q=***"))
        assertFalse(isRedacted("https://x.example/***/v?pwd=***x"))
    }
}

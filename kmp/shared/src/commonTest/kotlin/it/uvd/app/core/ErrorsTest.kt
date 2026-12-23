package it.uvd.app.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ErrorsTest {
    private val cases = listOf(
        "ERROR: [youtube] x: Private video. Sign in" to "privato",
        "ERROR: Failed to decrypt with DPAPI" to "blocco di sicurezza",
        "Instagram sent an empty media response" to "Instagram chiede l'accesso",
        "ERROR: [twitter] 123: No video could be found in this tweet" to "Non trovo nessun video",
        "could not find chrome cookies database" to "Non trovo i dati di accesso",
        "sqlite3.OperationalError: database is locked" to "Chiudilo",
        "ERROR: Sign in to confirm your age" to "verifica dell'età",
        "Sign in to confirm you're not a bot" to "robot",
        "ERROR: [TikTok] 77: TikTok is requiring login for access to this content. Use --cookies-from-browser or --cookies for the authentication." to "solo a chi ha fatto l'accesso",
        "ERROR: Video unavailable" to "non è più disponibile",
        "OSError: [Errno 22] Invalid argument: 'a?b.mp4'" to "il nome non va bene",
        "[WinError 123] The filename, directory name, or volume label syntax is incorrect" to "il nome non va bene",
        "This video is not available in your country" to "restrizioni geografiche",
        "ERROR: DRM protected" to "DRM",
        "Unsupported URL: https://x" to "non è supportato",
        "HTTP Error 403: Forbidden" to "403",
        "HTTP Error 404: Not Found" to "404",
        "HTTP Error 429: Too Many Requests" to "429",
        "The read operation timed out" to "Timeout",
        "[Errno -2] Name or service not known" to "trovare il sito",
        "OSError: [Errno 28] No space left on device" to "Spazio sul disco",
        "ERROR: ffmpeg not found. Please install" to "Manca FFmpeg",
        "WARNING: Extractor telegram:embed returned nothing; please report this issue\nERROR: Unsupported URL: https://t.me/x/1" to "Telegram non mostra",
    )

    @Test fun knownErrorsGetFriendlyMessages() {
        for ((raw, expected) in cases) assertTrue(expected in translateError(raw).message, raw)
    }

    @Test fun commonErrorsTellWhatToDo() {
        for (raw in cases.map { it.first }.filter { "DRM" !in it && "Video unavailable" !in it && "telegram" !in it }) {
            val m = translateError(raw).message
            assertTrue(listOf("Riprova", "riprova", "Controlla", "Scegli", "scegli", "Libera", "Installalo", "Aspetta", "Chiudilo", "Prova", "Copia").any { it in m }, "$raw -> $m")
        }
    }

    @Test fun unknownErrorIsGenericButDetailKept() {
        val e = translateError("ERROR: something odd happened; please report this issue on github")
        assertEquals("something odd happened", e.detail)
        assertTrue("Mostra dettagli" in e.message)
    }

    @Test fun blankStderrGetsExitCodeDetail() {
        assertTrue("codice 7" in translateError("  ", 7).detail)
        assertEquals("boom", translateError("ERROR: boom", 7).detail)
    }

    @Test fun detailIsRedacted() {
        val e = translateError("ERROR: weird failure at https://us02web.zoom.us/rec/share/abc?pwd=XyZ123")
        assertTrue("pwd=***" in e.detail && "XyZ123" !in e.detail + e.message)
    }

    @Test fun networkErrorsAreRecognized() {
        for (m in listOf("The read operation timed out", "Connection reset by peer", "HTTP Error 503: Service Unavailable",
            "[Errno -3] Temporary failure in name resolution", "IncompleteRead(1000 bytes read)", "Unable to download webpage")) assertTrue(isNetworkError(m), m)
    }

    @Test fun permanentErrorsAreNotNetworkErrors() {
        for (m in listOf("ERROR: Video unavailable", "HTTP Error 403: Forbidden", "HTTP Error 404: Not Found", "Private video",
            "No space left on device", "Unsupported URL: https://x", "boom",
            "Unable to download webpage: HTTP Error 404: Not Found", "unable to download video data: HTTP Error 403: Forbidden")) assertFalse(isNetworkError(m), m)
    }

    @Test fun subtitleOnlyErrorsAreTold() {
        val sub = "ERROR: Unable to download video subtitles for 'it': HTTP Error 429: Too Many Requests"
        assertTrue(isSubtitleOnlyError(sub))
        assertTrue(isSubtitleOnlyError("WARNING: x\n$sub"))
        assertFalse(isSubtitleOnlyError("$sub\nERROR: unable to download video data: HTTP Error 429"))
        assertFalse(isSubtitleOnlyError("ERROR: HTTP Error 429: Too Many Requests"))
        assertFalse(isSubtitleOnlyError("WARNING: Unable to download video subtitles"))
        assertFalse(isSubtitleOnlyError(""))
    }

    @Test fun unsafeExtensionIsTold() {
        val raw = "ERROR: The extracted extension ('v1626879180') is unusual and will be skipped for safety reasons. " +
            "If you believe this is an error, please report this issue on https://github.com/yt-dlp/yt-dlp/issues?q="
        assertTrue(isUnsafeExtensionError(raw))
        assertFalse(isUnsafeExtensionError("ERROR: HTTP Error 403: Forbidden"))
        val e = translateError(raw)
        assertTrue(e.unsafeExtension); assertFalse(e.subtitleOnly)
        assertEquals("Il sito manda un file con un'estensione strana: per sicurezza non lo salvo. Prova un'altra qualità.", e.message)
    }

    @Test fun rateLimitIsFlaggedOnlyForTheVideo() {
        assertTrue(translateError("ERROR: unable to download video data: HTTP Error 429: Too Many Requests").rateLimited)
        assertFalse(translateError("ERROR: HTTP Error 403: Forbidden").rateLimited)
        val sub = translateError("ERROR: Unable to download video subtitles for 'it': HTTP Error 429")
        assertTrue(sub.subtitleOnly); assertFalse(sub.rateLimited)
    }

    @Test fun waitTextAdaptsToTimeAndSite() {
        assertEquals("YouTube chiede di rallentare: riprovo tra 30 secondi", rateLimitWaitText(true, 30))
        assertEquals("YouTube chiede di rallentare: riprovo tra 1 minuto", rateLimitWaitText(true, 60))
        assertEquals("Il sito chiede di rallentare: riprovo tra 2 minuti", rateLimitWaitText(false, 120))
    }

    @Test fun browserLoginErrorsAreFlagged() {
        listOf(
            "ERROR: Failed to decrypt with DPAPI", "ERROR: could not find firefox cookies database in '/h/x'",
            "ERROR: database is locked", "ERROR: Could not copy Chrome cookie database. See issue 7271",
        ).forEach { assertTrue(translateError(it).browserLogin, it) }
        assertFalse(translateError("ERROR: Private video").browserLogin)
    }

    @Test fun idsAndLinksNeverPickTheMessage() {
        fun msg(raw: String) = translateError(raw).message
        assertFalse("429" in msg("ERROR: [youtube] a429b: something odd"))
        assertFalse("429" in msg("ERROR: unable to open https://site.example/v/429"))
        assertFalse("DRM" in msg("ERROR: [youtube] xxdrmxx: something odd"))
        assertFalse("DRM" in msg("ERROR: [youtube] drm: something odd"))
        assertFalse("DRM" in msg("ERROR: something about https://site.example/drm/1"))
        assertTrue("DRM" in msg("ERROR: [DRM] The requested site is known to use DRM protection"))
        assertTrue("429" in msg("ERROR: [youtube] abc: HTTP Error 429: Too Many Requests"))
        assertTrue("[youtube] drm:" in translateError("ERROR: [youtube] drm: boom").detail)
    }
}

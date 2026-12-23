package it.uvd.app.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FailureLogTest {
    @Test fun singleLineAndNoCookiePath() {
        val r = failureReason("WARNING: x\nERROR: boom --cookies /home/me/cookies.txt failed\n\n")
        assertFalse('\n' in r)
        assertTrue(r.startsWith("WARNING: x | ERROR: boom"))
        assertFalse("cookies.txt" in r)
    }

    @Test fun shortenedKeepsTail() {
        val r = failureReason("a".repeat(2000) + "END")
        assertTrue(r.length <= 504 && r.endsWith("END"))
    }

    @Test fun blankHasPlaceholder() = assertEquals("no message", failureReason("  \n"))

    @Test fun browserCookiePathsAreHidden() {
        listOf(
            "ERROR: could not find firefox cookies database in '/home/me/.mozilla/firefox'",
            "ERROR: could not find chrome cookies database in \"C:\\Users\\Me Too\\AppData\"",
            "ERROR: could not find firefox cookies database in ['/home/me/a', '/home/me/b']",
            "ERROR: [Errno 13] Permission denied: '/home/me/.mozilla/x/cookies.sqlite'",
        ).forEach { val r = failureReason(it + "\nWARNING: next"); assertFalse("/home" in r || "Users" in r || "Me Too" in r, r); assertTrue("WARNING: next" in r, r) }
    }
}

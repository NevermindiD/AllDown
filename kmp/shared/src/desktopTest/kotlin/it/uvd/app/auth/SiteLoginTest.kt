package it.uvd.app.auth

import kotlin.test.Test
import kotlin.test.assertEquals

class SiteLoginTest {
    @Test fun buildsNetscapeLines() {
        val t = netscapeCookies(mapOf("x.com" to "a=b; token=x=y==; ; =v; novalue", "reddit.com" to ""), 99)
        assertEquals(
            "# Netscape HTTP Cookie File\n.x.com\tTRUE\t/\tTRUE\t99\ta\tb\n.x.com\tTRUE\t/\tTRUE\t99\ttoken\tx=y==\n", t,
        )
    }

    @Test fun keepsOnlyLoggedInSites() {
        val m = mapOf("x.com" to "guest=1", "twitter.com" to "auth_token=a; k=v", "reddit.com" to "reddit_session=z",
            "tiktok.com" to "sessionid_x=1", "instagram.com" to "csrftoken=1")
        assertEquals(mapOf("x.com" to "guest=1", "twitter.com" to "auth_token=a; k=v", "reddit.com" to "reddit_session=z"), loggedInCookies(m))
    }
}

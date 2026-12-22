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
}

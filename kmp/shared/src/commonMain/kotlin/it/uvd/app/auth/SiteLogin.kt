package it.uvd.app.auth

/** A site the user can log into inside the app (Android WebView). */
data class SiteLogin(val name: String, val loginUrl: String, val domains: List<String>)

// Google/YouTube block logins inside apps' web views, so YouTube is deliberately not offered.
val SITE_LOGINS = listOf(
    SiteLogin("X", "https://x.com/i/flow/login", listOf("x.com", "twitter.com")),
    SiteLogin("Instagram", "https://www.instagram.com/accounts/login/", listOf("instagram.com")),
    SiteLogin("TikTok", "https://www.tiktok.com/login", listOf("tiktok.com")),
    SiteLogin("Facebook", "https://www.facebook.com/login", listOf("facebook.com")),
    SiteLogin("Reddit", "https://www.reddit.com/login", listOf("reddit.com")),
)

/**
 * Netscape cookies.txt from `Cookie` headers ("a=b; c=d") per domain. A WebView hides the real expiry,
 * so every cookie gets [expiresEpochSeconds]; the site invalidates stale sessions anyway.
 */
fun netscapeCookies(cookies: Map<String, String>, expiresEpochSeconds: Long): String = buildString {
    append("# Netscape HTTP Cookie File\n")
    for ((domain, header) in cookies) for (pair in header.split(';')) {
        val name = pair.substringBefore('=', "").trim()
        if (name.isEmpty() || !pair.contains('=')) continue
        append(".$domain\tTRUE\t/\tTRUE\t$expiresEpochSeconds\t$name\t${pair.substringAfter('=').trim()}\n")
    }
}

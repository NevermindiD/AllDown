package it.uvd.app.auth

/** A site the user can log into inside the app (Android WebView). */
data class SiteLogin(val name: String, val loginUrl: String, val domains: List<String>, val loginCookie: String)

// Google/YouTube block logins inside apps' web views, so YouTube is deliberately not offered.
val SITE_LOGINS = listOf(
    SiteLogin("X", "https://x.com/i/flow/login", listOf("x.com", "twitter.com"), "auth_token"),
    SiteLogin("Instagram", "https://www.instagram.com/accounts/login/", listOf("instagram.com"), "sessionid"),
    SiteLogin("TikTok", "https://www.tiktok.com/login", listOf("tiktok.com"), "sessionid"),
    SiteLogin("Facebook", "https://www.facebook.com/login", listOf("facebook.com"), "c_user"),
    SiteLogin("Reddit", "https://www.reddit.com/login", listOf("reddit.com"), "reddit_session"),
)

/** File name (in the app's private folder) of the cookies saved by the in-app login; apart from a picked cookies.txt. */
const val SITE_LOGIN_FILE = "site-login.txt"

/** Keeps only the domains of sites whose login-only cookie is present (consent/anonymous cookies are not a login). */
fun loggedInCookies(cookies: Map<String, String>, sites: List<SiteLogin> = SITE_LOGINS): Map<String, String> =
    sites.filter { s ->
        s.domains.any { d -> cookies[d]?.split(';')?.any { it.substringBefore('=').trim() == s.loginCookie && it.contains('=') } == true }
    }.flatMap { it.domains }.mapNotNull { d -> cookies[d]?.let { d to it } }.toMap()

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

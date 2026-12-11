package it.uvd.app.auth

/** Android cannot read other apps' browser cookies: the user imports a cookies.txt file instead. */
class AndroidBrowserDetector : DefaultBrowserDetector {
    override fun detect(): Browser? = null
}

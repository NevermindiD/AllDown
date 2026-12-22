package it.uvd.app

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import android.util.Log
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import it.uvd.app.auth.SITE_LOGINS
import it.uvd.app.auth.SITE_LOGIN_FILE
import it.uvd.app.auth.loggedInCookies
import it.uvd.app.auth.SiteLogin
import it.uvd.app.auth.netscapeCookies
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Lets the state holders (which outlive the Activity) open the login screen and await the saved cookies path. */
object SiteLoginBridge {
    @Volatile var pending: CompletableDeferred<String?>? = null

    /** The private cookies.txt path, or null when cancelled. */
    suspend fun login(ctx: Context, site: SiteLogin): String? {
        val d = CompletableDeferred<String?>()
        pending = d
        withContext(Dispatchers.Main) {
            ctx.startActivity(Intent(ctx, LoginActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra("name", site.name).putExtra("url", site.loginUrl))
        }
        return d.await()
    }
}

/** Full-screen WebView where the user logs into a site; «Fatto» saves the session cookies of every known site. */
class LoginActivity : Activity() {
    private var web: WebView? = null
    private var finished = false

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val url = intent.getStringExtra("url")
        if (url == null || !url.startsWith("https://")) { done(null); return }
        val wv = WebView(this).also { web = it }
        wv.settings.apply {
            javaScriptEnabled = true; domStorageEnabled = true
            allowFileAccess = false; allowContentAccess = false // default user agent on purpose: no spoofing
        }
        CookieManager.getInstance().setAcceptThirdPartyCookies(wv, true)
        wv.webViewClient = object : WebViewClient() {
            // Only web pages: intent:, market: and the like never leave the app.
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) =
                request.url.scheme?.lowercase() !in setOf("http", "https")

            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: android.webkit.WebResourceError) {
                if (request.isForMainFrame) Toast.makeText(
                    this@LoginActivity, "Pagina non raggiungibile: controlla la connessione a internet e riprova.", Toast.LENGTH_LONG,
                ).show()
            }
        }
        val progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { max = 100; visibility = android.view.View.GONE }
        wv.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView, p: Int) {
                progress.progress = p
                progress.visibility = if (p >= 100) android.view.View.GONE else android.view.View.VISIBLE
            }
        }
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(16, 8, 16, 8)
            addView(Button(this@LoginActivity).apply { text = "Annulla"; minHeight = 144; setOnClickListener { done(null) } })
            addView(TextView(this@LoginActivity).apply { text = intent.getStringExtra("name"); textSize = 18f; gravity = Gravity.CENTER },
                LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            addView(Button(this@LoginActivity).apply { text = "Fatto"; minHeight = 144; setOnClickListener { save() } })
        }
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; addView(bar); addView(progress, LinearLayout.LayoutParams(MATCH_PARENT, 12)); addView(wv, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f)) }
        root.setOnApplyWindowInsetsListener { v, i -> v.setPadding(i.systemWindowInsetLeft, i.systemWindowInsetTop, i.systemWindowInsetRight, i.systemWindowInsetBottom); i }
        setContentView(root)
        wv.loadUrl(url)
    }

    @Deprecated("kept simple: Back cancels the login")
    override fun onBackPressed() { if (web?.canGoBack() == true) web?.goBack() else done(null) }

    private fun save() {
        val cm = CookieManager.getInstance()
        cm.flush()
        val found = loggedInCookies(SITE_LOGINS.flatMap { it.domains }.distinct().mapNotNull { d -> cm.getCookie("https://$d")?.takeIf { it.isNotBlank() }?.let { d to it } }.toMap())
        if (found.isEmpty()) { Toast.makeText(this, "Nessun accesso trovato: fai l'accesso al sito e poi premi Fatto.", Toast.LENGTH_LONG).show(); return }
        // The WebView hides the real expiry: one year; the site invalidates stale sessions anyway.
        val text = netscapeCookies(found, System.currentTimeMillis() / 1000 + 365L * 24 * 3600)
        Thread {
            val path = try { File(filesDir, SITE_LOGIN_FILE).also { it.writeText(text) }.path } catch (e: Exception) { Log.w("UVD", "login save failed: ${e.javaClass.simpleName}"); null }
            runOnUiThread { done(path) }
        }.start()
    }

    private fun done(path: String?) {
        if (finished) return
        finished = true
        SiteLoginBridge.pending?.complete(path)
        finish()
    }

    override fun onDestroy() {
        web?.destroy()
        if (!finished) { finished = true; SiteLoginBridge.pending?.complete(null) }
        super.onDestroy()
    }
}

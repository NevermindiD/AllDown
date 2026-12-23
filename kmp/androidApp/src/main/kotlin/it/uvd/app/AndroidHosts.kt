package it.uvd.app

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Log
import android.webkit.CookieManager
import it.uvd.app.auth.SITE_LOGINS
import it.uvd.app.auth.SITE_LOGIN_FILE
import it.uvd.app.auth.SiteLogin
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import it.uvd.app.auth.AndroidBrowserDetector
import it.uvd.app.auth.DefaultBrowserDetector
import it.uvd.app.auth.Os
import it.uvd.app.core.FileVerdict
import it.uvd.app.core.validateUrl
import it.uvd.app.system.headerProblem
import it.uvd.app.system.quarantine
import it.uvd.app.system.streamProblem
import it.uvd.app.ui.convert.ConvertHost
import it.uvd.app.ui.convert.MediaInfo
import it.uvd.app.ui.convert.gifSampleArgs
import it.uvd.app.ui.download.DownloadHost
import it.uvd.app.ui.history.FileOpener
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** Opens a gallery file with another app, or shares it ("Mostra nella cartella" becomes "Condividi" on the phone). */
class AndroidFileOpener(private val ctx: Context, private val media: MediaStorage) : FileOpener {
    override fun exists(path: String) = if (media.isUri(path)) media.exists(path) else File(path).exists()

    private fun launch(intent: Intent) = try {
        ctx.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)); true
    } catch (e: Exception) {
        Log.w("UVD", "cannot start activity: ${e.javaClass.simpleName}"); false
    }

    override fun open(path: String): Boolean {
        if (!media.isUri(path)) return false
        val uri = Uri.parse(path)
        return launch(Intent(Intent.ACTION_VIEW).setDataAndType(uri, ctx.contentResolver.getType(uri) ?: "*/*"))
    }

    override fun showInFolder(path: String): Boolean {
        if (!media.isUri(path)) return false
        val uri = Uri.parse(path)
        val send = Intent(Intent.ACTION_SEND).setType(ctx.contentResolver.getType(uri) ?: "*/*").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        return launch(Intent.createChooser(send, "Condividi"))
    }
}

private const val DONE_CHANNEL = "done"

class AndroidDownloadHost(
    private val ctx: Context, private val media: MediaStorage, private val ffmpeg: FfmpegBin, private val opener: FileOpener,
) : DownloadHost {
    override val os = Os.Android
    override val detector: DefaultBrowserDetector = AndroidBrowserDetector()
    private val privateDir = File(ctx.getExternalFilesDir(null) ?: ctx.filesDir, "downloads")
    private val quarantineDir = File(ctx.filesDir, "quarantine")

    override fun defaultDir() = privateDir.path
    override suspend fun pickFolder(current: String): String? = null // files always go to the gallery

    override suspend fun pickCookiesFile(): String? {
        val uri = Pickers.open(arrayOf("text/plain", "application/octet-stream", "*/*")) ?: return null
        return withContext(Dispatchers.IO) {
            val dest = File(ctx.filesDir, "cookies.txt") // private copy; the path never reaches logs or history
            (ctx.contentResolver.openInputStream(uri) ?: throw java.io.IOException("cannot open")).use { i -> dest.outputStream().use { i.copyTo(it) } }
            dest.path
        }
    }

    override fun forgetCookies() {
        File(ctx.filesDir, "cookies.txt").delete()
        File(ctx.filesDir, SITE_LOGIN_FILE).delete()
        // The WebView login holds the session too; CookieManager wants the main thread.
        android.os.Handler(android.os.Looper.getMainLooper()).post {
            try { CookieManager.getInstance().apply { removeAllCookies(null); flush() } } catch (e: Exception) { Log.w("UVD", "web cookies clear failed: ${e.javaClass.simpleName}") }
        }
    }

    override val siteLogins = SITE_LOGINS
    override suspend fun loginToSite(site: SiteLogin): String? = SiteLoginBridge.login(ctx, site)

    override fun fileNames(dir: String) = media.galleryNames()
    override fun fileSize(path: String) = media.size(path)
    override fun openFile(path: String) = opener.open(path)
    override fun showInFolder(path: String) = opener.showInFolder(path)

    override suspend fun thumbnail(url: String): ImageBitmap? = withContext(Dispatchers.IO) {
        try {
            validateUrl(url) // http(s) only, no private hosts
            val c = URL(url).openConnection() as HttpURLConnection
            c.connectTimeout = 10_000; c.readTimeout = 10_000
            c.instanceFollowRedirects = false // a redirect could lead to a private host that validateUrl never saw
            if (c.responseCode != 200) return@withContext null
            val bytes = c.inputStream.use { it.readUpTo(MAX_THUMB + 1) }
            if (bytes.size > MAX_THUMB) return@withContext null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds) // declared size first: a small file can claim a huge picture
            if (bounds.outWidth > 4096 || bounds.outHeight > 4096) null
            else BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
        } catch (e: Exception) {
            Log.w("UVD", "thumbnail not loaded: ${e.javaClass.simpleName}"); null
        }
    }

    override fun freeSpace(dir: String): Long? {
        var d: File? = File(dir).absoluteFile
        while (d != null && !d.exists()) d = d.parentFile
        d ?: return null
        return try {
            val sm = ctx.getSystemService(android.os.storage.StorageManager::class.java)
            sm.getAllocatableBytes(sm.getUuidForPath(d)).takeIf { it > 0 }
        } catch (e: java.io.IOException) { null }
    }

    // Same checks as the PC app (extension, header, a real stream), minus the antivirus; a bad file is set aside in app storage.
    override suspend fun verifyFile(path: String): FileVerdict = withContext(Dispatchers.IO) {
        val f = File(path)
        val reason = problem(f)
        if (reason == null) FileVerdict.Ok
        else {
            Log.w("UVD", "download blocked ($reason): ${f.name}")
            FileVerdict.Blocked(quarantine(f.toPath(), quarantineDir.toPath())?.toString())
        }
    }

    private fun problem(f: File): String? {
        if (!f.isFile || f.length() == 0L) return "missing or empty"
        val header = f.inputStream().use { it.readUpTo(256) }
        headerProblem(header, f.extension.lowercase())?.let { return it }
        if (!ffmpeg.available()) return null
        val info = ffmpeg.probe(f.path)
        return streamProblem(if (info == null) 1 else 0, listOfNotNull("video".takeIf { info?.hasVideo == true }, "audio".takeIf { info?.hasAudio == true }).joinToString("\n"))
    }

    override suspend fun publish(path: String): String = withContext(Dispatchers.IO) { media.publish(File(path)) }

    override fun onFinished(title: String) {
        val nm = NotificationManagerCompat.from(ctx)
        nm.createNotificationChannel(androidx.core.app.NotificationChannelCompat.Builder(DONE_CHANNEL, NotificationManager.IMPORTANCE_DEFAULT).setName("Download completati").build())
        val open = ctx.packageManager.getLaunchIntentForPackage(ctx.packageName)
        val n = NotificationCompat.Builder(ctx, DONE_CHANNEL).setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle("Download completato").setContentText(title).setAutoCancel(true)
            .setContentIntent(android.app.PendingIntent.getActivity(ctx, 0, open, android.app.PendingIntent.FLAG_IMMUTABLE)).build()
        try { nm.notify(title.hashCode(), n) } catch (e: SecurityException) { /* notifications not allowed: the list still shows it */ }
    }

    override fun warn(message: String) { Log.w("UVD", message) }

    private companion object { const val MAX_THUMB = 5 * 1024 * 1024 }
}

class AndroidConvertHost(private val media: MediaStorage, private val ffmpeg: FfmpegBin) : ConvertHost {
    override fun ffmpegAvailable() = ffmpeg.available()

    override suspend fun pickFiles(): List<String> {
        val uris = Pickers.openMany(arrayOf("video/*", "audio/*"))
        if (uris.isEmpty()) return emptyList()
        val paths = withContext(Dispatchers.IO) {
            uris.mapNotNull { uri ->
                try { media.localize(uri).path } catch (e: CancellationException) { throw e
                } catch (e: Exception) { warn("cannot read a picked file: ${e::class.simpleName}"); null }
            }
        }
        if (paths.isEmpty()) throw java.io.IOException("no picked file could be read") // the state shows "unreadable"
        return paths
    }

    override suspend fun pickFolder(current: String): String? = null
    override suspend fun probe(path: String): MediaInfo? = withContext(Dispatchers.IO) { ffmpeg.probe(path) }
    override suspend fun gifSampleBytes(path: String, startSeconds: Double, seconds: Double): Long? = withContext(Dispatchers.IO) {
        val tmp = File.createTempFile("uvd-gifsample", ".gif") // java.io.tmpdir is the app cache folder on Android
        var p: Process? = null
        try {
            p = ffmpeg.builder(gifSampleArgs(path, startSeconds, seconds, tmp.path)).redirectErrorStream(true).start()
            p.outputStream.close()
            p.inputStream.readBytes() // drain so ffmpeg never blocks
            if (p.waitFor() == 0) tmp.length().takeIf { it > 0 } else { warn("gif sample failed"); null }
        } catch (e: java.io.IOException) {
            warn("gif sample failed: ${e.message}")
            null
        } finally {
            p?.destroyForcibly()
            tmp.delete()
        }
    }

    override fun isFile(path: String) = File(path).isFile
    override fun exists(path: String) = File(path).exists()
    override fun fileSize(path: String) = media.size(path)
    override fun warn(message: String) { Log.w("UVD", message) }
}

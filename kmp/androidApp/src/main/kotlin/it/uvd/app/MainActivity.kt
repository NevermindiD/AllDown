package it.uvd.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import it.uvd.app.core.QueueStatus
import it.uvd.app.core.extractUrl
import it.uvd.app.ui.Uvd
import it.uvd.app.ui.UvdTheme
import it.uvd.app.ui.history.ConfirmOverlay

class MainActivity : ComponentActivity() {
    private val app get() = application as UvdApp
    private var linkTick by mutableIntStateOf(0)

    private val picker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { Pickers.pending?.complete(it) }
    private val pickerMany = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { Pickers.pendingMany?.complete(it) }
    private val notifPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) takeLink(intent)
        setContent {
            val dark = isSystemInDarkTheme()
            UvdTheme(dark) {
                Box(Modifier.fillMaxSize().background(Uvd.colors.bg).safeDrawingPadding()) {
                    val ui by app.ui.collectAsState()
                    val u = ui
                    if (u == null) BasicText("Avvio…", Modifier.padding(24.dp), androidx.compose.ui.text.TextStyle(color = Uvd.colors.tx))
                    else {
                        // A shared link goes to Scarica and is analysed (never downloaded by itself).
                        LaunchedEffect(linkTick, u) {
                            app.pendingLink?.let { link -> app.pendingLink = null; u.download.retryTick.value += 1; u.download.analyzeShared(link) }
                        }
                        var askNotifications by remember { mutableStateOf(false) }
                        val items by u.download.items.collectAsState()
                        LaunchedEffect(items.any { it.item.status == QueueStatus.QUEUED || it.item.status == QueueStatus.RUNNING }) {
                            if (items.any { !it.item.status.isFinished } && needsNotificationPermission()) askNotifications = true
                        }
                        App(history = u.history, download = u.download, convert = u.convert, touch = true, menu = u.menu, overlay = {
                            if (askNotifications) ConfirmOverlay(
                                "Per vedere l'avanzamento dei download anche a schermo spento, l'app deve poter mostrare notifiche.", "Continua",
                                onCancel = { askNotifications = false; markAsked() }, cancelLabel = "Non ora",
                            ) { askNotifications = false; markAsked(); notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS) }
                        })
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        takeLink(intent)
    }

    private val launcher: (Array<String>) -> Unit = { picker.launch(it) }
    private val launcherMany: (Array<String>) -> Unit = { pickerMany.launch(it) }

    override fun onResume() {
        super.onResume()
        Pickers.launch = launcher
        Pickers.launchMany = launcherMany
    }

    override fun onPause() {
        if (Pickers.launch === launcher) Pickers.launch = null // a newer Activity may already own it
        if (Pickers.launchMany === launcherMany) Pickers.launchMany = null
        super.onPause()
    }

    private fun takeLink(i: Intent?) {
        if (i?.action != Intent.ACTION_SEND) return
        val url = extractUrl(i.getStringExtra(Intent.EXTRA_TEXT) ?: return) ?: return
        app.pendingLink = url
        linkTick++
    }

    private val prefs get() = getSharedPreferences("ui", MODE_PRIVATE)
    private fun markAsked() = prefs.edit().putBoolean("asked_notifications", true).apply()
    private fun needsNotificationPermission() = Build.VERSION.SDK_INT >= 33 && !prefs.getBoolean("asked_notifications", false) &&
        checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
}

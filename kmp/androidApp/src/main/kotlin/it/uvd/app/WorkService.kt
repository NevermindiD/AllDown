package it.uvd.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import it.uvd.app.core.QueueStatus
import it.uvd.app.ui.convert.ConvStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/** Foreground service (type dataSync): keeps downloads and conversions going with the screen off and shows their progress. */
class WorkService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var watcher: Job? = null
    private var wake: PowerManager.WakeLock? = null
    private var wifi: WifiManager.WifiLock? = null
    @Volatile private var lastStartId = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "Download in corso", NotificationManager.IMPORTANCE_LOW),
        )
        wake = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "uvd:work").apply { acquire(6 * 3600_000L) }
        @Suppress("DEPRECATION")
        wifi = getSystemService(WifiManager::class.java).createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "uvd:work").apply { acquire() }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        lastStartId = startId
        startForeground(ID, notification(0, null), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC) // must follow startForegroundService at once
        val app = application as UvdApp
        if (intent?.action == CANCEL) scope.launch { app.ui.value?.let { it.download.cancelAll(); it.convert.cancelAll() } }
        if (watcher == null) watcher = scope.launch {
            val ui = app.ui.filterNotNull().first()
            combine(ui.download.items, ui.convert.items) { d, c ->
                val run = d.filter { !it.item.status.isFinished }
                val conv = c.filter { !it.status.isFinished }
                val pcts = run.filter { it.item.status == QueueStatus.RUNNING }.map { it.item.percent } + conv.mapNotNull { it.percent }
                Triple(run.size + conv.size, pcts.takeIf { it.isNotEmpty() }?.average()?.toInt(), conv.isNotEmpty() && run.isEmpty())
            }.collect { (n, pct, onlyConvert) ->
                if (n == 0) { stopForeground(STOP_FOREGROUND_REMOVE); stopSelfResult(lastStartId) }
                else getSystemService(NotificationManager::class.java).notify(ID, notification(n, pct, onlyConvert))
            }
        }
        return START_NOT_STICKY
    }

    private fun notification(n: Int, pct: Int?, onlyConvert: Boolean = false): Notification {
        val open = PendingIntent.getActivity(this, 0, packageManager.getLaunchIntentForPackage(packageName), PendingIntent.FLAG_IMMUTABLE)
        val cancel = PendingIntent.getService(this, 1, Intent(this, WorkService::class.java).setAction(CANCEL), PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, CHANNEL).setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(if (onlyConvert) "Conversione in corso: $n" else "Download in corso: $n")
            .setOngoing(true).setOnlyAlertOnce(true).setContentIntent(open)
            .setProgress(100, pct ?: 0, pct == null)
            .addAction(0, "Annulla tutto", cancel).build()
    }

    /** Android 15+: the system ends a dataSync service after about 6 hours; the running items say so and can be retried. */
    override fun onTimeout(startId: Int, fgsType: Int) {
        stopForeground(STOP_FOREGROUND_REMOVE)
        val ui = (application as UvdApp).ui.value
        (application as UvdApp).scope.launch { // not our own scope: it dies with the service
            ui?.download?.interruptAll("Interrotto dal sistema dopo 6 ore: premi Riprova.")
            ui?.convert?.cancelAll()
        }
        stopSelfResult(lastStartId)
    }

    override fun onDestroy() {
        scope.cancel()
        wake?.takeIf { it.isHeld }?.release()
        wifi?.takeIf { it.isHeld }?.release()
        super.onDestroy()
    }

    private companion object {
        const val CHANNEL = "work"
        const val ID = 1
        const val CANCEL = "it.uvd.app.CANCEL_ALL"
    }
}

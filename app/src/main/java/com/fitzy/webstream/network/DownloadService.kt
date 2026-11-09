package com.fitzy.webstream.network

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/** Keeps the process alive and shows progress while downloads run. */
class DownloadService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var watcher: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(CHANNEL, "Downloads", NotificationManager.IMPORTANCE_LOW))
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ServiceCompat.startForeground(this, ID, build("Starting download…", -1), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        if (watcher == null) watcher = scope.launch {
            Downloader.tasks.collect { list ->
                val active = list.filter { it.state == DlState.RUNNING || it.state == DlState.QUEUED }
                if (active.isEmpty()) {
                    val nm = getSystemService(NotificationManager::class.java)
                    list.firstOrNull { it.state == DlState.DONE }?.let {
                        nm.notify(ID + 1, NotificationCompat.Builder(this@DownloadService, CHANNEL)
                            .setSmallIcon(android.R.drawable.stat_sys_download_done).setContentTitle("Download complete").setContentText(it.name).setAutoCancel(true).build())
                    }
                    ServiceCompat.stopForeground(this@DownloadService, ServiceCompat.STOP_FOREGROUND_DETACH)
                    stopSelf()
                } else {
                    val running = active.firstOrNull { it.state == DlState.RUNNING }
                    val pct = running?.progress?.takeIf { it >= 0 }?.let { (it * 100).toInt() } ?: -1
                    val text = "${active.size} active" + (running?.let { " · ${it.name}" } ?: "")
                    getSystemService(NotificationManager::class.java).notify(ID, build(text, pct))
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun build(text: String, pct: Int): Notification = NotificationCompat.Builder(this, CHANNEL)
        .setSmallIcon(android.R.drawable.stat_sys_download)
        .setContentTitle("WebStream downloads")
        .setContentText(text)
        .setOngoing(true)
        .setOnlyAlertOnce(true)
        .apply { if (pct >= 0) setProgress(100, pct, false) else setProgress(0, 0, true) }
        .build()

    override fun onDestroy() { scope.cancel(); super.onDestroy() }

    companion object { private const val CHANNEL = "downloads"; private const val ID = 4201 }
}

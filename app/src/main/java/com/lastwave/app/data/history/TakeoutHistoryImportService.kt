package com.lastwave.app.data.history

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import com.lastwave.app.R
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

@AndroidEntryPoint
class TakeoutHistoryImportService : Service() {
    @Inject lateinit var importer: TakeoutHistoryImport
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var watching = false
    private var latestStartId = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        latestStartId = startId
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            getSystemService(NotificationManager::class.java)?.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, getString(R.string.takeout_import_notification_channel), NotificationManager.IMPORTANCE_LOW),
            )
        }
        try {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification(importer.state.value),
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0)
        } catch (_: Exception) {
            importer.cancel()
            stopSelf(startId)
            return START_NOT_STICKY
        }
        if (!watching) {
            watching = true
            scope.launch {
                var lastUpdate = 0L
                importer.state.collect { state ->
                    if (!state.running) {
                        ServiceCompat.stopForeground(this@TakeoutHistoryImportService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                        stopSelf(latestStartId)
                    } else if (SystemClock.elapsedRealtime() - lastUpdate >= 500L) {
                        lastUpdate = SystemClock.elapsedRealtime()
                        val notifications = NotificationManagerCompat.from(this@TakeoutHistoryImportService)
                        if (notifications.areNotificationsEnabled()) {
                            runCatching { notifications.notify(NOTIFICATION_ID, notification(state)) }
                        }
                    }
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        importer.cancel()
        stopSelf(startId)
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun notification(state: TakeoutHistoryImportState) = NotificationCompat.Builder(this, CHANNEL_ID)
        .setSmallIcon(R.drawable.ic_lastwave_logo_mono)
        .setContentTitle(getString(R.string.takeout_import_notification_title))
        .setContentText(getString(R.string.takeout_import_notification_progress, state.processed, state.imported))
        .setProgress(0, 0, true)
        .setContentIntent(packageManager.getLaunchIntentForPackage(packageName)?.let {
            PendingIntent.getActivity(this, 0, it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        })
        .setOngoing(true)
        .setOnlyAlertOnce(true)
        .setPriority(NotificationCompat.PRIORITY_LOW)
        .build()

    private companion object {
        const val CHANNEL_ID = "takeout_history_import"
        const val NOTIFICATION_ID = 8844
    }
}

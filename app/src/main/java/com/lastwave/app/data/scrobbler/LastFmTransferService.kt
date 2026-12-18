package com.lastwave.app.data.scrobbler

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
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

/** Keeps the process alive while [LastFmTransfer] runs, so closing the screen or app doesn't stop it. */
@AndroidEntryPoint
class LastFmTransferService : Service() {
    @Inject lateinit var transfer: LastFmTransfer
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var watching = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            getSystemService(NotificationManager::class.java)?.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Last.fm transfer", NotificationManager.IMPORTANCE_LOW),
            )
        }
        val started = runCatching {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification(transfer.state.value),
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0)
        }.isSuccess
        if (!started) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (!watching) {
            watching = true
            scope.launch {
                transfer.state.collect { state ->
                    if (!state.running) {
                        ServiceCompat.stopForeground(this@LastFmTransferService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                        stopSelf()
                    } else if (NotificationManagerCompat.from(this@LastFmTransferService).areNotificationsEnabled()) {
                        runCatching { NotificationManagerCompat.from(this@LastFmTransferService).notify(NOTIFICATION_ID, notification(state)) }
                    }
                }
            }
        }
        return START_NOT_STICKY
    }

    // Android 15 caps dataSync services at 6 h a day; the transfer must stop before the system kills the app.
    override fun onTimeout(startId: Int, fgsType: Int) {
        transfer.cancel()
        stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun notification(state: LastFmTransferState) = NotificationCompat.Builder(this, CHANNEL_ID)
        .setSmallIcon(R.drawable.ic_launcher_logo)
        .setContentTitle("Transferring Last.fm scrobbles to ListenBrainz")
        .setContentText(state.message)
        .setProgress(state.total, state.imported + state.skipped, state.total == 0)
        .setContentIntent(packageManager.getLaunchIntentForPackage(packageName)?.let {
            PendingIntent.getActivity(this, 0, it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        })
        .setOngoing(true)
        .setOnlyAlertOnce(true)
        .setPriority(NotificationCompat.PRIORITY_LOW)
        .build()

    private companion object {
        const val CHANNEL_ID = "lastfm_transfer"
        const val NOTIFICATION_ID = 8843
    }
}

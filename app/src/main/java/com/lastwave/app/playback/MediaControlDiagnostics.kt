package com.lastwave.app.playback

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.media.AudioManager
import android.media.session.MediaController
import android.media.session.MediaSession
import android.os.Build
import com.lastwave.app.diagnostics.AppLog
import com.lastwave.app.widget.ActiveMediaSessionHolder
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

object MediaControlDiagnostics {
    internal val commandIds = AtomicLong()

    internal fun event(message: String) {
        runCatching {
            // The release journal survives logcat rotation without enabling verbose logging.
            PlaybackDiagnostics.event("Controls", message)
            AppLog.i("LastWaveControls", message)
        }
    }

    internal fun tokenId(token: MediaSession.Token?): String =
        token?.let { Integer.toHexString(it.hashCode()) } ?: "none"

    internal fun label(value: String?): String =
        value?.take(100)?.replace('\n', ' ')?.replace('\r', ' ') ?: "none"

    fun snapshot(context: Context): String = buildString {
        appendLine("controlsDiagnostics=1 pid=${android.os.Process.myPid()}")
        runCatching {
            val token = ActiveMediaSessionHolder.ownToken
            val controller = token?.let { MediaController(context, it) }
            val state = controller?.playbackState
            appendLine("ownSession=${tokenId(token)} package=${controller?.packageName} state=${state?.state} pos=${state?.position} speed=${state?.playbackSpeed} actions=${state?.actions}")
            appendLine("customActions=${state?.customActions?.joinToString { label(it.action) }}")
        }.onFailure { appendLine("sessionSnapshotFailed=${it.javaClass.simpleName}") }
        runCatching {
            val manager = context.getSystemService(NotificationManager::class.java)
            appendLine("notificationsEnabled=${manager?.areNotificationsEnabled()}")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                appendLine("channelImportance=${manager?.getNotificationChannel(CHANNEL_ID)?.importance}")
            }
            val notifications = manager?.activeNotifications?.filter { it.id == NOTIFICATION_ID }.orEmpty()
            appendLine("playbackNotifications=${notifications.size}")
            notifications.forEach { entry ->
                val notification = entry.notification
                @Suppress("DEPRECATION")
                val token = notification.extras?.getParcelable<MediaSession.Token>(Notification.EXTRA_MEDIA_SESSION)
                appendLine("notification id=${entry.id} flags=${notification.flags} token=${tokenId(token)} matchesOwn=${token != null && token == ActiveMediaSessionHolder.ownToken}")
                appendLine("notificationActions=${notification.actions?.size ?: 0} creators=${notification.actions?.map { it.actionIntent?.creatorPackage }?.distinct()}")
            }
        }.onFailure { appendLine("notificationSnapshotFailed=${it.javaClass.simpleName}") }
        runCatching {
            val audio = context.getSystemService(AudioManager::class.java)
            appendLine("musicVolume=${audio?.getStreamVolume(AudioManager.STREAM_MUSIC)} maxVolume=${audio?.getStreamMaxVolume(AudioManager.STREAM_MUSIC)} muted=${audio?.isStreamMute(AudioManager.STREAM_MUSIC)}")
        }.onFailure { appendLine("volumeSnapshotFailed=${it.javaClass.simpleName}") }
    }.trimEnd()
}

internal fun MusicPlaybackService.traceMediaControl(command: String, fromSession: Boolean = true) {
    runCatching {
        val id = MediaControlDiagnostics.commandIds.incrementAndGet()
        // AndroidX only exposes the calling controller while inside its callback.
        val caller = if (fromSession) runCatching {
            mediaSession?.currentControllerInfo?.let { "${it.packageName}/${it.pid}/${it.uid}" }
        }.getOrNull() else null
        MediaControlDiagnostics.event("received id=$id owner=$notificationOwnerId route=${if (fromSession) "session" else "service"} cmd=${MediaControlDiagnostics.label(command)} caller=${MediaControlDiagnostics.label(caller)}")
        traceMediaControlState(id, "before")
        scope.launch {
            delay(750)
            traceMediaControlState(id, "observed-750ms")
        }
    }
}

private fun MusicPlaybackService.traceMediaControlState(id: Long, phase: String) {
    runCatching {
        val state = musicPlayer.state.value
        MediaControlDiagnostics.event("$phase id=$id owner=$notificationOwnerId item=${state.currentIndex}/${state.queue.size} pos=${state.positionMs} playing=${state.isPlaying} buffering=${state.isBuffering} error=${state.error != null} cast=${state.isCasting} repeat=${state.repeatMode} shuffle=${state.shuffleEnabled} liked=${state.current?.let(trackLikeController::isLiked)} volume=${state.appVolume}")
        if (phase == "before") return
        MediaControlDiagnostics.event("session-observed id=$id active=${mediaSession?.isActive} token=${MediaControlDiagnostics.tokenId(platformSessionToken)} state=${ownController?.playbackState?.state} foreground=$isPlaybackForeground destroyed=$isServiceDestroyed")
    }.onFailure { MediaControlDiagnostics.event("snapshot-failed id=$id error=${it.javaClass.simpleName}") }
}

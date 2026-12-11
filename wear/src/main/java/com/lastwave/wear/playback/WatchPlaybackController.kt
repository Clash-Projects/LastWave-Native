package com.lastwave.wear.playback

import android.content.ComponentName
import android.content.Context
import android.media.AudioManager
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.lastwave.core.sync.PlaybackCommand
import com.lastwave.core.sync.WearTrackItem
import com.lastwave.wear.data.WearRepository
import com.lastwave.wear.sync.WearSyncClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

internal class WatchPlaybackController(
    private val context: Context,
    private val repository: WearRepository,
    private val syncClient: WearSyncClient,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    @Volatile private var controllerFuture: ListenableFuture<MediaController>? = null
    @Volatile private var mediaController: MediaController? = null

    fun playTracks(tracks: List<WearTrackItem>, startIndex: Int = 0, positionMs: Long = 0L) {
        if (tracks.isEmpty()) return
        repository.setPlaybackError(null)
        repository.setOutputOnWatch(true)
        if (repository.isPhoneConnected.value) {
            scope.launch {
                withTimeoutOrNull(1_500L) {
                    syncClient.sendCommand(PlaybackCommand(PlaybackCommand.Action.PAUSE))
                }
            }
        }
        scope.launch {
            val controller = connect()
            if (controller == null) {
                Log.w("WatchPlaybackController", "Failed to connect to WearPlaybackService")
                repository.setPlaybackError("Could not start watch playback service")
                return@launch
            }
            val items = tracks.map(WearPlaybackService::buildMediaItem)
            controller.setMediaItems(items, startIndex.coerceIn(items.indices), positionMs.coerceAtLeast(0L))
            controller.prepare()
            controller.play()
        }
    }

    fun pause() = scope.launch { connect()?.pause() }
    fun play() = scope.launch { connect()?.play() }
    fun skipNext() = scope.launch { connect()?.let { if (it.hasNextMediaItem()) it.seekToNextMediaItem() } }
    fun skipPrevious() = scope.launch { connect()?.let { if (it.hasPreviousMediaItem()) it.seekToPreviousMediaItem() } }
    fun seekTo(positionMs: Long) = scope.launch { connect()?.seekTo(positionMs.coerceAtLeast(0L)) }
    fun skipToQueueIndex(index: Int) = scope.launch {
        connect()?.let { controller ->
            if (index in 0 until controller.mediaItemCount) {
                controller.seekToDefaultPosition(index)
                controller.play()
            }
        }
    }

    fun togglePlayPause() = scope.launch {
        connect()?.let { if (it.isPlaying) it.pause() else it.play() }
    }

    fun toggleShuffle() = scope.launch { connect()?.let { it.shuffleModeEnabled = !it.shuffleModeEnabled } }
    fun cycleRepeat() = scope.launch {
        connect()?.let { controller ->
            controller.repeatMode = when (controller.repeatMode) {
                Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ONE
                Player.REPEAT_MODE_ONE -> Player.REPEAT_MODE_ALL
                else -> Player.REPEAT_MODE_OFF
            }
        }
    }

    fun adjustVolume(delta: Float) {
        val audioManager = context.getSystemService(AudioManager::class.java)
        audioManager.adjustStreamVolume(
            AudioManager.STREAM_MUSIC,
            if (delta >= 0f) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER,
            0,
        )
    }

    fun setVolume(fraction: Float) {
        val audioManager = context.getSystemService(AudioManager::class.java)
        audioManager.setStreamVolume(
            AudioManager.STREAM_MUSIC,
            (fraction.coerceIn(0f, 1f) * audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)).toInt(),
            0,
        )
    }

    private suspend fun connect(): MediaController? {
        mediaController?.let { if (it.isConnected) return it }
        return suspendCancellableCoroutine { continuation ->
            val future = MediaController.Builder(
                context,
                SessionToken(context, ComponentName(context, WearPlaybackService::class.java)),
            ).buildAsync()
            controllerFuture = future
            continuation.invokeOnCancellation { MediaController.releaseFuture(future) }
            future.addListener({
                val controller = runCatching { future.get() }.getOrNull()
                mediaController = controller
                if (continuation.isActive) continuation.resume(controller)
                else controller?.release()
            }, ContextCompat.getMainExecutor(context))
        }
    }

    fun release() {
        controllerFuture?.let(MediaController::releaseFuture)
        controllerFuture = null
        mediaController = null
        scope.coroutineContext[kotlinx.coroutines.Job]?.cancel()
    }
}
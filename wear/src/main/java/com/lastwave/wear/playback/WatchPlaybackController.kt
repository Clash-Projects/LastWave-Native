package com.lastwave.wear.playback

import android.content.ComponentName
import android.content.Context
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.lastwave.core.sync.PlaybackCommand
import com.lastwave.core.sync.WearTrackItem
import com.lastwave.wear.data.OutputMode
import com.lastwave.wear.data.WearRepository
import com.lastwave.wear.sync.WearSyncClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

private const val TAG = "WatchPlaybackCtrl"

class WatchPlaybackController(
    private val context: Context,
    private val repository: WearRepository,
    private val syncClient: WearSyncClient,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    @Volatile
    private var controllerFuture: ListenableFuture<MediaController>? = null

    @Volatile
    private var mediaController: MediaController? = null

    private suspend fun getOrConnectController(): MediaController? {
        mediaController?.let { if (it.isConnected) return it }

        return suspendCancellableCoroutine { cont ->
            val token = SessionToken(context, ComponentName(context, WearPlaybackService::class.java))
            val future = MediaController.Builder(context, token).buildAsync()
            controllerFuture = future
            future.addListener(
                {
                    val ctrl = runCatching { future.get() }
                        .onFailure { Log.e(TAG, "Failed to connect MediaController: ${it.message}") }
                        .getOrNull()
                    mediaController = ctrl
                    if (cont.isActive) cont.resume(ctrl)
                },
                ContextCompat.getMainExecutor(context),
            )
        }
    }

    fun playTracks(tracks: List<WearTrackItem>, startIndex: Int = 0) {
        if (tracks.isEmpty()) return
        scope.launch {
            if (repository.isPhoneConnected.value) {
                launch(Dispatchers.IO) {
                    syncClient.sendCommand(PlaybackCommand(action = PlaybackCommand.Action.PAUSE))
                }
            }
            repository.setOutputMode(OutputMode.WATCH)

            val ctrl = getOrConnectController() ?: return@launch
            val items = tracks.map { WearPlaybackService.buildMediaItem(it) }
            val clamped = startIndex.coerceIn(0, items.lastIndex)
            ctrl.setMediaItems(items, clamped, 0L)
            ctrl.prepare()
            ctrl.play()
        }
    }

    fun appendTracks(tracks: List<WearTrackItem>) {
        if (tracks.isEmpty()) return
        scope.launch {
            val ctrl = getOrConnectController() ?: return@launch
            val existingIds = (0 until ctrl.mediaItemCount).map { ctrl.getMediaItemAt(it).mediaId }.toSet()
            val newItems = tracks
                .filter { it.id !in existingIds }
                .map { WearPlaybackService.buildMediaItem(it) }
            if (newItems.isNotEmpty()) {
                ctrl.addMediaItems(newItems)
            }
        }
    }

    fun playTrack(track: WearTrackItem) = playTracks(listOf(track), 0)

    fun togglePlayPause() {
        scope.launch {
            val ctrl = getOrConnectController() ?: return@launch
            if (ctrl.isPlaying) ctrl.pause() else ctrl.play()
        }
    }

    fun play() {
        scope.launch { getOrConnectController()?.play() }
    }

    fun pause() {
        scope.launch { getOrConnectController()?.pause() }
    }

    fun skipNext() {
        scope.launch {
            val ctrl = getOrConnectController() ?: return@launch
            if (ctrl.hasNextMediaItem()) ctrl.seekToNextMediaItem()
        }
    }

    fun skipPrevious() {
        scope.launch {
            val ctrl = getOrConnectController() ?: return@launch
            if (ctrl.hasPreviousMediaItem()) ctrl.seekToPreviousMediaItem()
        }
    }

    fun seekTo(positionMs: Long) {
        scope.launch {
            getOrConnectController()?.seekTo(positionMs.coerceAtLeast(0L))
        }
    }

    fun skipToQueueIndex(index: Int) {
        scope.launch {
            val ctrl = getOrConnectController() ?: return@launch
            if (index in 0 until ctrl.mediaItemCount) {
                ctrl.seekToDefaultPosition(index)
                ctrl.play()
            }
        }
    }

    fun release() {
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controllerFuture = null
        mediaController = null
    }
}

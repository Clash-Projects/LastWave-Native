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
import com.lastwave.core.sync.WearPlaybackState
import com.lastwave.core.sync.WearTrackItem
import com.lastwave.wear.data.WearRepository
import com.lastwave.wear.sync.WearSyncClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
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

    private var queueJob: Job? = null

    /** The playlist the watch plays from, so the phone can go on with it. */
    @Volatile var playlistId: String? = null
        private set

    /** [total] above the number of [tracks] means the rest of the playlist is still on the phone. */
    fun playTracks(
        tracks: List<WearTrackItem>, startIndex: Int = 0, positionMs: Long = 0L, playlistId: String? = null, total: Int = tracks.size,
    ) {
        if (tracks.isEmpty()) return
        this.playlistId = playlistId
        repository.setPlaybackError(null)
        repository.setOutputOnWatch(true)
        if (repository.isPhoneConnected.value) {
            scope.launch {
                withTimeoutOrNull(1_500L) {
                    syncClient.sendCommand(PlaybackCommand(PlaybackCommand.Action.PAUSE))
                }
            }
        }
        queueJob?.cancel()
        queueJob = scope.launch {
            val controller = connect()
            if (controller == null) {
                Log.w("WatchPlaybackController", "Failed to connect to WearPlaybackService")
                repository.setPlaybackError("Could not start watch playback service")
                return@launch
            }
            controller.load(tracks, startIndex, positionMs)
            controller.play()
            if (playlistId != null) loadRest(controller, playlistId, tracks.size, total)
        }
    }

    private fun MediaController.load(tracks: List<WearTrackItem>, startIndex: Int, positionMs: Long) {
        setMediaItems(tracks.map(WearPlaybackService::buildMediaItem), startIndex.coerceIn(tracks.indices), positionMs.coerceAtLeast(0L))
        prepare()
    }

    /** The phone sends playlists in pages. The music starts with the first and the others join the queue as they come. */
    private suspend fun loadRest(controller: MediaController, playlistId: String, first: Int, total: Int) {
        var loaded = first
        while (loaded < minOf(total, MAX_QUEUE) && repository.isPhoneConnected.value) {
            val tracks = repository.playlistTracks.value[playlistId].orEmpty()
            if (tracks.size <= loaded) {
                // Opening the playlist again starts its pages over, so ask from what is there now.
                if (!syncClient.requestPlaylistTracks(playlistId, tracks.size)) return
                withTimeoutOrNull(12_000L) {
                    repository.playlistTracks.first { it[playlistId].orEmpty().size > tracks.size }
                } ?: return
                continue
            }
            controller.addMediaItems(tracks.drop(loaded).map(WearPlaybackService::buildMediaItem))
            loaded = tracks.size
        }
    }

    /** The player with something in it: after the watch closed the app, that is the song it stopped at. */
    private suspend fun ready(): MediaController? {
        val controller = connect() ?: return null
        when {
            controller.mediaItemCount == 0 -> {
                val state = repository.getLatestSnapshot()
                val queue = repository.activeQueue.value
                if (queue.tracks.isNotEmpty()) controller.load(queue.tracks, queue.currentIndex, state.positionMs)
                else state.songId?.let { controller.load(listOf(state.asTrack(it)), 0, state.positionMs) }
            }
            controller.playbackState == Player.STATE_ENDED -> controller.seekToDefaultPosition()
            controller.playbackState == Player.STATE_IDLE -> controller.prepare()
        }
        return controller
    }

    fun pause() = scope.launch { connect()?.pause() }
    fun play() = scope.launch { ready()?.play() }
    fun skipNext() = scope.launch { connect()?.let { if (it.hasNextMediaItem()) it.seekToNextMediaItem() } }
    fun skipPrevious() = scope.launch { connect()?.seekToPrevious() }
    fun seekTo(positionMs: Long) = scope.launch { connect()?.seekTo(positionMs.coerceAtLeast(0L)) }
    fun skipToQueueIndex(index: Int) = scope.launch {
        ready()?.let { controller ->
            if (index in 0 until controller.mediaItemCount) {
                controller.seekToDefaultPosition(index)
                controller.play()
            }
        }
    }

    fun togglePlayPause() = scope.launch {
        val controller = connect() ?: return@launch
        val busy = controller.playWhenReady && controller.playbackState == Player.STATE_BUFFERING
        if (controller.isPlaying || busy) controller.pause() else ready()?.play()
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
        val audio = context.getSystemService(AudioManager::class.java)
        audio.adjustStreamVolume(
            AudioManager.STREAM_MUSIC,
            if (delta >= 0f) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER,
            0,
        )
        repository.setWatchVolume(
            audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1),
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

    private companion object {
        // shortcut: longer playlists stop here, raise it when the queue no longer sits in memory whole
        const val MAX_QUEUE = 500
    }
}

internal fun WearPlaybackState.asTrack(id: String) = WearTrackItem(id, title, artist, album, artworkUrl, durationMs)

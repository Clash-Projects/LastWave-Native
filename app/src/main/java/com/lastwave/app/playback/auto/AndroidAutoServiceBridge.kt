package com.lastwave.app.playback.auto

import android.os.Bundle
import android.support.v4.media.MediaBrowserCompat
import android.support.v4.media.session.PlaybackStateCompat
import androidx.media.MediaBrowserServiceCompat
import androidx.media3.common.Player
import com.lastwave.app.playback.MusicPlaybackService
import com.lastwave.app.playback.MusicPlayerState
import com.lastwave.app.playback.demoteIfIdle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

internal fun MusicPlaybackService.loadAndroidAutoChildren(
    parentId: String,
    result: MediaBrowserServiceCompat.Result<List<MediaBrowserCompat.MediaItem>>,
    options: Bundle?,
) {
    val page = options?.getInt(MediaBrowserCompat.EXTRA_PAGE, 0) ?: 0
    val pageSize = options?.getInt(MediaBrowserCompat.EXTRA_PAGE_SIZE, 50) ?: 50
    val client = currentBrowserInfo
    autoBrowser.load("${client.packageName}|$parentId|$page|$pageSize", result) {
        carLibrary.get().loadChildren(parentId, musicPlayer.state.value, page, pageSize)
    }
}

internal fun MusicPlaybackService.playAndroidAutoMediaId(mediaId: String) = launchAndroidAutoPlayback {
    carLibrary.get().playMediaId(mediaId, musicPlayer)
}

internal fun MusicPlaybackService.playAndroidAutoSearch(query: String, extras: Bundle?) = launchAndroidAutoPlayback {
    carLibrary.get().playSearch(query, extras, musicPlayer)
}

private fun MusicPlaybackService.launchAndroidAutoPlayback(play: suspend () -> Boolean) {
    autoBrowser.activate()
    autoPlaybackJob?.cancel()
    // A controller command can arrive while the app has no activity or started service.
    if (!promoteForPlayback()) return
    autoPlaybackJob = scope.launch {
        try {
            val played = withTimeoutOrNull(15_000L) { play() } ?: false
            if (!played) publishAndroidAutoError(AndroidAutoPlayback.failure(null, "No playable tracks found. Open LastWave on your phone"))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            currentCoroutineContext().ensureActive()
            publishAndroidAutoError(AndroidAutoPlayback.failure(error))
        } finally {
            demoteIfIdle()
        }
    }
}

private fun MusicPlaybackService.publishAndroidAutoError(error: AndroidAutoPlayback.Error) {
    systemStateSignature = ""
    val state = musicPlayer.state.value
    val playback = AndroidAutoPlayback.playbackState(state, state.current?.let { trackLikeController.isLiked(it) } == true)
    mediaSession?.setPlaybackState(
        PlaybackStateCompat.Builder(playback)
            .setState(PlaybackStateCompat.STATE_ERROR, state.positionMs, 0f)
            .setErrorMessage(error.code, error.message)
            .build(),
    )
}

internal fun MusicPlaybackService.publishAndroidAutoSystemState(state: MusicPlayerState) {
    val session = mediaSession ?: return
    val liked = state.current?.let { trackLikeController.isLiked(it) } == true
    val signature = "auto|${state.current}|${state.currentIndex}|${state.queue.hashCode()}|${state.sourceLabel}|" +
        "${state.isPlaying}|${state.isBuffering}|${state.error}|${state.durationMs}|${state.speed}|" +
        "${state.shuffleEnabled}|${state.repeatMode}|$liked|$artworkUrl|" +
        "${state.deckBlendTelemetry.phase}|${state.isCrossfading}|${if (state.isPlaying) 0 else state.positionMs}"
    if (signature == systemStateSignature) return
    systemStateSignature = signature
    runCatching {
        session.setMetadata(android.support.v4.media.MediaMetadataCompat.Builder(
            AndroidAutoPlayback.metadata(this, state, artworkUrl, liked),
        ).apply {
            if (com.lastwave.app.playback.ColorOsLyrics.isSupportedDevice()) {
                putString(com.lastwave.app.playback.ColorOsLyrics.KEY, colorLyrics.payload(state.current, packageName))
            }
        }.build())
        session.setPlaybackState(AndroidAutoPlayback.playbackState(state, liked))
        val queueSignature = "auto|${state.queue.hashCode()}|${state.currentIndex}|${state.sourceLabel}"
        if (queueSignature != sessionQueueSignature) {
            session.setQueue(AndroidAutoPlayback.queue(this, state))
            session.setQueueTitle(state.sourceLabel)
            sessionQueueSignature = queueSignature
        }
        session.setShuffleMode(if (state.shuffleEnabled) PlaybackStateCompat.SHUFFLE_MODE_ALL else PlaybackStateCompat.SHUFFLE_MODE_NONE)
        session.setRepeatMode(when (state.repeatMode) {
            Player.REPEAT_MODE_ONE -> PlaybackStateCompat.REPEAT_MODE_ONE
            Player.REPEAT_MODE_ALL -> PlaybackStateCompat.REPEAT_MODE_ALL
            else -> PlaybackStateCompat.REPEAT_MODE_NONE
        })
    }.onFailure {
        systemStateSignature = ""
        android.util.Log.w("AndroidAuto", "Session publication failed", it)
    }
}

package com.lastwave.app.playback.auto

import android.os.Bundle
import android.support.v4.media.MediaBrowserCompat
import android.support.v4.media.session.PlaybackStateCompat
import androidx.media.MediaBrowserServiceCompat
import androidx.media.utils.MediaConstants
import androidx.media3.common.Player
import com.lastwave.app.playback.MediaType
import com.lastwave.app.playback.MusicPlaybackService
import com.lastwave.app.playback.MusicPlayerState
import com.lastwave.app.playback.carLyric
import com.lastwave.app.playback.carSubtitle
import com.lastwave.app.playback.demoteIfIdle
import com.lastwave.app.playback.loadCarLyrics
import com.lastwave.app.playback.qualityBadgeLabel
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
    // Without a page the car wants the whole list, not the first page of one.
    val page = options?.takeIf { it.containsKey(MediaBrowserCompat.EXTRA_PAGE) }?.getInt(MediaBrowserCompat.EXTRA_PAGE)
    val pageSize = options?.getInt(MediaBrowserCompat.EXTRA_PAGE_SIZE, DEFAULT_PAGE_SIZE) ?: DEFAULT_PAGE_SIZE
    val client = currentBrowserInfo
    val rootLimit = AndroidAutoBrowser.rootLimit(browserRootHints)
    autoBrowser.load("${client.packageName}|$parentId|$page|$pageSize", result) {
        carLibrary.get().loadChildren(parentId, musicPlayer.state.value, page, pageSize, rootLimit)
    }
}

private const val DEFAULT_PAGE_SIZE = 50

internal fun MusicPlaybackService.runAndroidAutoRowAction(
    action: String,
    extras: Bundle?,
    result: MediaBrowserServiceCompat.Result<Bundle>,
) {
    val mediaId = extras?.getString(MediaConstants.EXTRAS_KEY_CUSTOM_BROWSER_ACTION_MEDIA_ITEM_ID)
    if (mediaId == null) {
        result.sendError(null)
        return
    }
    result.detach()
    promoteForPlayback()
    scope.launch {
        val message = try {
            withTimeoutOrNull(PLAY_TIMEOUT_MS) { carLibrary.get().runRowAction(action, mediaId, musicPlayer) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            android.util.Log.w("AndroidAuto", "Row action failed", error)
            null
        } finally {
            demoteIfIdle()
        }
        val answer = Bundle().apply {
            putString(MediaConstants.EXTRAS_KEY_CUSTOM_BROWSER_ACTION_RESULT_MESSAGE, message ?: "That didn't work. Try again")
        }
        runCatching { if (message != null) result.sendResult(answer) else result.sendError(answer) }
    }
}

internal fun MusicPlaybackService.skipInEpisode(byMs: Long) {
    val state = musicPlayer.state.value
    val end = state.durationMs.takeIf { it > 0 } ?: Long.MAX_VALUE
    musicPlayer.seekTo((musicPlayer.currentPositionMs() + byMs).coerceIn(0, end))
}

internal fun MusicPlaybackService.playAndroidAutoMediaId(mediaId: String) = launchAndroidAutoPlayback {
    carLibrary.get().playMediaId(mediaId, musicPlayer)
}

internal fun MusicPlaybackService.playAndroidAutoSearch(query: String, extras: Bundle?) = launchAndroidAutoPlayback {
    carLibrary.get().playSearch(query, extras, musicPlayer)
}

private const val PLAY_TIMEOUT_MS = 20_000L

private fun MusicPlaybackService.launchAndroidAutoPlayback(play: suspend () -> Boolean) {
    autoBrowser.activate()
    autoPlaybackJob?.cancel()
    // A controller command can arrive while the app has no activity or started service.
    if (!promoteForPlayback()) return
    autoPlaybackJob = scope.launch {
        try {
            val played = withTimeoutOrNull(PLAY_TIMEOUT_MS) { play() } ?: false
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
    val playback = AndroidAutoPlayback.playbackState(state, state.current?.let { trackLikeController.isLiked(it) } == true, carLyricsOn, spatialisationOn)
    mediaSession?.setPlaybackState(
        PlaybackStateCompat.Builder(playback)
            .setState(PlaybackStateCompat.STATE_ERROR, state.positionMs, 0f)
            .setErrorMessage(error.code, error.message)
            .build(),
    )
}

internal fun MusicPlaybackService.publishAndroidAutoSystemState(snapshot: MusicPlayerState) {
    val session = mediaSession ?: return
    // With the phone's screen off the snapshot is up to a second old: the car's progress would jump back.
    val state = if (snapshot.isPlaying) snapshot.copy(positionMs = musicPlayer.currentPositionMs()) else snapshot
    val liked = state.current?.let { trackLikeController.isLiked(it) } == true
    if (carLyricsOn) state.current?.takeIf { it.mediaType == MediaType.SONG }?.let { loadCarLyrics(it) }
    val subtitle = state.current?.let { carSubtitle(it.artist, qualityBadgeLabel(state), carLyric(state)) }
    val itemId = carLibrary.get().playingItemId(state.current)
    val signature = "auto|$subtitle|$carLyricsOn|$spatialisationOn|$itemId|${state.current}|${state.currentIndex}|${state.queue.hashCode()}|${state.sourceLabel}|" +
        "${state.isPlaying}|${state.isBuffering}|${state.error}|${state.durationMs}|${state.speed}|" +
        "${state.shuffleEnabled}|${state.repeatMode}|$liked|$artworkUrl|" +
        "${state.deckBlendTelemetry.phase}|${state.isCrossfading}|${if (state.isPlaying) 0 else state.positionMs}"
    if (signature == systemStateSignature) return
    systemStateSignature = signature
    runCatching {
        session.setMetadata(android.support.v4.media.MediaMetadataCompat.Builder(
            AndroidAutoPlayback.metadata(this, state, artworkUrl, liked, subtitle, itemId),
        ).apply {
            if (com.lastwave.app.playback.ColorOsLyrics.isSupportedDevice()) {
                putString(com.lastwave.app.playback.ColorOsLyrics.KEY, colorLyrics.payload(state.current, packageName))
            }
        }.build())
        session.setPlaybackState(AndroidAutoPlayback.playbackState(state, liked, carLyricsOn, spatialisationOn, itemId))
        val queueSignature = "auto|${state.queue.hashCode()}|${state.currentIndex}|${state.sourceLabel}"
        if (queueSignature != sessionQueueSignature) {
            session.setQueue(AndroidAutoPlayback.queue(this, state, artworkUrl))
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

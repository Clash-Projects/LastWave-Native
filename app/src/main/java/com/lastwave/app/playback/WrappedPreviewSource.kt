@file:OptIn(androidx.media3.common.util.UnstableApi::class)

package com.lastwave.app.playback

import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ClippingMediaSource
import com.lastwave.app.data.generate.LocalAudioFormats
import com.lastwave.app.data.wrapped.WrappedPreviewCue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Both decks enter READY on the chosen section, with their playheads parked and their volume at zero. */
internal suspend fun MusicPlayer.prepareWrappedPreview(track: PlayableTrack, cue: WrappedPreviewCue): ExoPlayer {
    val (stream, sources) = withContext(Dispatchers.IO) {
        val resolved = resolvePreviewStream(track)
        resolved to auditionSources(resolved)
    }
    val item = track.toMediaItem(stream)
    val source = sources.createMediaSource(item)
    val deck = buildSilentPlayer(sources = sources)
    try {
        deck.setAudioAttributes(AudioAttributes.DEFAULT, false)
        deck.trackSelectionParameters = deck.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, true)
            .build()
        val duration = stream.durationMs?.takeIf { it > 0 }
            ?: track.durationMs?.takeIf { it > 0 }
            ?: run {
                // Some offline files and imported scrobbles only have a duration after the container opens.
                deck.setMediaSource(source)
                deck.prepare()
                deck.awaitReady()
                deck.duration.takeIf { it > 0 } ?: throw IllegalStateException("Unknown preview duration")
            }
        val localUrl = LocalAudioFormats.importedPathOrNull(stream.url)
        val resolvedTrack = track.copy(
            playbackUrl = localUrl,
            videoId = stream.youtubeCandidate?.videoId ?: track.videoId,
        )
        val analysisKeys = sequence {
            yield(stream.cacheKey)
            // Direct imports reach AutoMix under the queue's original URI.
            if (localUrl != null && LocalAudioFormats.importedPathOrNull(track.playbackUrl) != null) yield(track.mediaIdKey())
            stream.youtubeCandidate?.let { yieldAll(cachedPreviewKeys(it)) }
        }
        val start = cue.startMs(resolvedTrack, duration, analysisKeys).coerceIn(0L, duration - 1)
        val end = (start + WrappedPreviewCue.SECTION_MS).coerceAtMost(duration)
        deck.setMediaSource(ClippingMediaSource(source, start * 1_000L, end * 1_000L))
        deck.repeatMode = Player.REPEAT_MODE_ONE
        deck.prepare()
        deck.awaitReady()
        return deck
    } catch (failure: Throwable) {
        deck.release()
        throw failure
    }
}

private suspend fun ExoPlayer.awaitReady() {
    playerError?.let { throw it }
    if (playbackState == Player.STATE_READY) return
    val ready = CompletableDeferred<Unit>()
    val listener = object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_READY) ready.complete(Unit)
            if (playbackState == Player.STATE_ENDED) ready.completeExceptionally(IllegalStateException("Empty preview"))
        }

        override fun onPlayerError(error: PlaybackException) {
            ready.completeExceptionally(error)
        }
    }
    addListener(listener)
    try {
        ready.await()
    } finally {
        removeListener(listener)
    }
}

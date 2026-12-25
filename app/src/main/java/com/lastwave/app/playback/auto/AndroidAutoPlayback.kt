package com.lastwave.app.playback.auto

import android.content.Context
import android.os.Bundle
import android.support.v4.media.MediaDescriptionCompat
import android.support.v4.media.MediaMetadataCompat
import android.support.v4.media.RatingCompat
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat
import androidx.media.utils.MediaConstants
import com.lastwave.app.R
import com.lastwave.app.playback.ACTION_LYRICS
import com.lastwave.app.playback.MediaType
import com.lastwave.app.playback.MusicPlayerState
import com.lastwave.app.playback.NotificationRepeatAction
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/** Session presentation used only while a car browser is subscribed. */
object AndroidAutoPlayback {
    const val ACTION_SHUFFLE = "com.lastwave.app.playback.SHUFFLE"
    const val ACTION_REWIND = "com.lastwave.app.auto.REWIND"
    const val ACTION_FORWARD = "com.lastwave.app.auto.FORWARD"
    const val ACTION_SPEED = "com.lastwave.app.auto.SPEED"
    const val ACTION_SPATIALISATION = "com.lastwave.app.auto.SPATIALISATION"
    const val REWIND_MS = 15_000L
    const val FORWARD_MS = 30_000L
    const val AUTOMIX_PHASE = "com.lastwave.app.auto.AUTOMIX_PHASE"
    const val CROSSFADE_ACTIVE = "com.lastwave.app.auto.CROSSFADE_ACTIVE"

    data class Error(val code: Int, val message: String)

    fun error(message: String?, offline: Boolean = false): Error? {
        if (message.isNullOrBlank()) return null
        val text = message.lowercase(java.util.Locale.ROOT)
        return when {
            "sign in" in text || "sign-in" in text || "authentication" in text || "login" in text ->
                Error(PlaybackStateCompat.ERROR_CODE_AUTHENTICATION_EXPIRED, "Sign in on your phone")
            "permission" in text || "securityexception" in text || "access denied" in text ->
                Error(PlaybackStateCompat.ERROR_CODE_APP_ERROR, "Allow audio access in LastWave on your phone")
            offline || "internet" in text || "network" in text || "offline" in text ||
                "timeout" in text || "timed out" in text || "unknownhost" in text ->
                Error(PlaybackStateCompat.ERROR_CODE_APP_ERROR, "No internet. Try Downloads or reconnect on your phone")
            "not available" in text || "unavailable" in text || "not found" in text || "no playable" in text ->
                Error(PlaybackStateCompat.ERROR_CODE_APP_ERROR, "No playable tracks. Choose another item or open LastWave on your phone")
            else -> Error(PlaybackStateCompat.ERROR_CODE_APP_ERROR, "Open LastWave on your phone and try again")
        }
    }

    fun failure(cause: Throwable?, fallback: String = "Open LastWave on your phone and try again"): Error {
        val causes = generateSequence(cause) { it.cause }.take(12).toList()
        return when {
            causes.any { it is SecurityException } -> error("permission")!!
            causes.any { it is UnknownHostException || it is SocketTimeoutException } -> error("network")!!
            else -> error(causes.mapNotNull { it.message }.joinToString(" ").ifBlank { fallback })!!
        }
    }

    fun stateOf(state: MusicPlayerState): Int = when {
        !state.error.isNullOrBlank() -> PlaybackStateCompat.STATE_ERROR
        state.isBuffering -> PlaybackStateCompat.STATE_BUFFERING
        state.isPlaying -> PlaybackStateCompat.STATE_PLAYING
        state.current != null -> PlaybackStateCompat.STATE_PAUSED
        else -> PlaybackStateCompat.STATE_NONE
    }

    /** [itemId] is the browse row the song was started from, so the car can mark it as playing. */
    fun playbackState(
        state: MusicPlayerState,
        isLiked: Boolean,
        lyricsOn: Boolean = false,
        spatialOn: Boolean = false,
        itemId: String? = null,
    ): PlaybackStateCompat =
        PlaybackStateCompat.Builder()
            .setActions(
                PlaybackStateCompat.ACTION_PLAY or PlaybackStateCompat.ACTION_PAUSE or
                    PlaybackStateCompat.ACTION_PLAY_PAUSE or PlaybackStateCompat.ACTION_STOP or
                    PlaybackStateCompat.ACTION_PLAY_FROM_MEDIA_ID or PlaybackStateCompat.ACTION_PLAY_FROM_SEARCH or
                    PlaybackStateCompat.ACTION_SKIP_TO_NEXT or PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS or
                    PlaybackStateCompat.ACTION_SKIP_TO_QUEUE_ITEM or PlaybackStateCompat.ACTION_SEEK_TO or
                    PlaybackStateCompat.ACTION_SET_SHUFFLE_MODE or PlaybackStateCompat.ACTION_SET_REPEAT_MODE or
                    PlaybackStateCompat.ACTION_SET_RATING,
            )
            .apply {
                if (state.current?.mediaType == MediaType.PODCAST_EPISODE) {
                    addCustomAction(ACTION_REWIND, "Back 15 seconds", R.drawable.ic_auto_rewind)
                    addCustomAction(ACTION_FORWARD, "Forward 30 seconds", R.drawable.ic_auto_forward)
                    addCustomAction(ACTION_SPEED, "Speed ${state.speed}x", R.drawable.ic_auto_speed)
                } else if (state.current != null) {
                    NotificationRepeatAction.buildCustomLayout(isLiked, state.repeatMode).forEach {
                        addCustomAction(it.action, it.name, it.iconRes)
                    }
                    addCustomAction(
                        ACTION_SHUFFLE,
                        if (state.shuffleEnabled) "Shuffle on" else "Shuffle off",
                        if (state.shuffleEnabled) R.drawable.ic_widget_shuffle else R.drawable.ic_auto_shuffle_off,
                    )
                    addCustomAction(
                        ACTION_LYRICS,
                        if (lyricsOn) "Lyrics on" else "Lyrics off",
                        if (lyricsOn) R.drawable.ic_auto_lyrics else R.drawable.ic_auto_lyrics_off,
                    )
                    // Last, so a car with room for only four buttons drops this one.
                    addCustomAction(
                        ACTION_SPATIALISATION,
                        if (spatialOn) "Spatialisation on" else "Spatialisation off",
                        if (spatialOn) R.drawable.ic_auto_spatial else R.drawable.ic_auto_spatial_off,
                    )
                }
                error(state.error)?.let { setErrorMessage(it.code, it.message) }
            }
            .setExtras(Bundle().apply {
                putString(AUTOMIX_PHASE, state.deckBlendTelemetry.phase.name)
                putBoolean(CROSSFADE_ACTIVE, state.isCrossfading)
                itemId?.let { putString(MediaConstants.PLAYBACK_STATE_EXTRAS_KEY_MEDIA_ID, it) }
            })
            .setActiveQueueItemId(
                state.currentIndex.toLong().takeIf { state.currentIndex in state.queue.indices }
                    ?: android.support.v4.media.session.MediaSessionCompat.QueueItem.UNKNOWN_ID.toLong(),
            )
            .setBufferedPosition(state.bufferedPositionMs.coerceAtLeast(0))
            .setState(
                stateOf(state),
                state.positionMs.coerceAtLeast(0),
                if (state.isPlaying && state.error.isNullOrBlank()) state.speed else 0f,
            )
            .build()

    /** [subtitle] is the line under the title: artist and quality, or the lyric being sung. */
    fun metadata(
        context: Context,
        state: MusicPlayerState,
        artworkUrl: String?,
        isLiked: Boolean,
        subtitle: String? = null,
        itemId: String? = null,
    ): MediaMetadataCompat {
        val track = state.current
        val artwork = AndroidAutoArtworkProvider.uriFor(context, artworkUrl ?: track?.artworkUrl)?.toString()
        return MediaMetadataCompat.Builder()
            .putString(MediaMetadataCompat.METADATA_KEY_MEDIA_ID, track?.let {
                "${state.currentIndex}:${it.videoId.orEmpty()}:${it.title}:${it.artist}"
            }.orEmpty())
            .putString(MediaMetadataCompat.METADATA_KEY_TITLE, track?.title.orEmpty())
            .putString(MediaMetadataCompat.METADATA_KEY_ARTIST, track?.artist.orEmpty())
            .putString(MediaMetadataCompat.METADATA_KEY_ALBUM, track?.album.orEmpty())
            .putLong(MediaMetadataCompat.METADATA_KEY_DURATION, state.durationMs.coerceAtLeast(0))
            .putRating(MediaMetadataCompat.METADATA_KEY_RATING, RatingCompat.newHeartRating(isLiked))
            // The car fills its own like button from this one.
            .putRating(MediaMetadataCompat.METADATA_KEY_USER_RATING, RatingCompat.newHeartRating(isLiked))
            .apply {
                if (track != null && subtitle != null) {
                    putString(MediaMetadataCompat.METADATA_KEY_DISPLAY_TITLE, track.title)
                    putString(MediaMetadataCompat.METADATA_KEY_DISPLAY_SUBTITLE, subtitle)
                    putString(MediaMetadataCompat.METADATA_KEY_DISPLAY_DESCRIPTION, track.album.orEmpty())
                }
                itemId?.let { putString(MediaConstants.METADATA_KEY_CONTENT_ID, it) }
                if (artwork != null) {
                    putString(MediaMetadataCompat.METADATA_KEY_DISPLAY_ICON_URI, artwork)
                    putString(MediaMetadataCompat.METADATA_KEY_ALBUM_ART_URI, artwork)
                    putString(MediaMetadataCompat.METADATA_KEY_ART_URI, artwork)
                }
            }
            .build()
    }

    fun queue(context: Context, state: MusicPlayerState, artworkUrl: String? = null): List<MediaSessionCompat.QueueItem> =
        queueWindow(state.queue.size, state.currentIndex).map { index ->
            val track = state.queue[index]
            val art = AndroidAutoArtworkProvider.uriFor(
                context,
                if (index == state.currentIndex) artworkUrl ?: track.artworkUrl else track.artworkUrl,
            )
            MediaSessionCompat.QueueItem(
                MediaDescriptionCompat.Builder()
                    .setMediaId("queue:$index")
                    .setTitle(track.title)
                    .setSubtitle(track.artist)
                    .setDescription(track.album)
                    .setIconUri(art)
                    .build(),
                index.toLong(),
            )
        }

    fun queueWindow(size: Int, currentIndex: Int): IntRange {
        if (size <= 0) return IntRange.EMPTY
        val current = currentIndex.coerceIn(0, size - 1)
        val start = (current - 50).coerceAtLeast(0).coerceAtMost((size - 100).coerceAtLeast(0))
        return start until minOf(size, start + 100)
    }
}

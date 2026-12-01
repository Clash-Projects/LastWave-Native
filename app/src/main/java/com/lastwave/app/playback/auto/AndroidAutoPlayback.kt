package com.lastwave.app.playback.auto

import android.os.Bundle
import android.support.v4.media.session.PlaybackStateCompat
import com.lastwave.app.R
import com.lastwave.app.playback.MusicPlayerState
import com.lastwave.app.playback.NotificationRepeatAction
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/** Session presentation used only while a car browser is subscribed. */
object AndroidAutoPlayback {
    const val ACTION_SHUFFLE = "com.lastwave.app.playback.SHUFFLE"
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

    fun playbackState(state: MusicPlayerState, isLiked: Boolean): PlaybackStateCompat =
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
                if (state.current != null) {
                    NotificationRepeatAction.buildCustomLayout(isLiked, state.repeatMode).forEach {
                        addCustomAction(it.action, it.name, it.iconRes)
                    }
                    addCustomAction(
                        ACTION_SHUFFLE,
                        if (state.shuffleEnabled) "Shuffle on" else "Shuffle off",
                        R.drawable.ic_widget_shuffle,
                    )
                }
                error(state.error)?.let { setErrorMessage(it.code, it.message) }
            }
            .setExtras(Bundle().apply {
                putString(AUTOMIX_PHASE, state.deckBlendTelemetry.phase.name)
                putBoolean(CROSSFADE_ACTIVE, state.isCrossfading)
            })
            .setActiveQueueItemId(
                state.currentIndex.takeIf { it in state.queue.indices }?.toLong()
                    ?: android.support.v4.media.session.MediaSessionCompat.QueueItem.UNKNOWN_ID,
            )
            .setBufferedPosition(state.bufferedPositionMs.coerceAtLeast(0))
            .setState(
                stateOf(state),
                state.positionMs.coerceAtLeast(0),
                if (state.isPlaying && state.error.isNullOrBlank()) state.speed else 0f,
            )
            .build()

    fun queueWindow(size: Int, currentIndex: Int): IntRange {
        if (size <= 0) return IntRange.EMPTY
        val current = currentIndex.coerceIn(0, size - 1)
        val start = (current - 50).coerceAtLeast(0).coerceAtMost((size - 100).coerceAtLeast(0))
        return start until minOf(size, start + 100)
    }
}

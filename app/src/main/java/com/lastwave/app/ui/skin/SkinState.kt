package com.lastwave.app.ui.skin

import androidx.media3.common.Player
import com.lastwave.app.data.skin.SkinElement
import com.lastwave.app.playback.MusicPlayerState
import com.lastwave.app.playback.PlayableTrack
import com.lastwave.app.playback.qualityBadgeText
import com.lastwave.app.playback.qualityTitle
import com.lastwave.app.playback.songQualityLabel
import com.lastwave.app.ui.player.LyricsUiState

/** Whether [element] shows now: its group is open and its conditions hold. */
internal fun SkinPage.shows(element: SkinElement): Boolean =
    (element.group == null || isVisible(element)) && element.conditions.all { condition -> condition.holds { state(it) } }

/** What a condition's name means right now; null for a name nobody knows, which counts as off. */
internal fun SkinPage.state(name: String): String? = when (name) {
    "lyrics" -> (lyrics?.state as? LyricsUiState.Success)?.let { found ->
        !found.isInstrumental && (found.lines.any { it.text.isNotBlank() } || !found.plainLyrics.isNullOrBlank())
    }.toString()
    "landscape" -> landscape.toString()
    "liked" -> isLiked.toString()
    "hasnext" -> (nextTrack() != null).toString()
    "singing" -> facts?.singing?.value?.toString()
    // Always so with a song: older versions do not know the name, which hides a badge they could not fill.
    "quality" -> "true"
    "bestpart" -> (facts?.bestPart != null).toString()
    "genres" -> facts?.genre?.isNotBlank()?.toString()
    else -> if (name.startsWith("$")) skin.values[name.removePrefix("$")] else playerState(name, state)
}

internal fun playerState(name: String, state: MusicPlayerState): String? = when (name) {
    "playing" -> state.isPlaying
    "paused" -> !state.isPlaying
    "buffering" -> state.isBuffering
    "shuffle" -> state.shuffleEnabled
    "repeat" -> state.repeatMode != Player.REPEAT_MODE_OFF
    "repeatone" -> state.repeatMode == Player.REPEAT_MODE_ONE
    "hasprevious" -> state.queue.size > 1 &&
        (state.currentIndex > 0 || state.shuffleEnabled || state.repeatMode == Player.REPEAT_MODE_ALL)
    "lossless" -> state.isLossless
    "muted" -> state.appVolume <= MUTED
    "sleeptimer" -> state.sleepTimerRemainingMs != null
    "casting" -> state.isCasting
    else -> null
}?.toString()

/** Only worked out for a page that shows it: under shuffle it asks the player. */
internal fun SkinPage.nextTrack(): PlayableTrack? = state.queue.getOrNull(
    when {
        state.queue.size < 2 -> -1
        state.shuffleEnabled -> player.peekUpcomingIndices(1).firstOrNull() ?: -1
        state.currentIndex < state.queue.lastIndex -> state.currentIndex + 1
        state.repeatMode == Player.REPEAT_MODE_ALL -> 0
        else -> -1
    },
)

/** Null under shuffle, where going back follows what was heard and not the list. */
private fun previousTrack(state: MusicPlayerState): PlayableTrack? =
    if (state.shuffleEnabled) null else state.queue.getOrNull(state.currentIndex - 1)

/** Text tokens the player's state answers on its own; null for a token it does not know. */
internal fun stateToken(token: String, state: MusicPlayerState, next: () -> PlayableTrack?): String? = when (token) {
    "nexttitle" -> next()?.title.orEmpty()
    "nextartist" -> next()?.artist.orEmpty()
    "previoustitle" -> previousTrack(state)?.title.orEmpty()
    "previousartist" -> previousTrack(state)?.artist.orEmpty()
    "queueleft" -> "${(state.queue.size - state.currentIndex - 1).coerceAtLeast(0)}"
    "quality" -> state.qualitySwitch?.words
        ?: qualityBadgeText(qualityTitle(state.audioCodec, state.isLossless, state.samplingRateKHz, state.bitDepth), songQualityLabel(state))
    "qualityname" -> state.qualitySwitch?.title ?: qualityTitle(state.audioCodec, state.isLossless, state.samplingRateKHz, state.bitDepth)
    "qualityformat" -> songQualityLabel(state)
    "bitrate" -> state.bitrateKbps?.toString().orEmpty()
    "samplerate" -> state.samplingRateKHz?.toString()?.removeSuffix(".0").orEmpty()
    "bitdepth" -> state.bitDepth?.toString().orEmpty()
    "volume" -> "${(state.appVolume * 100).toInt()}"
    "speed" -> state.speed.toString().removeSuffix(".0")
    "sleep" -> state.sleepTimerRemainingMs?.let { minutes(it / 1000) }.orEmpty()
    else -> null
}

/** Under this the app's own volume slider shows as muted. */
internal const val MUTED = 0.001f

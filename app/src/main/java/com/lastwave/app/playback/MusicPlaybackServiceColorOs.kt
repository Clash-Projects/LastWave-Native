package com.lastwave.app.playback

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

internal fun MusicPlaybackService.prepareColorOsLyrics(state: MusicPlayerState) {
    if (!ColorOsLyrics.isSupportedDevice()) return
    val token = colorLyrics.select(state.current)
    if (token == colorLyricsToken) return
    colorLyricsToken = token
    colorLyricsJob?.cancel()
    systemStateSignature = ""
    val track = state.current ?: return
    token ?: return
    colorLyricsJob = scope.launch {
        fun publish(lrc: String?) {
            // Check the live track too: its state collector may not have run yet.
            if (colorLyrics.select(musicPlayer.state.value.current) != token) return
            if (!colorLyrics.accept(token, lrc)) return
            systemStateSignature = ""
            publishSystemState(musicPlayer.state.value)
        }
        var screenLyrics = false
        launch {
            val fetched = fetchOriginOsLrc(track)
            currentCoroutineContext().ensureActive()
            if (!screenLyrics) publish(fetched)
        }
        colorOsPlayerLyrics(track).collectLatest { lrc ->
            screenLyrics = true
            publish(lrc)
        }
    }
}

// StateFlow's current value may already contain the user's chosen lyrics.
internal fun colorOsPlayerLyrics(
    track: PlayableTrack,
    lyrics: Flow<OriginOsMusicCard.PlayerLyrics?> = OriginOsMusicCard.playerLyrics,
): Flow<String?> = lyrics
    .filter { it?.trackKey == OriginOsMusicCard.trackKeyOf(track) && it.lines.isNotEmpty() }
    .map { ColorOsLyrics.lrcOf(requireNotNull(it).lines) }

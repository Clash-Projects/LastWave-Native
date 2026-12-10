package com.lastwave.app.playback

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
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
        OriginOsMusicCard.playerLyrics.drop(1).collectLatest { player ->
            if (player?.trackKey != OriginOsMusicCard.trackKeyOf(track)) return@collectLatest
            screenLyrics = true
            publish(ColorOsLyrics.lrcOf(player.lines))
        }
    }
}

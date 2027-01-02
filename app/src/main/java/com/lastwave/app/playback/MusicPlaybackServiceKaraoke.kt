package com.lastwave.app.playback

import android.os.PowerManager
import android.os.SystemClock
import com.lastwave.app.data.lyrics.EstimatedWordTimings
import com.lastwave.app.data.lyrics.LyricLine
import com.lastwave.app.ui.player.normalizeWordSpacing
import com.lastwave.app.widget.wave.WaveLyricSheet
import com.lastwave.app.widget.wave.WaveLyrics
import com.lastwave.app.widget.wave.WaveWidgetUpdater
import com.lastwave.app.widget.wave.waveTrackId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val PROGRESS_PUSH_MS = 6_000L
private const val SCREEN_OFF_CHECK_MS = 500L

/** Loads the song's lyrics and sends the line being sung, but only while a karaoke widget is placed. */
internal fun MusicPlaybackService.followKaraokeWidgets() {
    scope.launch {
        val wordFlags = settingsPreferences.settings
            .map { it.wordByWordLyrics to (it.wordByWordLyrics && it.estimatedWordByWordLyrics) }
            .distinctUntilChanged()
        combine(
            WaveLyrics.placed,
            musicPlayer.state.map { it.current }.distinctUntilChanged(),
            wordFlags,
        ) { placed, track, flags -> track.takeIf { placed } to flags }.collectLatest { (track, flags) ->
            if (track?.mediaType != MediaType.SONG) {
                WaveLyrics.song.value = null
                return@collectLatest
            }
            coroutineScope {
                launch { loadKaraoke(track, wordByWord = flags.first, estimate = flags.second) }
                combine(
                    WaveLyrics.song,
                    musicPlayer.state.map { it.isPlaying to it.speed }.distinctUntilChanged(),
                ) { song, (playing, speed) -> song?.sheet?.takeIf { playing } to speed }
                    .collectLatest { (sheet, speed) -> if (sheet != null) playKaraoke(sheet, speed) }
            }
        }
    }
}

/** The lyrics the player's screen shows win: they come from the source the user picked for this song. */
private suspend fun MusicPlaybackService.loadKaraoke(track: PlayableTrack, wordByWord: Boolean, estimate: Boolean): Unit = coroutineScope {
    val trackId = track.waveTrackId()
    val key = OriginOsMusicCard.trackKeyOf(track)
    if (WaveLyrics.song.value?.trackId != trackId) WaveLyrics.song.value = null
    var fromPlayer = false
    suspend fun show(lines: List<LyricLine>) {
        val sheet = withContext(Dispatchers.Default) { WaveLyricSheet.of(lines) }
        val wasShowing = WaveLyrics.song.value != null
        WaveLyrics.song.value = sheet?.let { WaveLyrics.Song(trackId, it) }
        // Nothing else redraws the widget soon, so the launcher would go on playing the old line.
        if (sheet == null && wasShowing) WaveWidgetUpdater.requestRefresh(applicationContext)
    }
    launch {
        if (OriginOsMusicCard.playerLyrics.value?.trackKey == key) return@launch
        val fetched = fetchSyncedLines(track, wordByWord) ?: return@launch
        val timed = withContext(Dispatchers.Default) {
            val lines = normalizeWordSpacing(fetched)
            if (estimate) EstimatedWordTimings.estimateWordTimings(lines) else lines
        }
        if (!fromPlayer) show(timed)
    }
    OriginOsMusicCard.playerLyrics.collect { player ->
        if (player?.trackKey == key) {
            fromPlayer = true
            show(player.lines)
        }
    }
}

private suspend fun MusicPlaybackService.playKaraoke(sheet: WaveLyricSheet, speed: Float) {
    val power = getSystemService(PowerManager::class.java)
    var shownIndex: Int? = null
    var wasMoving = false
    var pushedAt = 0L
    while (true) {
        if (!power.isInteractive) {
            // The launcher stops with the screen, so its line is old by the time it is back on.
            shownIndex = null
            delay(SCREEN_OFF_CHECK_MS)
            continue
        }
        WaveLyrics.setClock(musicPlayer.currentPositionMs() + carLyricsOffsetMs, speed)
        val position = WaveLyrics.positionMs()
        val index = sheet.indexAt(position)
        val moving = sheet.lines.getOrNull(index)?.isMoving(position) == true
        val now = SystemClock.elapsedRealtime()
        // One more push after the last word: it replaces the moving frames with the finished line.
        if (index != shownIndex || moving || wasMoving || now - pushedAt >= PROGRESS_PUSH_MS) {
            WaveWidgetUpdater.tickKaraoke(this)
            shownIndex = index
            wasMoving = moving
            pushedAt = now
        }
        delay(sheet.waitMs(WaveLyrics.positionMs(), speed))
    }
}

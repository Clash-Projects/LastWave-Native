package com.lastwave.app.widget.wave

import android.os.SystemClock
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.flow.MutableStateFlow

/** What the karaoke widgets follow while the player runs. Kept in memory only: without a player nothing is sung. */
internal object WaveLyrics {
    data class Song(val trackId: String, val sheet: WaveLyricSheet)

    private data class Clock(val positionMs: Long, val atMs: Long, val speed: Float)

    const val CONTROLS_MS = 5_000L

    /** The launcher needs about this long to draw what it is sent. */
    private const val SHOW_AHEAD_MS = 80L

    val song = MutableStateFlow<Song?>(null)

    /** Whether a karaoke widget is on the home screen, so nothing is fetched for nobody. */
    val placed = MutableStateFlow(false)

    @Volatile
    private var clock = Clock(0L, 0L, 1f)
    private val controlsUntil = ConcurrentHashMap<Int, Long>()

    fun setClock(positionMs: Long, speed: Float) {
        clock = Clock(positionMs, SystemClock.elapsedRealtime(), speed)
    }

    /** Where the song will be once an update sent now is on screen. */
    fun positionMs(): Long = clock.let {
        it.positionMs + ((SystemClock.elapsedRealtime() - it.atMs + SHOW_AHEAD_MS) * it.speed).toLong()
    }

    val speed: Float get() = clock.speed

    fun sheetFor(state: WaveWidgetState): WaveLyricSheet? =
        song.value?.takeIf { state.isPlaying && state.hasTrack && it.trackId == state.trackId }?.sheet

    fun lyricsShown(widgetId: Int, state: WaveWidgetState): Boolean = sheetFor(state) != null && !controlsShown(widgetId)

    private fun controlsShown(widgetId: Int) = (controlsUntil[widgetId] ?: 0L) > SystemClock.elapsedRealtime()

    fun toggleControls(widgetId: Int) {
        if (controlsShown(widgetId)) controlsUntil.remove(widgetId) else showControls(widgetId)
    }

    /** A button tap keeps open controls open. Returns whether they were. */
    fun keepControls(widgetId: Int): Boolean = controlsShown(widgetId).also { if (it) showControls(widgetId) }

    private fun showControls(widgetId: Int) {
        controlsUntil[widgetId] = SystemClock.elapsedRealtime() + CONTROLS_MS
    }
}

package com.lastwave.app.playback.rhythm

import android.os.SystemClock
import com.lastwave.app.playback.haptics.HapticPulseListener
import kotlin.math.exp
import kotlin.math.max

/**
 * Beat envelope for the beat-synced fluid background: follows the rhythm level
 * (bass and mid hits) from the sink's [com.lastwave.app.playback.haptics.MusicHapticsAnalyzer],
 * so the artwork swells with every hit and settles between them.
 * Discrete kick triggers missed hits and re-fired on 808 rolls.
 */
object FluidRhythmEngine : HapticPulseListener {

    // Lyra Player's rhythm.attack_ms / rhythm.release_ms: soft swell, slow settle.
    private const val ATTACK_MS = 35f
    private const val RELEASE_MS = 180f

    @Volatile
    var currentRhythmValue: Float = 0f
        private set

    @Volatile
    var isEnabled: Boolean = false

    // Only the playing deck's sink may feed levels: the crossfade standby sent
    // zeros 8x a second that cut swells short mid-beat.
    @Volatile
    var liveSink: com.lastwave.app.playback.NativeProcessingAudioSink? = null

    // PCM is analysed when it enters the sink, a whole AudioTrack buffer (2.7 s
    // on a tablet) before it is heard. Levels wait here as (due uptime ms,
    // level) until they are audible.
    private val pendingLevels = ArrayDeque<Pair<Long, Float>>()
    private var target = 0f

    /** Set while a skin draws a visualizer. */
    @Volatile
    override var wantsSpectrum: Boolean = false

    private val pendingBands = ArrayDeque<Pair<Long, FloatArray>>()
    private var bandTarget = FloatArray(SpectrumBands.COUNT)

    /** Smoothed bands for drawing; written by [tick], so only read them on the UI thread. */
    val bands = FloatArray(SpectrumBands.COUNT)

    override fun onSpectrum(bands: FloatArray, leadTimeMs: Long) {
        synchronized(pendingLevels) { pendingBands.addLast(SystemClock.uptimeMillis() + leadTimeMs to bands) }
    }

    override fun onHapticPulse(
        bassEnergy: Float,
        vocalEnergy: Float,
        isKick: Boolean,
        isSharpTransient: Boolean,
        leadTimeMs: Long,
    ) = Unit

    override fun onRhythmLevel(level: Float, leadTimeMs: Long) {
        synchronized(pendingLevels) { pendingLevels.addLast(SystemClock.uptimeMillis() + leadTimeMs to level) }
    }

    override fun onAnalysisFlushed() = synchronized(pendingLevels) {
        pendingLevels.clear()
        pendingBands.clear()
    }

    /** Advanced every animation frame by the UI. */
    fun tick(dtSeconds: Float, isPlaying: Boolean): Float {
        val dtMs = (dtSeconds * 1000f).coerceIn(1f, 100f)
        if (!isEnabled || !isPlaying) {
            onAnalysisFlushed()
            target = 0f
            bandTarget.fill(0f)
        } else {
            val now = SystemClock.uptimeMillis()
            synchronized(pendingLevels) {
                // Several 10 ms windows come due per frame: keep the loudest so no hit is skipped.
                var due = -1f
                while (pendingLevels.isNotEmpty() && pendingLevels.first().first <= now) {
                    due = max(due, pendingLevels.removeFirst().second)
                }
                if (due >= 0f) target = due
                while (pendingBands.isNotEmpty() && pendingBands.first().first <= now) {
                    bandTarget = pendingBands.removeFirst().second
                }
            }
        }
        val tau = if (target > currentRhythmValue) ATTACK_MS else RELEASE_MS
        currentRhythmValue = (currentRhythmValue + (target - currentRhythmValue) * (1f - exp(-dtMs / tau)))
            .coerceIn(0f, 1f)
        val fall = exp(-dtMs / RELEASE_MS)
        for (i in bands.indices) bands[i] = max(bandTarget[i], bands[i] * fall)
        return currentRhythmValue
    }
}

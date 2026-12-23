package com.lastwave.app.data.sound

import com.lastwave.app.playback.CrossfadeShape
import com.lastwave.app.playback.automix.api.AutoMixSettings
import com.lastwave.app.playback.automix.api.TransitionDurationMode
import kotlin.math.roundToInt

/** A plain number, or one of the module's controls. */
class SoundNumber(private val fixed: Float, private val control: SoundControl? = null) {
    fun at(values: Map<String, Float>): Float = control?.let { it.number(values[it.id] ?: it.default) } ?: fixed
}

/**
 * How a module wants songs to meet. It only adjusts: whether crossfade or
 * AutoMix is on stays the listener's choice, and anything left null stays
 * as they set it.
 */
class SoundTransitions(
    private val crossfadeSeconds: SoundNumber? = null,
    /** One, or one for each option of [crossfadeCurve]. */
    private val crossfadeShapes: List<CrossfadeShape> = emptyList(),
    private val crossfadeCurve: SoundControl? = null,
    private val autoMixSeconds: SoundNumber? = null,
    private val bassSwap: SoundNumber? = null,
    private val beatMatch: SoundNumber? = null,
) {
    /** The same range as the setting in the app. */
    fun crossfadeMs(values: Map<String, Float>): Long? = crossfadeSeconds?.let { (it.at(values).coerceIn(1f, 12f) * 1000).toLong() }

    fun crossfadeShape(values: Map<String, Float>): CrossfadeShape? =
        crossfadeShapes.getOrNull(crossfadeCurve?.let { (values[it.id] ?: it.default).roundToInt() } ?: 0)

    fun applyTo(settings: AutoMixSettings, values: Map<String, Float>): AutoMixSettings = settings.copy(
        durationMode = if (autoMixSeconds != null) TransitionDurationMode.MANUAL else settings.durationMode,
        targetDurationSeconds = autoMixSeconds?.at(values)?.roundToInt()?.coerceIn(4, 30) ?: settings.targetDurationSeconds,
        spectralFilterSweepsEnabled = bassSwap?.let { it.at(values) >= 0.5f } ?: settings.spectralFilterSweepsEnabled,
        beatMatchEnabled = beatMatch?.let { it.at(values) >= 0.5f } ?: settings.beatMatchEnabled,
    )
}

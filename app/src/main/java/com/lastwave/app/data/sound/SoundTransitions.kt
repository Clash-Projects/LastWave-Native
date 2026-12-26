package com.lastwave.app.data.sound

import com.lastwave.app.playback.CrossfadeShape
import com.lastwave.app.playback.automix.api.AutoMixSettings
import com.lastwave.app.playback.automix.api.TransitionDurationMode
import kotlin.math.roundToInt

/** A plain number, or one of the module's controls. */
class SoundNumber(private val fixed: Float, private val control: SoundControl? = null) {
    val value: Float get() = control?.number ?: fixed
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
    val crossfadeMs: Long? get() = crossfadeSeconds?.let { (it.value.coerceIn(1f, 12f) * 1000).toLong() }

    val crossfadeShape: CrossfadeShape? get() = crossfadeShapes.getOrNull(crossfadeCurve?.default?.roundToInt() ?: 0)

    fun applyTo(settings: AutoMixSettings): AutoMixSettings = settings.copy(
        durationMode = if (autoMixSeconds != null) TransitionDurationMode.MANUAL else settings.durationMode,
        targetDurationSeconds = autoMixSeconds?.value?.roundToInt()?.coerceIn(4, 30) ?: settings.targetDurationSeconds,
        spectralFilterSweepsEnabled = bassSwap?.let { it.value >= 0.5f } ?: settings.spectralFilterSweepsEnabled,
        beatMatchEnabled = beatMatch?.let { it.value >= 0.5f } ?: settings.beatMatchEnabled,
    )
}

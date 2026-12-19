package com.lastwave.app.ui.wrapped.animation

import androidx.compose.animation.core.Easing
import kotlin.math.abs

/**
 * Pure deterministic helpers mapping monotonic active elapsed time to animation
 * progress/phases so holding the screen freezes every animation mid-frame.
 */
object WrappedTimeMath {

    fun finiteProgress(
        elapsedMs: Long,
        durationMs: Long,
        easing: Easing,
        delayMs: Long = 0L,
        animated: Boolean = true,
    ): Float {
        if (!animated) return 1f
        if (durationMs <= 0L) return if (elapsedMs >= delayMs) 1f else 0f
        val active = elapsedMs - delayMs
        if (active <= 0L) return 0f
        if (active >= durationMs) return 1f
        val raw = active.toFloat() / durationMs.toFloat()
        return easing.transform(raw.coerceIn(0f, 1f))
    }

    fun linearLoopPhase(
        elapsedMs: Long,
        cycleMs: Long,
        delayMs: Long = 0L,
        animated: Boolean = true,
    ): Float {
        if (!animated || cycleMs <= 0L) return 0f
        val active = elapsedMs - delayMs
        if (active <= 0L) return 0f
        return (active % cycleMs).toFloat() / cycleMs.toFloat()
    }

    fun pingPongPhase(
        elapsedMs: Long,
        halfCycleMs: Long,
        animated: Boolean = true,
        idlePhase: Float = 0.25f,
    ): Float {
        if (!animated || halfCycleMs <= 0L) return idlePhase
        val period = halfCycleMs * 2L
        val pos = ((elapsedMs % period) + period) % period
        val norm = pos.toFloat() / halfCycleMs.toFloat()
        return if (norm <= 1f) norm else 2f - norm
    }

    /**
     * Exact axis-aligned bounding square side length needed so a square of [side]
     * rotated by [angleDeg] never clips any corner against its container bounds.
     */
    fun rotatedSquareBoundingSide(side: Float, angleDeg: Float): Float {
        val rad = Math.toRadians(angleDeg.toDouble())
        return (side * (abs(kotlin.math.cos(rad)) + abs(kotlin.math.sin(rad)))).toFloat()
    }
}

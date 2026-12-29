package com.lastwave.app.ui.skin

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import com.lastwave.app.data.skin.SkinMotion
import com.lastwave.app.data.skin.SkinTheme
import kotlin.math.floor

/**
 * Screen transitions for a skin's motion style, or null to keep LastWave's own.
 * The stepped styles are only easing curves over the usual fade and slide, so they
 * run on the same animation clock as everything else.
 */
object SkinTransitions {

    fun enter(theme: SkinTheme?): EnterTransition? = when (theme?.motion) {
        null, SkinMotion.DEFAULT -> null
        SkinMotion.FADE -> fadeIn(tween(FADE_MS))
        SkinMotion.CUT -> EnterTransition.None
        SkinMotion.FLICKER -> fadeIn(tween(STEP_MS, easing = FlickerEasing(frames(theme))))
        SkinMotion.GLITCH -> fadeIn(tween(STEP_MS, easing = FlickerEasing(frames(theme)))) +
            slideInHorizontally(tween(STEP_MS, easing = JitterEasing(frames(theme)))) { it / 10 }
    }

    fun exit(theme: SkinTheme?): ExitTransition? = when (theme?.motion) {
        null, SkinMotion.DEFAULT -> null
        SkinMotion.FADE -> fadeOut(tween(FADE_MS))
        SkinMotion.CUT -> ExitTransition.None
        SkinMotion.FLICKER -> fadeOut(tween(STEP_MS, easing = FlickerEasing(frames(theme))))
        SkinMotion.GLITCH -> fadeOut(tween(STEP_MS, easing = FlickerEasing(frames(theme)))) +
            slideOutHorizontally(tween(STEP_MS, easing = JitterEasing(frames(theme)))) { -it / 10 }
    }

    private fun frames(theme: SkinTheme) = (theme.motionFps * STEP_MS / 1000).coerceAtLeast(2)

    private const val FADE_MS = 220
    private const val STEP_MS = 360
}

/** Snaps progress to [frames] steps, the low frame rate of an old screen. */
internal fun stepped(fraction: Float, frames: Int): Float =
    if (fraction >= 1f) 1f else floor(fraction * frames) / frames

/** A fixed, repeatable "random" per frame, so a transition flickers the same way every time. */
private fun frameNoise(frame: Int): Int = ((frame * 1103515245 + 12345) ushr 16) and 0x7fff

/** Stepped, with some frames dropping to black before the last one lands. */
internal class FlickerEasing(private val frames: Int) : Easing {
    override fun transform(fraction: Float): Float {
        if (fraction >= 1f) return 1f
        val frame = floor(fraction * frames).toInt()
        return if (frame > 0 && frameNoise(frame) % 3 == 0) 0f else stepped(fraction, frames)
    }
}

/** Stepped, overshooting back and forth a little each frame, like a screen losing sync. */
internal class JitterEasing(private val frames: Int) : Easing {
    override fun transform(fraction: Float): Float {
        if (fraction >= 1f) return 1f
        val frame = floor(fraction * frames).toInt()
        return stepped(fraction, frames) + (frameNoise(frame + 7) % 5 - 2) * 0.12f
    }
}

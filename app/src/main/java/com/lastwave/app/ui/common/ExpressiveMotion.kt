package com.lastwave.app.ui.common

import com.lastwave.app.ui.theme.LocalIosTheme
import com.lastwave.app.ui.theme.pressScale
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.ui.unit.IntOffset

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer

/** Shared, restrained Material 3 Expressive motion language for the app. */
object ExpressiveMotion {
    const val Quick = 160
    const val Standard = 300
    const val Emphasized = 440

    // Spatial springs: overshoot and bounce for layout and scale transitions
    fun <T> spatialFast() = spring<T>(
        dampingRatio = 0.75f,
        stiffness = Spring.StiffnessMedium, // 1500f: immediate, tactile button feedback (~180ms)
    )

    fun <T> spatialDefault() = spring<T>(
        dampingRatio = 0.8f,
        stiffness = 650f, // Snappy & fluid Material 3 expressive motion (~280ms)
    )

    fun <T> spatialSlow() = spring<T>(
        dampingRatio = 0.85f,
        stiffness = Spring.StiffnessMediumLow, // 400f
    )

    // Legacy alias
    fun <T> spatialSpring() = spatialDefault<T>()

    // Effects springs: no overshoot (for alpha, color)
    fun <T> effectsFast() = spring<T>(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessMedium, // 1500f
    )

    fun <T> effectsDefault() = spring<T>(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = 700f, // Clean fade without sluggish trailing (~250ms)
    )

    fun <T> effectsSlow() = spring<T>(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessMediumLow, // 400f
    )

    // Legacy alias
    fun <T> smoothSpring() = effectsDefault<T>()

    // Smooth ColorOS/iOS-style horizontal page slide (340ms decelerate, zero overshoot).
    // Shared across RootNavHost, KeptShell parallax, Settings tabs, and PredictiveBack cancel.
    private val PageSlideEasing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
    const val PageSlideDurationMs = 390
    const val PageCommitDurationMs = 310

    fun pageSlideFloatSpec() = tween<Float>(
        durationMillis = PageSlideDurationMs,
        easing = PageSlideEasing,
    )

    fun pageSlideCommitSpec() = tween<Float>(
        durationMillis = PageCommitDurationMs,
        easing = FastOutSlowInEasing,
    )

    private fun pageSlideOffsetSpec() = tween<IntOffset>(
        durationMillis = PageSlideDurationMs,
        easing = PageSlideEasing,
    )

    // Pages slide over each other, no fade or scale: an animated alpha on a
    // full-screen page made HWUI copy it offscreen on every frame of the push.
    // No bounce, or the overshoot uncovers the page underneath at the edge.
    fun forwardEnter(): EnterTransition = slideInHorizontally(pageSlideOffsetSpec()) { it }

    fun forwardExit(): ExitTransition = slideOutHorizontally(pageSlideOffsetSpec()) { -it / 4 }

    fun backEnter(): EnterTransition = slideInHorizontally(pageSlideOffsetSpec()) { -it / 4 }

    fun backExit(): ExitTransition = slideOutHorizontally(pageSlideOffsetSpec()) { it }
}

/**
 * Tactile spring press feedback modifier conforming to Material 3 Expressive.
 * Subtly squishes the component when held and springs back dynamically on release.
 */
@Composable
fun Modifier.expressivePressScale(
    interactionSource: MutableInteractionSource,
    targetScale: Float = 0.96f,
): Modifier {
    if (LocalIosTheme.current) return pressScale(interactionSource, if (targetScale >= 0.97f) 0.985f else 0.95f)
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) targetScale else 1f,
        animationSpec = ExpressiveMotion.spatialFast(),
        label = "expressivePressScale",
    )
    return this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/**
 * Clickable surface with expressive spring-based bounce feedback.
 */
@Composable
fun Modifier.expressiveBounceClickable(
    enabled: Boolean = true,
    targetScale: Float = 0.96f,
    onClick: () -> Unit,
): Modifier {
    val interactionSource = remember { MutableInteractionSource() }
    return this
        .expressivePressScale(interactionSource, targetScale)
        .clickable(
            interactionSource = interactionSource,
            indication = ripple(),
            enabled = enabled,
            onClick = onClick,
        )
}

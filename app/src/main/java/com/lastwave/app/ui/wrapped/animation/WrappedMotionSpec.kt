package com.lastwave.app.ui.wrapped.animation

import android.content.Context
import android.provider.Settings
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState

object WrappedMotionSpec {
    /** Matches cubic-bezier(0.16, 1, 0.3, 1) across Cards 01-10. */
    val EditorialEaseOut: Easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)

    /** Matches cubic-bezier(0.16, 0.85, 0.2, 1) for RollingNumber vertical lock reels. */
    val LockReelEase: Easing = CubicBezierEasing(0.16f, 0.85f, 0.2f, 1f)

    /** Matches cubic-bezier(0.22, 1, 0.36, 1) for portrait settles and card entrances. */
    val EditorialSettleEase: Easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

    /** Matches cubic-bezier(0.2, 0, 0, 1) for inter-card horizontal transitions. */
    val SlideNavEase: Easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)

    const val SLIDE_TRANSITION_MS = 280
}

fun isSystemAnimatorEnabled(context: Context): Boolean =
    runCatching {
        Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f,
        ) > 0f
    }.getOrDefault(true)

data class WrappedMotionPolicy(
    val entranceAnimated: Boolean,
    val ambientAnimated: Boolean,
)

/**
 * Separates one-shot reveal entrances from continuous background loops:
 * - Both disable cleanly when reduced-motion / animator_duration_scale == 0.
 * - Backgrounding/resuming pauses infinite ambient loops without resetting already-settled counters.
 */
@Composable
fun rememberWrappedMotionPolicy(motionEnabled: Boolean = true): WrappedMotionPolicy {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val lifecycleState by lifecycleOwner.lifecycle.currentStateAsState()
    val systemAnimEnabled = remember(context, lifecycleState) { isSystemAnimatorEnabled(context) }
    val entrance = motionEnabled && systemAnimEnabled
    val isResumed = lifecycleState.isAtLeast(Lifecycle.State.RESUMED)
    return WrappedMotionPolicy(
        entranceAnimated = entrance,
        ambientAnimated = entrance && isResumed,
    )
}

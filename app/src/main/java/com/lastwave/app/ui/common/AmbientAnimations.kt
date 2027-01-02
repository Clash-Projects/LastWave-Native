package com.lastwave.app.ui.common

import androidx.compose.animation.core.InfiniteRepeatableSpec
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.foundation.basicMarquee
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier

/** False while this content cannot be seen (off-screen tab, or under the fully open player). */
val LocalAmbientAnimationsActive = compositionLocalOf { true }

val LocalArtworkViewModel = staticCompositionLocalOf<ArtworkViewModel?> { null }
val LocalArtworkCellular = compositionLocalOf<Boolean?> { null }

@Composable
fun AmbientAnimationsGate(visible: () -> Boolean, content: @Composable () -> Unit) {
    val parent = LocalAmbientAnimationsActive.current
    CompositionLocalProvider(LocalAmbientAnimationsActive provides (parent && visible()), content = content)
}

/**
 * An endless float animation that holds [initialValue] while this content cannot be seen.
 * Off-screen tabs stay composed, and an ungated loop kept requesting a frame every vsync.
 */
@Composable
fun rememberAmbientFloat(
    initialValue: Float,
    targetValue: Float,
    animationSpec: InfiniteRepeatableSpec<Float>,
    label: String,
): State<Float> {
    if (!LocalAmbientAnimationsActive.current || !com.lastwave.app.ui.theme.LocalRenderingPolicy.current.decorativeMotion) return remember { mutableFloatStateOf(initialValue) }
    return rememberInfiniteTransition(label).animateFloat(initialValue, targetValue, animationSpec, label)
}

// An endless marquee on a long title redrew the player every vsync for the whole song
// (~90 fps on the tablet, measured) and heated the device. Even 3 loops kept the full
// player at 50 fps for the first minute of every song: scroll once, then rest.
// Skip basicMarquee when paused/buffering so Text keeps its TextOverflow.Ellipsis
// instead of hard-clipping mid-character at narrow widths (e.g. docked MiniPlayer).
fun Modifier.playingMarquee(isPlaying: Boolean): Modifier =
    if (isPlaying) basicMarquee(iterations = 1) else this

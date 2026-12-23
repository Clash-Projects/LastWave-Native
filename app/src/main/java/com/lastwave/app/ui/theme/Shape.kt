package com.lastwave.app.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import com.lastwave.app.ui.skin.SkinCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

/** app.css: --radius: 20px; --radius-sm: 12px; --radius-xs: 8px */
val LastWaveShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(30.dp),
)

/** Beyond Material3's standard 5-step Shapes() scale — for hero-style
 *  containers (the Home stats card) that should read as a single, large,
 *  continuous surface rather than a boxy web-style card. */
val ExpressiveHeroShape @Composable @ReadOnlyComposable get() = SkinCornerShape(32.dp)
val ExpressivePillShape @Composable @ReadOnlyComposable get() = SkinCornerShape(percent = 50)
val HeroInnerShape @Composable @ReadOnlyComposable get() = SkinCornerShape(24.dp)
val StatPillShape @Composable @ReadOnlyComposable get() = SkinCornerShape(16.dp)
val ListContainerShape @Composable @ReadOnlyComposable get() = SkinCornerShape(28.dp)
val BadgePillShape @Composable @ReadOnlyComposable get() = SkinCornerShape(percent = 50)
val NowPlayingCardShape @Composable @ReadOnlyComposable get() = SkinCornerShape(18.dp)
val TrackRowShape @Composable @ReadOnlyComposable get() = SkinCornerShape(16.dp)
val ArtworkShape @Composable @ReadOnlyComposable get() = SkinCornerShape(12.dp)

/**
 * Material 3 Expressive 10-step corner scale primitives.
 */
object M3ExpressiveShape {
    val None @Composable @ReadOnlyComposable get() = SkinCornerShape(0.dp)
    val ExtraSmall @Composable @ReadOnlyComposable get() = SkinCornerShape(4.dp)
    val Small @Composable @ReadOnlyComposable get() = SkinCornerShape(8.dp)
    val Medium @Composable @ReadOnlyComposable get() = SkinCornerShape(12.dp)
    val Large @Composable @ReadOnlyComposable get() = SkinCornerShape(16.dp)
    val LargeIncreased @Composable @ReadOnlyComposable get() = SkinCornerShape(20.dp)
    val ExtraLarge @Composable @ReadOnlyComposable get() = SkinCornerShape(28.dp)
    val ExtraLargeIncreased @Composable @ReadOnlyComposable get() = SkinCornerShape(32.dp)
    val ExtraExtraLarge @Composable @ReadOnlyComposable get() = SkinCornerShape(48.dp)
    val Full @Composable @ReadOnlyComposable get() = SkinCornerShape(percent = 50)

    // Asymmetric shapes for connected components (e.g. ConnectedButtonGroup)
    val GroupLeft @Composable @ReadOnlyComposable get() = SkinCornerShape(topStart = 20.dp, bottomStart = 20.dp, topEnd = 4.dp, bottomEnd = 4.dp)
    val GroupMiddle @Composable @ReadOnlyComposable get() = SkinCornerShape(4.dp)
    val GroupRight @Composable @ReadOnlyComposable get() = SkinCornerShape(topStart = 4.dp, bottomStart = 4.dp, topEnd = 20.dp, bottomEnd = 20.dp)
    val GroupSingle @Composable @ReadOnlyComposable get() = SkinCornerShape(20.dp)
}

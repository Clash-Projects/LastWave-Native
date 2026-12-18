package com.lastwave.app.ui.theme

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
val ExpressiveHeroShape get() = SkinCornerShape(32.dp)
val ExpressivePillShape get() = SkinCornerShape(percent = 50)
val HeroInnerShape get() = SkinCornerShape(24.dp)
val StatPillShape get() = SkinCornerShape(16.dp)
val ListContainerShape get() = SkinCornerShape(28.dp)
val BadgePillShape get() = SkinCornerShape(percent = 50)
val NowPlayingCardShape get() = SkinCornerShape(18.dp)
val TrackRowShape get() = SkinCornerShape(16.dp)
val ArtworkShape get() = SkinCornerShape(12.dp)

/**
 * Material 3 Expressive 10-step corner scale primitives.
 */
object M3ExpressiveShape {
    val None get() = SkinCornerShape(0.dp)
    val ExtraSmall get() = SkinCornerShape(4.dp)
    val Small get() = SkinCornerShape(8.dp)
    val Medium get() = SkinCornerShape(12.dp)
    val Large get() = SkinCornerShape(16.dp)
    val LargeIncreased get() = SkinCornerShape(20.dp)
    val ExtraLarge get() = SkinCornerShape(28.dp)
    val ExtraLargeIncreased get() = SkinCornerShape(32.dp)
    val ExtraExtraLarge get() = SkinCornerShape(48.dp)
    val Full get() = SkinCornerShape(percent = 50)

    // Asymmetric shapes for connected components (e.g. ConnectedButtonGroup)
    val GroupLeft get() = SkinCornerShape(topStart = 20.dp, bottomStart = 20.dp, topEnd = 4.dp, bottomEnd = 4.dp)
    val GroupMiddle get() = SkinCornerShape(4.dp)
    val GroupRight get() = SkinCornerShape(topStart = 4.dp, bottomStart = 4.dp, topEnd = 20.dp, bottomEnd = 20.dp)
    val GroupSingle get() = SkinCornerShape(20.dp)
}

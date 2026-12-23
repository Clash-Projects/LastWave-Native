package com.lastwave.app.ui.skin

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.Composable
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.lastwave.app.data.skin.SkinCorners
import com.lastwave.app.data.skin.SkinTheme
import java.util.concurrent.ConcurrentHashMap

/**
 * Every rounded corner in the app goes through these, so a skin's corners reach shapes written
 * straight into screens, not only Material's five. At [factor] 1, LastWave's own, each call returns
 * exactly the RoundedCornerShape it replaced.
 */
class SkinCornerScale(private val factor: Float) {
    // Lists rebuild the same few shapes every frame they scroll; reuse them.
    private val cache = ConcurrentHashMap<Long, RoundedCornerShape>()

    // Animated radii produce a new value every frame; only fixed quarter-dp radii are cached, so the cache stays small.
    internal fun single(radius: Dp): RoundedCornerShape {
        val q = quarter(radius)
        if (q < 0) return RoundedCornerShape(radius * factor)
        return cache.getOrPut(q) { RoundedCornerShape(radius * factor) }
    }

    internal fun percent(percent: Int): RoundedCornerShape =
        cache.getOrPut(PERCENT_KEY or percent.toLong()) { RoundedCornerShape(if (factor == 0f) 0 else percent) }

    internal fun corners(topStart: Dp, topEnd: Dp, bottomEnd: Dp, bottomStart: Dp): RoundedCornerShape {
        fun build() = RoundedCornerShape(topStart * factor, topEnd * factor, bottomEnd * factor, bottomStart * factor)
        // Quarter-dp radii under 4096 dp pack into one key; anything else is rare enough to build fresh.
        val a = quarter(topStart)
        val b = quarter(topEnd)
        val c = quarter(bottomEnd)
        val d = quarter(bottomStart)
        if (a < 0 || b < 0 || c < 0 || d < 0) return build()
        return cache.getOrPut(CORNERS_KEY or a or (b shl 14) or (c shl 28) or (d shl 42)) { build() }
    }

    internal fun sizes(topStart: CornerSize, topEnd: CornerSize, bottomEnd: CornerSize, bottomStart: CornerSize): RoundedCornerShape =
        if (factor == 1f) RoundedCornerShape(topStart, topEnd, bottomEnd, bottomStart)
        else RoundedCornerShape(ScaledCorner(topStart, factor), ScaledCorner(topEnd, factor), ScaledCorner(bottomEnd, factor), ScaledCorner(bottomStart, factor))

    internal fun pixels(size: Float) = RoundedCornerShape(size * factor)

    private fun quarter(r: Dp): Long {
        val q = r.value * 4f
        return if (q >= 0f && q < 16384f && q == q.toInt().toFloat()) q.toLong() else -1L
    }

    // Single radii key on their quarter-dp value; these flags keep the other forms apart.
    private companion object {
        const val PERCENT_KEY = 1L shl 61
        const val CORNERS_KEY = 1L shl 62
    }
}

/** The corners of the part of the app being drawn; each part can wear another skin. */
val LocalSkinCorners = staticCompositionLocalOf { SkinCornerScale(1f) }

/** How much a skin scales LastWave's corners: 0 square, 1 as built. */
fun SkinTheme.cornerFactor(): Float = cornerScale * when (corners) {
    SkinCorners.SQUARE -> 0f
    SkinCorners.ROUND -> 1.5f
    SkinCorners.DEFAULT -> 1f
}

// Same overloads as RoundedCornerShape, so screens swap the name and nothing else.

@Composable
@ReadOnlyComposable
fun SkinCornerShape(size: Dp): RoundedCornerShape = LocalSkinCorners.current.single(size)

/** A percent corner is a pill or a circle: it stays one unless the skin is square. */
@Composable
@ReadOnlyComposable
fun SkinCornerShape(percent: Int): RoundedCornerShape = LocalSkinCorners.current.percent(percent)

@Composable
@ReadOnlyComposable
fun SkinCornerShape(size: Float): RoundedCornerShape = LocalSkinCorners.current.pixels(size)

@Composable
@ReadOnlyComposable
fun SkinCornerShape(
    topStart: CornerSize,
    topEnd: CornerSize,
    bottomEnd: CornerSize,
    bottomStart: CornerSize,
): RoundedCornerShape = LocalSkinCorners.current.sizes(topStart, topEnd, bottomEnd, bottomStart)

/** A corner whose size can only be read at draw time, scaled once it is. */
private data class ScaledCorner(private val corner: CornerSize, private val factor: Float) : CornerSize {
    override fun toPx(shapeSize: Size, density: Density) = corner.toPx(shapeSize, density) * factor
}

@Composable
@ReadOnlyComposable
fun SkinCornerShape(
    topStart: Dp = 0.dp,
    topEnd: Dp = 0.dp,
    bottomEnd: Dp = 0.dp,
    bottomStart: Dp = 0.dp,
): RoundedCornerShape = LocalSkinCorners.current.corners(topStart, topEnd, bottomEnd, bottomStart)

package com.lastwave.app.ui.skin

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
 * Every rounded corner in the app goes through these, so a skin's corners reach
 * shapes written straight into screens, not only Material's five. With no skin the
 * factor is 1 and each call returns exactly the RoundedCornerShape it replaced.
 */
object SkinShapes {
    /**
     * Set by LastWaveTheme before anything below it composes. A plain field, not
     * snapshot state: a skin change swaps the static LocalSkin, which recomposes
     * the whole tree anyway, so every shape is rebuilt with the new factor.
     */
    @Volatile
    var factor: Float = 1f
        set(value) {
            if (field != value) cache.clear()
            field = value
        }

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

    private fun quarter(r: Dp): Long {
        val q = r.value * 4f
        return if (q >= 0f && q < 16384f && q == q.toInt().toFloat()) q.toLong() else -1L
    }

    // Single radii key on their quarter-dp value; these flags keep the other forms apart.
    private const val PERCENT_KEY = 1L shl 61
    private const val CORNERS_KEY = 1L shl 62
}

/** How much a skin scales LastWave's corners: 0 square, 1 as built. */
fun SkinTheme.cornerFactor(): Float = cornerScale * when (corners) {
    SkinCorners.SQUARE -> 0f
    SkinCorners.ROUND -> 1.5f
    SkinCorners.DEFAULT -> 1f
}

// Same overloads as RoundedCornerShape, so screens swap the name and nothing else.

fun SkinCornerShape(size: Dp): RoundedCornerShape = SkinShapes.single(size)

/** A percent corner is a pill or a circle: it stays one unless the skin is square. */
fun SkinCornerShape(percent: Int): RoundedCornerShape = SkinShapes.percent(percent)

fun SkinCornerShape(size: Float): RoundedCornerShape = RoundedCornerShape(size * SkinShapes.factor)

fun SkinCornerShape(
    topStart: CornerSize,
    topEnd: CornerSize,
    bottomEnd: CornerSize,
    bottomStart: CornerSize,
): RoundedCornerShape = SkinShapes.factor.let { f ->
    if (f == 1f) RoundedCornerShape(topStart, topEnd, bottomEnd, bottomStart)
    else RoundedCornerShape(ScaledCorner(topStart, f), ScaledCorner(topEnd, f), ScaledCorner(bottomEnd, f), ScaledCorner(bottomStart, f))
}

/** A corner whose size can only be read at draw time, scaled once it is. */
private data class ScaledCorner(private val corner: CornerSize, private val factor: Float) : CornerSize {
    override fun toPx(shapeSize: Size, density: Density) = corner.toPx(shapeSize, density) * factor
}

fun SkinCornerShape(
    topStart: Dp = 0.dp,
    topEnd: Dp = 0.dp,
    bottomEnd: Dp = 0.dp,
    bottomStart: Dp = 0.dp,
): RoundedCornerShape = SkinShapes.corners(topStart, topEnd, bottomEnd, bottomStart)

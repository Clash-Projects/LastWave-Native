package com.lastwave.app.ui.player.oldlyrics

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.lastwave.app.data.lyrics.LyricLine

/** Line falloff by distance from the active row: alpha and soften radius.
 *  Past the end of the array the last value holds, so distance never needs a
 *  branch. The active line's own scale (1.0) lives with the row code. */
internal val LINE_FALLOFF_ALPHA = floatArrayOf(1f, 0.50f, 0.40f, 0.30f, 0.22f)

/** Inactive rows draw at this scale drop (0.97 at one row away and beyond). */
internal const val LYRIC_INACTIVE_SCALE_DROP = 0.03f

/** Shared focus glide between rows. */
internal const val LYRIC_FOCUS_MS = 420

/** Elastic trail: per-row settle, per-row stagger, and the whole clock. */
internal const val LYRIC_TRAIL_SETTLE_MS = 560f
internal const val LYRIC_TRAIL_STAGGER_MS = 38f
internal const val LYRIC_TRAIL_TOTAL_MS = 560 + 6 * 38

/** The sung row is anchored this far from the top of the viewport. */
internal const val LYRIC_ANCHOR_FRACTION = 0.18f

/** Spacing inside a stanza and the breath between stanzas. */
internal val LYRIC_LINE_GAP = 20.dp
internal val LYRIC_STANZA_GAP = 40.dp

/** Backing vocals: shift below the lead and strength relative to it. */
internal val LYRIC_BACKING_SHIFT = 7.5.dp
internal const val LYRIC_BACKING_EMPHASIS = 0.78f

/** Duet staging widths: one voice per side, unison rows a little wider. */
internal const val LYRIC_DUET_WIDTH = 0.75f
internal const val LYRIC_UNISON_WIDTH = 0.85f

/** Text alpha of rows that are not being sung (row alpha falls off on top). */
internal const val LYRIC_IDLE_TEXT_ALPHA = 0.85f

/** Unsung part of a lit word-synced row; matches an idle row one step away. */
internal const val LYRIC_LIT_BASE_ALPHA = 0.42f

/** How far a syllable rises while it is sung. Capped to 2.5.dp to prevent clipping preceding lines. */
internal val LYRIC_LIFT = 2.5.dp

/** Height of the instrumental-break dots row while it is open. */
internal val LYRIC_INTERLUDE_HEIGHT = 44.dp

/** Glide curve for the follow scroll and row scale: quick departure, long
 *  soft landing â€” closer to a platform sheet than to a linear scroll. */
internal val LYRIC_EASE = CubicBezierEasing(0.41f, 0f, 0.12f, 0.99f)

/** Follow-scroll duration: small corrections stay crisp, whole-verse jumps
 *  glide. Gap (px between the row and the focus point) picks the point inside
 *  the band; the band itself is what keeps motion calm. */
internal const val LYRIC_SCROLL_MIN_MS = 350f
internal const val LYRIC_SCROLL_MAX_MS = 500f

/** Sub-line reveal: slightly unhurried in, clipped and quick out. */
internal const val LYRIC_SUBLINE_OPEN_MS = 460
internal const val LYRIC_SUBLINE_CLOSE_MS = 260

/** Line-synced clock: longest gap it bridges with a timed wake before the
 *  next playhead sample (samples arrive every ~60ms while visible); the
 *  same 250ms cap the frame clock uses for extrapolation. */
internal const val LINE_BOUNDARY_WAKE_WINDOW_MS = 250L

/**
 * Smoothly melts the top and bottom edges of the lyrics viewport using a hardware-accelerated
 * offscreen alpha gradient mask (BlendMode.DstIn). Eliminates abrupt hard-edge clipping as
 * lyrics scroll down toward the bottom player controls.
 */
internal fun Modifier.lyricsFadingEdge(
    topFadeDp: androidx.compose.ui.unit.Dp = 36.dp,
    bottomFadeDp: androidx.compose.ui.unit.Dp = 110.dp,
): Modifier = this
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        val topFadePx = topFadeDp.toPx()
        val bottomFadePx = bottomFadeDp.toPx()
        val height = size.height
        if (height > topFadePx + bottomFadePx) {
            drawRect(
                brush = Brush.verticalGradient(
                    0f to Color.Transparent,
                    (topFadePx / height) to Color.Black,
                    ((height - bottomFadePx) / height) to Color.Black,
                    1f to Color.Transparent,
                    startY = 0f,
                    endY = height,
                ),
                blendMode = BlendMode.DstIn,
            )
        }
    }


/** Which side of the column a row is staged on, in reading direction. */
internal enum class LyricSide { Start, End, Center }


internal val LYRIC_FALLBACK_SHADOW = Shadow(
    color = Color.White.copy(alpha = 0.50f),
    blurRadius = 22f,
    offset = Offset.Zero,
)


/** Radius/alpha of the active line's glow, kept in one place. */
internal val LYRIC_GLOW_RADIUS = 8.dp
internal const val LYRIC_GLOW_ALPHA = 0.5f


/** Follow-scroll duration by gap: short nudges stay crisp, whole-verse jumps
 *  glide, bounded to the calm 350â€“500ms band. */
internal fun lyricScrollDurationMs(deltaPx: Float): Float =
    (LYRIC_SCROLL_MIN_MS + kotlin.math.abs(deltaPx) * 0.35f)
        .coerceAtMost(LYRIC_SCROLL_MAX_MS)


internal fun activeLineIndex(lines: List<LyricLine>, positionMs: Long): Int {
    var low = 0
    var high = lines.size
    while (low < high) {
        val middle = (low + high) ushr 1
        if (lines[middle].timeMs <= positionMs) low = middle + 1 else high = middle
    }
    return low - 1
}

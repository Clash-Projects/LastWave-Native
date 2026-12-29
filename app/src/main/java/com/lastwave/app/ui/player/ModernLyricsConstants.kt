package com.lastwave.app.ui.player

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material3.Text
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.lastwave.app.data.lyrics.LyricLine

/** Which secondary script(s) the options menu currently draws under each
 *  line: none ([Original]), pronunciation ([Romanized]), translation
 *  ([Translated]), or both stacked ([Both]: romanization above translation). */
internal enum class LyricsDisplayMode {
    Original,
    Romanized,
    Translated,
    Both;

    val showsRomanization: Boolean get() = this == Romanized || this == Both
    val showsTranslation: Boolean get() = this == Translated || this == Both

    companion object {
        fun of(romanization: Boolean, translation: Boolean): LyricsDisplayMode = when {
            romanization && translation -> Both
            romanization -> Romanized
            translation -> Translated
            else -> Original
        }
    }
}

/** Lyrics alignment chosen in the options menu. Auto stages rows on their
 *  singer's side; centred puts every row in the middle. [onCenteredChange]
 *  is null where the choice can't be saved, which hides it from the menu.
 *  A local rather than a parameter so the rows and the menu share one source
 *  without threading it through every lyrics host. */
internal data class LyricsAlignment(
    val centered: Boolean = false,
    val onCenteredChange: ((Boolean) -> Unit)? = null,
)

internal val LocalLyricsAlignment = androidx.compose.runtime.compositionLocalOf { LyricsAlignment() }

internal data class LyricsStyleState(
    val style: LyricsStyle = LyricsStyle.WAVE,
    val onStyleChange: ((LyricsStyle) -> Unit)? = null,
)

internal val LocalLyricsStyleState = androidx.compose.runtime.compositionLocalOf { LyricsStyleState() }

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

/** Keep unsung Wave ink below the highlight so its forward sweep stays visible. */
internal const val LYRIC_LIT_BASE_ALPHA = 0.30f

/** Maximum letter lift; small enough to keep neighbouring visual rows clear. */
internal val LYRIC_LIFT = 2.5.dp

/** Stable height of the instrumental-break dots slot. */
internal val LYRIC_INTERLUDE_HEIGHT = 44.dp

/** Glide curve for the follow scroll and row scale: quick departure, long
 *  soft landing â€” closer to a platform sheet than to a linear scroll. */
internal val LYRIC_EASE = CubicBezierEasing(0.41f, 0f, 0.12f, 0.99f)

/** Sub-line reveal: slightly unhurried in, clipped and quick out. */
internal const val LYRIC_SUBLINE_OPEN_MS = 460
internal const val LYRIC_SUBLINE_CLOSE_MS = 260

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


/** Wave halo radius and the unchanged opacity for themed letter halos. */
internal val LYRIC_GLOW_RADIUS = 9.dp
internal const val LYRIC_GLOW_ALPHA = 0.5f


internal fun activeLineIndex(lines: List<LyricLine>, positionMs: Long): Int {
    var low = 0
    var high = lines.size
    while (low < high) {
        val middle = (low + high) ushr 1
        if (lines[middle].timeMs <= positionMs) low = middle + 1 else high = middle
    }
    return low - 1
}


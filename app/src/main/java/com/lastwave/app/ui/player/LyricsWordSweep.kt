package com.lastwave.app.ui.player

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.style.TextAlign
import com.lastwave.app.data.lyrics.LyricLine
import com.lastwave.app.data.lyrics.LyricSyllable
import com.lastwave.app.data.lyrics.RomanizedSyllables
import com.lastwave.app.data.lyrics.isRtlText

/**
 * Word-synced sweep for a romanized sub-line (issue #1102).
 *
 * Draws the sung part of [text] over it: completed words are fully highlighted
 * and the current word fills left-to-right (right-to-left for RTL text) from
 * its share of [LyricsWordTiming], while words not sung yet stay dim.
 */
internal class LyricWordSweep(
    private val text: String,
    units: List<LyricSyllable>,
    endMs: Long? = null,
) {
    private val timing = LyricsWordTiming(units, endMs)
    private val ranges: List<Pair<Int, Int>> = charRanges(text, units)
    val hasTiming: Boolean get() = ranges.isNotEmpty() && ranges.size == timing.starts.size

    private val isRtl = isRtlText(text)
    private var layout: TextLayoutResult? = null
    private var word = -1
    private var done = Path()
    private var pieces: List<Piece> = emptyList()

    /** One visual-line slice of the current word, in reading order. */
    private class Piece(val shape: Path, val bounds: Rect)

    fun draw(scope: DrawScope, measured: TextLayoutResult, atMs: Long, color: Color, alpha: Float = 1f) {
        if (!hasTiming || alpha <= 0f) return
        val index = timing.indexAt(atMs)
        if (index !in ranges.indices) return
        if (measured !== layout || index != word) {
            layout = measured
            word = index
            val (start, end) = ranges[index]
            done = measured.getPathForRange(0, start)
            pieces = piecesFor(measured, start, end)
        }
        val total = pieces.fold(0f) { sum, piece -> sum + piece.bounds.width }
        if (total <= 0f) return
        var remaining = total * timing.progress(index, atMs).coerceIn(0f, 1f)
        with(scope) {
            clipPath(done) { drawText(measured, color = color, alpha = alpha) }
            for (piece in pieces) {
                if (remaining <= 0f) break
                val filled = minOf(piece.bounds.width, remaining)
                val left = if (isRtl) piece.bounds.right - filled else piece.bounds.left
                clipPath(piece.shape) {
                    clipRect(left, piece.bounds.top, left + filled, piece.bounds.bottom) {
                        drawText(measured, color = color, alpha = alpha)
                    }
                }
                remaining -= filled
            }
        }
    }

    private companion object {
        /**
         * Char range of each unit inside [text], copied from the authored
         * romanized spacing. Null/empty when [units] do not spell [text], in
         * which case the caller keeps the plain line.
         */
        fun charRanges(text: String, units: List<LyricSyllable>): List<Pair<Int, Int>> {
            if (units.isEmpty()) return emptyList()
            val parts = buildDisplayParts(text, units)
            if (parts.size != units.size || parts.joinToString("") != text) return emptyList()
            var offset = 0
            return parts.map { part ->
                val start = offset
                offset += part.length
                start to offset
            }
        }

        /**
         * Splits a unit at visual line boundaries, in reading order: a word
         * that wraps across lines lights up line by line instead of cutting
         * every wrapped line at the same horizontal position.
         */
        fun piecesFor(measured: TextLayoutResult, start: Int, end: Int): List<Piece> {
            val out = ArrayList<Piece>()
            for (line in 0 until measured.lineCount) {
                val lineStart = measured.getLineStart(line)
                val lineEnd = measured.getLineEnd(line, true)
                val from = maxOf(start, lineStart)
                val to = minOf(end, lineEnd)
                if (from >= to) continue
                val shape = measured.getPathForRange(from, to)
                val bounds = shape.getBounds()
                if (bounds.width <= 0f) continue
                out += Piece(shape, bounds)
            }
            return out
        }
    }
}

/**
 * A text drawn with a word-synced sweep: the whole string at [inactiveAlpha]
 * and the sung prefix at the interpolated [activeAlpha].
 */
@Composable
internal fun LyricWordSweepText(
    text: String,
    sweep: LyricWordSweep,
    style: TextStyle,
    color: Color,
    inactiveAlpha: Float,
    activeAlpha: Float,
    activation: () -> Float,
    currentPositionMs: () -> Long,
    modifier: Modifier = Modifier,
    textAlign: TextAlign = style.textAlign.takeIf { it != TextAlign.Unspecified } ?: TextAlign.Start,
) {
    var layout by remember(text, style) { mutableStateOf<TextLayoutResult?>(null) }
    Text(
        text = text,
        style = style,
        color = Color.Transparent,
        textAlign = textAlign,
        onTextLayout = { if (layout != it) layout = it },
        modifier = modifier.drawWithContent {
            val measured = layout ?: return@drawWithContent
            val base = inactiveAlpha.coerceIn(0f, 1f)
            val active = activation().coerceIn(0f, 1f)
            val target = (inactiveAlpha + (activeAlpha - inactiveAlpha) * active).coerceIn(0f, 1f)
            // The highlight is drawn over the base, so solve for the alpha that
            // makes the sung words land exactly on the requested target.
            val overlay = if (target <= base || base >= 1f) 0f else (target - base) / (1f - base)
            drawText(measured, color = color, alpha = base)
            sweep.draw(this, measured, currentPositionMs(), color, alpha = overlay)
        },
    )
}

/** Word timing for the romanized copy of a staged group (skins draw from staged rows). */
internal fun romanizedUnitsFor(
    group: LyricLineGroup,
    text: String?,
    line: LyricLine? = null,
): List<LyricSyllable> {
    val clean = text?.trim().orEmpty()
    if (clean.isEmpty()) return emptyList()
    val startMs = group.lead?.startMs ?: group.startMs
    val fallbackEndMs = group.endMs.takeIf { group.endKnown && it > startMs }
    // Stored transliteration timing (TTML x-roman spans) must win over the
    // derived timing, exactly as in the player and old renderers.
    if (line != null) {
        val fromLine = RomanizedSyllables.forLine(
            line = line,
            text = clean,
            fallbackStartMs = startMs,
            fallbackEndMs = fallbackEndMs,
        )
        if (fromLine.isNotEmpty()) return fromLine
    }
    val source = group.lead?.units ?: group.backgrounds.firstOrNull()?.units.orEmpty()
    val unitEnd = source.maxOfOrNull { it.timeMs + it.durationMs }
    val endMs = when {
        unitEnd != null && unitEnd > startMs -> unitEnd
        fallbackEndMs != null -> fallbackEndMs
        else -> null
    }
    if (source.isEmpty() && endMs == null) return emptyList()
    return RomanizedSyllables.align(clean, source, startMs, endMs)
}

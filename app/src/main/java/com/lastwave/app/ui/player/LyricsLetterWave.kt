package com.lastwave.app.ui.player

import android.graphics.Paint
import android.graphics.Region
import android.icu.text.BreakIterator
import android.os.Build
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.text.TextLayoutResult
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.math.sin

internal class LyricsLetterWave(vocal: StagedVocal, layout: TextLayoutResult) {
    private val starts = LongArray(vocal.units.size) { vocal.units[it].timeMs }
    private val durations = LongArray(vocal.units.size) { index ->
        val unit = vocal.units[index]
        if (unit.durationMs > 0L) unit.durationMs else {
            val next = vocal.units.getOrNull(index + 1)?.timeMs
            when {
                next != null && next > unit.timeMs -> (next - unit.timeMs).coerceIn(120L, 1500L)
                vocal.endMs != null && vocal.endMs > unit.timeMs ->
                    (vocal.endMs - unit.timeMs).coerceIn(150L, 1000L)
                else -> 350L
            }
        }
    }
    private val glyphs = cacheGlyphs(vocal, layout)
    private val active = IntArray(glyphs.size)
    private val glowPaint = Paint()
    private var lastPosition = Long.MIN_VALUE
    private var activeCount = 0

    fun isAnimating(positionMs: Long): Boolean {
        update(positionMs)
        return activeCount > 0
    }

    fun draw(scope: ContentDrawScope, positionMs: Long, liftPx: Float, glowOnly: Boolean = false) {
        update(positionMs)
        if (activeCount == 0) {
            if (!glowOnly) scope.drawContent()
            return
        }
        val canvas = scope.drawContext.canvas.nativeCanvas
        if (!glowOnly) {
            val saved = canvas.save()
            for (index in 0 until activeCount) {
                val glyph = glyphs[active[index]]
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    canvas.clipOutRect(glyph.clipLeft, glyph.clipTop, glyph.clipRight, glyph.clipBottom)
                } else {
                    @Suppress("DEPRECATION")
                    canvas.clipRect(glyph.clipLeft, glyph.clipTop, glyph.clipRight, glyph.clipBottom, Region.Op.DIFFERENCE)
                }
            }
            scope.drawContent()
            canvas.restoreToCount(saved)
        }
        for (index in 0 until activeCount) {
            val glyph = glyphs[active[index]]
            val saved = canvas.save()
            val scale = 1f + 0.08f * glyph.envelope
            canvas.translate(0f, -liftPx * glyph.envelope)
            canvas.scale(scale, scale, glyph.pivotX, glyph.baseline)
            canvas.clipRect(glyph.clipLeft, glyph.clipTop, glyph.clipRight, glyph.clipBottom)
            if (glowOnly) {
                glowPaint.alpha = (255f * glyph.envelope).roundToInt()
                canvas.saveLayer(glyph.clipLeft, glyph.clipTop, glyph.clipRight, glyph.clipBottom, glowPaint)
            }
            scope.drawContent()
            canvas.restoreToCount(saved)
        }
    }

    private fun update(positionMs: Long) {
        if (positionMs == lastPosition) return
        lastPosition = positionMs
        activeCount = 0
        var unit = -1
        for (index in starts.indices) {
            if (positionMs < starts[index]) break
            if (positionMs - starts[index] < durations[index]) {
                unit = index
                break
            }
        }
        if (unit < 0) return
        val progress = (positionMs - starts[unit]).toDouble() / durations[unit]
        val amplitude = (durations[unit] / 240.0).coerceIn(0.65, 1.0).toFloat()
        for (index in glyphs.indices) {
            val glyph = glyphs[index]
            if (glyph.unit != unit) continue
            val phase = (progress - glyph.phaseStart) / glyph.phaseDuration
            if (phase <= 0.0 || phase >= 1.0) continue
            val pulse = sin(Math.PI * phase).toFloat()
            glyph.envelope = pulse * pulse * amplitude
            active[activeCount++] = index
        }
    }

    private class Glyph(
        var end: Int,
        val unit: Int,
        val line: Int,
        var left: Float,
        var right: Float,
        var top: Float,
        var bottom: Float,
        val baseline: Float,
    ) {
        val pivotX get() = (left + right) * 0.5f
        var clipLeft = left
        var clipRight = right
        var clipTop = top
        var clipBottom = bottom
        var phaseStart = 0.0
        var phaseDuration = 1.0
        var envelope = 0f
    }

    private fun cacheGlyphs(vocal: StagedVocal, layout: TextLayoutResult): Array<Glyph> {
        val text = vocal.text
        if (text.isEmpty()) return emptyArray()
        val boundaries = BreakIterator.getCharacterInstance(Locale.ROOT).apply { setText(text) }
        val glyphs = ArrayList<Glyph>()
        var start = boundaries.first()
        var end = boundaries.next()
        var unit = 0
        while (end != BreakIterator.DONE) {
            while (unit < vocal.charRanges.size && start >= vocal.charRanges[unit].second) unit++
            if (unit >= vocal.charRanges.size) break
            var visible = false
            for (offset in start until end) {
                val character = text[offset]
                if (!character.isWhitespace() && !Character.isISOControl(character) &&
                    Character.getType(character) != Character.FORMAT.toInt()
                ) visible = true
            }
            if (visible) {
                val line = layout.getLineForOffset(start)
                var left = Float.POSITIVE_INFINITY
                var right = Float.NEGATIVE_INFINITY
                var top = Float.POSITIVE_INFINITY
                var bottom = Float.NEGATIVE_INFINITY
                for (offset in start until end) {
                    val box = layout.getBoundingBox(offset)
                    left = minOf(left, box.left)
                    right = maxOf(right, box.right)
                    top = minOf(top, box.top)
                    bottom = maxOf(bottom, box.bottom)
                }
                val previous = glyphs.lastOrNull()
                // Shared glyphs must move together or a ligature tears along its caret boundary.
                if (previous != null && previous.end == start && previous.line == line &&
                    ((right - left <= 0.01f && left >= previous.left - 0.01f && left <= previous.right + 0.01f) ||
                        (previous.right - previous.left <= 0.01f && previous.left >= left - 0.01f && previous.left <= right + 0.01f) ||
                        (kotlin.math.abs(previous.left - left) <= 0.01f &&
                            kotlin.math.abs(previous.right - right) <= 0.01f))
                ) {
                    previous.end = end
                    previous.left = minOf(previous.left, left)
                    previous.right = maxOf(previous.right, right)
                    previous.top = minOf(previous.top, top)
                    previous.bottom = maxOf(previous.bottom, bottom)
                } else {
                    glyphs += Glyph(end, unit, line, left, right, top, bottom, layout.getLineBaseline(line))
                }
            }
            start = end
            end = boundaries.next()
        }
        glyphs.removeAll { it.right <= it.left }
        val counts = IntArray(vocal.units.size)
        for (glyph in glyphs) counts[glyph.unit]++
        val ordinals = IntArray(counts.size)
        for (glyph in glyphs) {
            val count = counts[glyph.unit]
            if (count > 1) {
                glyph.phaseDuration = maxOf(0.4, 1.2 / count).coerceAtMost(1.0)
                glyph.phaseStart = (1.0 - glyph.phaseDuration) * ordinals[glyph.unit] / (count - 1)
            }
            ordinals[glyph.unit]++
        }
        val visual = glyphs.sortedWith(compareBy<Glyph> { it.line }.thenBy { it.left })
        for (index in visual.indices) {
            val glyph = visual[index]
            val previous = visual.getOrNull(index - 1)?.takeIf { it.line == glyph.line }
            val next = visual.getOrNull(index + 1)?.takeIf { it.line == glyph.line }
            val padding = (glyph.bottom - glyph.top) * 0.25f
            glyph.clipLeft = previous?.let { (it.right + glyph.left) * 0.5f } ?: (glyph.left - padding)
            glyph.clipRight = next?.let { (glyph.right + it.left) * 0.5f } ?: (glyph.right + padding)
            glyph.clipTop = if (glyph.line > 0) {
                (layout.getLineBottom(glyph.line - 1) + layout.getLineTop(glyph.line)) * 0.5f
            } else minOf(0f, glyph.top - padding)
            glyph.clipBottom = if (glyph.line + 1 < layout.lineCount) {
                (layout.getLineBottom(glyph.line) + layout.getLineTop(glyph.line + 1)) * 0.5f
            } else maxOf(layout.size.height.toFloat(), glyph.bottom + padding)
        }
        return glyphs.toTypedArray()
    }
}

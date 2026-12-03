package com.lastwave.app.ui.player

import android.graphics.Paint
import android.graphics.Region
import android.icu.text.BreakIterator
import android.os.Build
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.text.TextLayoutResult
import java.util.Locale
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sin

internal class LyricsLetterWave(
    vocal: StagedVocal,
    layout: TextLayoutResult,
    lineSettleUntilMs: Long? = vocal.endMs,
    private val continuousWave: Boolean = true,
) {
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
    private val firstGlyphByUnit = if (continuousWave) IntArray(vocal.units.size) { -1 } else NO_GLYPHS
    private val lastGlyphByUnit = if (continuousWave) IntArray(vocal.units.size) { -1 } else NO_GLYPHS
    private val active = IntArray(glyphs.size)
    private val glowPaint = Paint()
    private val settleUntilMs = lineSettleUntilMs
    private var lastPosition = Long.MIN_VALUE
    private var activeCount = 0

    init {
        if (continuousWave) {
            for (index in glyphs.indices) {
                val unit = glyphs[index].unit
                if (firstGlyphByUnit[unit] < 0) firstGlyphByUnit[unit] = index
                lastGlyphByUnit[unit] = index
            }
        }
    }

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
            val liftScale = if (continuousWave) 0.36f else 1f
            canvas.translate(0f, -liftPx * liftScale * glyph.envelope)
            canvas.scale(scale, scale, glyph.pivotX, glyph.baseline)
            canvas.clipRect(glyph.clipLeft, glyph.clipTop, glyph.clipRight, glyph.clipBottom)
            if (glowOnly) {
                // The existing base glow stays visible underneath this wider, timed bloom.
                val glowStrength = if (continuousWave) 1.25f else 1f
                glowPaint.alpha = (255f * (glyph.envelope * glowStrength).coerceIn(0f, 1f)).roundToInt()
                canvas.saveLayer(glyph.clipLeft, glyph.clipTop, glyph.clipRight, glyph.clipBottom, glowPaint)
            }
            scope.drawContent()
            canvas.restoreToCount(saved)
        }
    }

    private fun update(positionMs: Long) {
        if (continuousWave) updateContinuous(positionMs) else updateLegacy(positionMs)
    }

    private fun updateContinuous(positionMs: Long) {
        if (positionMs == lastPosition) return
        lastPosition = positionMs
        activeCount = 0

        var unit = -1
        for (index in starts.indices) {
            if (positionMs < starts[index]) break
            unit = index
        }
        if (unit !in starts.indices) return

        val firstGlyphIndex = firstGlyphByUnit[unit]
        val lastGlyphIndex = lastGlyphByUnit[unit]
        if (firstGlyphIndex < 0 || lastGlyphIndex < 0) return
        val firstGlyph = glyphs[firstGlyphIndex]
        val lastGlyph = glyphs[lastGlyphIndex]
        val nextStart = starts.getOrNull(unit + 1)
        val centerDuration = if (nextStart != null && nextStart > starts[unit]) {
            minOf(durations[unit], nextStart - starts[unit])
        } else durations[unit]
        val progress = ((positionMs - starts[unit]).toFloat() / centerDuration.toFloat()).coerceIn(0f, 1f)
        var previousGlyphIndex = unit - 1
        while (previousGlyphIndex >= 0) {
            val candidate = lastGlyphByUnit[previousGlyphIndex]
            if (candidate >= 0 && glyphs[candidate].line == firstGlyph.line) break
            previousGlyphIndex--
        }
        val startCenter = if (previousGlyphIndex >= 0) {
            glyphs[lastGlyphByUnit[previousGlyphIndex]].waveIndex + 0.8f
        } else {
            firstGlyph.waveIndex - 0.8f
        }
        val endCenter = lastGlyph.waveIndex + 0.8f
        // Adjacent words share a centre at their boundary, so fast words do not restart the wave.
        val centerProgress = smoothStep((progress / 0.9f).coerceIn(0f, 1f))
        val center = startCenter + (endCenter - startCenter) * centerProgress

        var amplitude = 0f
        for (index in starts.indices) {
            val elapsed = positionMs - starts[index]
            val duration = durations[index]
            val shortWord = duration <= SHORT_WORD_MS
            if (elapsed < 0L && (!shortWord || index == 0 || elapsed < -MIN_RISE_MS.toLong())) continue
            val endMs = starts[index] + duration
            if (positionMs - endMs > MIN_FALL_MS) continue
            val attack = if (shortWord && index > 0) {
                smoothStep((elapsed.toFloat() + MIN_RISE_MS) / MIN_RISE_MS)
            } else smoothStep(elapsed.toFloat() / MIN_RISE_MS)
            val release = if (positionMs <= endMs) 1f else {
                1f - smoothStep((positionMs - endMs).toFloat() / MIN_FALL_MS)
            }
            val strength = if (shortWord) SHORT_WORD_STRENGTH else 1f
            amplitude = maxOf(amplitude, strength * attack * release)
        }

        val lastUnit = starts.lastIndex
        if (unit == lastUnit && settleUntilMs != null) {
            val lastWordEnd = starts[lastUnit] + durations[lastUnit]
            if (settleUntilMs > lastWordEnd && positionMs > lastWordEnd && positionMs < settleUntilMs) {
                val remaining = (settleUntilMs - positionMs).toFloat() / (settleUntilMs - lastWordEnd).toFloat()
                amplitude = maxOf(amplitude, SETTLE_STRENGTH * smoothStep(remaining))
            }
        }

        if (amplitude <= MIN_VISIBLE_ENVELOPE) return
        val sigma = if (durations[unit] <= SHORT_WORD_MS) SHORT_WORD_SIGMA else WAVE_SIGMA
        val denominator = 2f * sigma * sigma
        for (index in glyphs.indices) {
            val glyph = glyphs[index]
            if (glyph.line != firstGlyph.line) continue
            val distance = glyph.waveIndex - center
            var profile = exp(-(distance * distance / denominator).toDouble()).toFloat()
            if (durations[unit] <= SHORT_WORD_MS && glyph.unit == unit) {
                profile = maxOf(profile, SHORT_WORD_FLOOR)
            }
            val envelope = amplitude * profile
            glyph.envelope = envelope
            if (envelope > MIN_VISIBLE_ENVELOPE) active[activeCount++] = index
        }
    }

    private fun updateLegacy(positionMs: Long) {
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
        var waveIndex: Float = 0f,
        var phaseStart: Double = 0.0,
        var phaseDuration: Double = 1.0,
    ) {
        val pivotX get() = (left + right) * 0.5f
        var clipLeft = left
        var clipRight = right
        var clipTop = top
        var clipBottom = bottom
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
        if (continuousWave) {
            val linePositions = IntArray(layout.lineCount)
            for (glyph in glyphs) {
                glyph.waveIndex = linePositions[glyph.line].toFloat()
                linePositions[glyph.line]++
            }
        } else {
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

    private companion object {
        val NO_GLYPHS = IntArray(0)
        const val MIN_RISE_MS = 260f
        const val MIN_FALL_MS = 320L
        const val SHORT_WORD_MS = 300L
        const val SHORT_WORD_STRENGTH = 0.32f
        const val SHORT_WORD_SIGMA = 2.4f
        const val SHORT_WORD_FLOOR = 0.35f
        const val WAVE_SIGMA = 1.8f
        const val SETTLE_STRENGTH = 0.18f
        const val MIN_VISIBLE_ENVELOPE = 0.003f
    }
}

internal fun lyricsWordLineLiftDp(positionMs: Long, startMs: Long, endMs: Long): Float {
    if (positionMs <= startMs || positionMs >= endMs || endMs <= startMs) return 0f
    val rise = smoothStep((positionMs - startMs).toFloat() / 240f)
    val fall = smoothStep((endMs - positionMs).toFloat() / 300f)
    return 0.8f * rise * fall
}

private fun smoothStep(value: Float): Float {
    val t = value.coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

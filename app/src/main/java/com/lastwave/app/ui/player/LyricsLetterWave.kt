package com.lastwave.app.ui.player

import android.graphics.Paint
import android.graphics.Path
import android.graphics.Region
import android.icu.text.BreakIterator
import android.os.Build
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.text.TextLayoutResult
import java.util.Locale
import kotlin.math.roundToInt

/** Shaped clusters and clips are cached once; frames change only canvas transforms. */
internal class LyricsLetterWave(
    vocal: StagedVocal,
    layout: TextLayoutResult,
    smoothMotion: Boolean = false,
    endMs: Long? = null,
    private val motionScale: Float = 1f,
) {
    private val timing = LyricsWordTiming(vocal.units, vocal.endMs)
    private val glyphs = cacheGlyphs(vocal, layout)
    private val waveTiming = if (smoothMotion) WaveLyricsTiming(
        vocal.units,
        endMs,
        IntArray(glyphs.size) { glyphs[it].unit },
        FloatArray(glyphs.size) { glyphs[it].progressStart },
        FloatArray(glyphs.size) { glyphs[it].progressEnd },
    ) else null
    private val vocalStartMs = vocal.units.firstOrNull()?.timeMs ?: vocal.startMs
    private val firstByUnit = IntArray(vocal.units.size) { -1 }
    private val lastByUnit = IntArray(vocal.units.size) { -1 }
    private val active = IntArray(3)
    private val paint = Paint()
    private val highlightPath = Path()
    private var lastPosition = Long.MIN_VALUE
    private var activeCount = 0

    init {
        for (i in glyphs.indices) {
            val unit = glyphs[i].unit
            if (firstByUnit[unit] < 0) firstByUnit[unit] = i
            lastByUnit[unit] = i
        }
    }

    fun activation(positionMs: Long, focusActivation: Float): Float =
        waveTiming?.let { waveLyricsActivation(positionMs, vocalStartMs, it.completionMs, focusActivation) }
            ?: focusActivation

    fun draw(
        scope: ContentDrawScope,
        positionMs: Long,
        liftPx: Float,
        glowOnly: Boolean = false,
        highlightOnly: Boolean = false,
        strength: Float = 1f,
    ) {
        if (strength <= 0f) {
            if (!glowOnly && !highlightOnly) scope.drawContent()
            return
        }
        update(positionMs)
        val canvas = scope.drawContext.canvas.nativeCanvas
        if (highlightOnly) {
            highlightPath.rewind()
            for (glyph in glyphs) {
                if (glyph.fill >= 1f && glyph.envelope == 0f) {
                    highlightPath.addRect(glyph.clipLeft, glyph.clipTop, glyph.clipRight, glyph.clipBottom, Path.Direction.CW)
                }
            }
            val saved = canvas.save()
            canvas.clipPath(highlightPath)
            scope.drawContent()
            canvas.restoreToCount(saved)
        } else if (!glowOnly) {
            val saved = canvas.save()
            for (i in 0 until activeCount) {
                val glyph = glyphs[active[i]]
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
        for (i in glyphs.indices) {
            val glyph = glyphs[i]
            val opacity = when {
                glowOnly -> glyph.envelope * strength
                highlightOnly -> if (glyph.envelope > 0f || glyph.fill < 1f) glyph.fill else 0f
                glyph.envelope > 0f -> 1f
                else -> 0f
            }
            if (opacity <= 0f) continue
            val saved = canvas.save()
            val envelope = if (glyph.canMove) glyph.envelope * strength * motionScale else 0f
            val scale = 1f + 0.035f * envelope
            canvas.translate(0f, -liftPx * envelope)
            canvas.scale(scale, scale, glyph.pivotX, glyph.baseline)
            canvas.clipRect(glyph.clipLeft, glyph.clipTop, glyph.clipRight, glyph.clipBottom)
            if (opacity < 1f) {
                paint.alpha = (255f * opacity).roundToInt().coerceIn(0, 255)
                canvas.saveLayer(glyph.clipLeft, glyph.clipTop, glyph.clipRight, glyph.clipBottom, paint)
            }
            scope.drawContent()
            canvas.restoreToCount(saved)
        }
    }

    private fun update(positionMs: Long) {
        if (positionMs == lastPosition) return
        lastPosition = positionMs
        activeCount = 0
        waveTiming?.let { motion ->
            val center = motion.center(positionMs)
            val amplitude = motion.amplitude(positionMs)
            for (i in glyphs.indices) {
                val glyph = glyphs[i]
                glyph.fill = motion.fill(glyph.unit, glyph.progressStart, glyph.progressEnd, positionMs)
                glyph.envelope = waveLetterEnvelope(i - center, amplitude)
                if (glyph.envelope > 0f && activeCount < active.size) active[activeCount++] = i
            }
            return
        }
        for (glyph in glyphs) {
            glyph.envelope = 0f
            glyph.fill = 0f
        }
        val unit = timing.indexAt(positionMs)
        if (unit !in firstByUnit.indices) return
        val progress = timing.progress(unit, positionMs)
        val first = firstByUnit[unit]
        val last = lastByUnit[unit]
        var center = last + 0.5f
        if (first >= 0) {
            for (i in first..last) {
                val glyph = glyphs[i]
                if (progress <= glyph.progressEnd) {
                    val fraction = ((progress - glyph.progressStart) /
                        (glyph.progressEnd - glyph.progressStart).coerceAtLeast(0.0001f)).coerceIn(0f, 1f)
                    center = i - 0.5f + fraction
                    break
                }
            }
        }
        val amplitude = timing.amplitude(unit, positionMs)
        for (i in glyphs.indices) {
            val glyph = glyphs[i]
            glyph.fill = when {
                glyph.unit < unit -> 1f
                glyph.unit > unit -> 0f
                else -> lyricSmoothStep((progress - glyph.progressStart) /
                    (glyph.progressEnd - glyph.progressStart).coerceAtLeast(0.0001f))
            }
            val envelope = if (first >= 0) amplitude * lyricLetterEnvelope(i - center) else 0f
            glyph.envelope = envelope
            if (envelope > 0f && activeCount < active.size) active[activeCount++] = i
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
        val canMove: Boolean,
    ) {
        val pivotX get() = (left + right) * 0.5f
        var clipLeft = left
        var clipRight = right
        var clipTop = top
        var clipBottom = bottom
        var progressStart = 0f
        var progressEnd = 1f
        var envelope = 0f
        var fill = 0f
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
                    glyphs += Glyph(end, unit, line, left, right, top, bottom, layout.getLineBaseline(line), lyricClusterMovesIndependently(text, start, end))
                }
            }
            start = end
            end = boundaries.next()
        }
        glyphs.removeAll { it.right <= it.left }
        val widths = FloatArray(vocal.units.size)
        for (glyph in glyphs) widths[glyph.unit] += glyph.right - glyph.left
        val advances = FloatArray(widths.size)
        for (glyph in glyphs) {
            val width = widths[glyph.unit].coerceAtLeast(0.01f)
            glyph.progressStart = advances[glyph.unit] / width
            advances[glyph.unit] += glyph.right - glyph.left
            glyph.progressEnd = advances[glyph.unit] / width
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

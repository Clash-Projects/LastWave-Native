package com.lastwave.app.ui.player.lyricsshare

import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Shader
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.lastwave.app.ui.skin.pieceProgress
import java.util.Locale
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.sin

private const val UNSUNG = 0.36f
private const val SUNG_BEFORE = 0.6f
private const val FADE_MS = 300f
private const val SCROLL_LEAD_MS = 220
private const val SCROLL_MS = 480f

internal fun Int.alpha(alpha: Float): Int = (this and 0xFFFFFF) or (((this ushr 24) * alpha.coerceIn(0f, 1f)).toInt() shl 24)

internal fun ease(x: Float): Float = x.coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }

/** Colours of the words: sung or still, and the one a karaoke look picks them out with. */
internal class LyricInk(val text: Int, val accent: Int, val onAccent: Int)

/**
 * The picked lines set in one size, and how each looks at a moment of the song. A null time is a still
 * card: every line stands there in full.
 */
internal class ShareLyricText(
    val lines: List<ShareLine>,
    val paint: TextPaint,
    private val width: Float,
    align: ShareAlign,
    private val gap: Float,
    spacing: Float = 1.12f,
    caps: Boolean = false,
) {
    val layouts: List<StaticLayout> = lines.map { line ->
        // A script whose capitals are longer (ß) would no longer match the words' places.
        val text = if (caps) line.text.uppercase(Locale.ROOT).takeIf { it.length == line.text.length } ?: line.text else line.text
        StaticLayout.Builder.obtain(text, 0, text.length, paint, ceil(width).toInt().coerceAtLeast(1))
            .setAlignment(
                when (align) {
                    ShareAlign.CENTER -> Layout.Alignment.ALIGN_CENTER
                    ShareAlign.END -> Layout.Alignment.ALIGN_OPPOSITE
                    else -> Layout.Alignment.ALIGN_NORMAL
                },
            )
            .setLineSpacing(0f, spacing)
            .setIncludePad(false)
            .build()
    }
    private val tops = FloatArray(lines.size).also { tops ->
        for (i in 1 until lines.size) tops[i] = tops[i - 1] + layouts[i - 1].height + gap
    }
    val height: Float = if (lines.isEmpty()) 0f else tops.last() + layouts.last().height
    val tallest: Float = layouts.maxOfOrNull { it.height }?.toFloat() ?: 0f

    private val sungPath = Path()
    private val wordPath = Path()
    private val box = RectF()

    /** Where line [i]'s letters start and end, however it is aligned. */
    fun span(i: Int): ClosedFloatingPointRange<Float> = layouts[i].let { layout ->
        val rows = 0 until layout.lineCount
        rows.minOf { layout.getLineLeft(it) }..rows.maxOf { layout.getLineRight(it) }
    }

    /** A word cut in two at a row's end, which a smaller size would keep whole. */
    fun breaksWords(): Boolean = layouts.any { layout ->
        (0 until layout.lineCount - 1).any { row ->
            val at = layout.getLineEnd(row)
            // Scripts from Thai on wrap between letters anyway.
            layout.text[at - 1].isLetterOrDigit() && layout.text[at].isLetterOrDigit() && layout.text[at].code < 0x0E00
        }
    }

    /** The line being sung at [t]; the first one before the clip gets to it. */
    fun active(t: Long): Int = lines.indexOfLast { it.startMs <= t }.coerceAtLeast(0)

    private fun scroll(t: Long, room: Float): Float {
        fun focus(i: Int) = (tops[i] + layouts[i].height / 2f - room * 0.45f).coerceIn(0f, height - room)
        val now = active(t + SCROLL_LEAD_MS)
        val moved = ease((t + SCROLL_LEAD_MS - lines[now].startMs) / SCROLL_MS)
        return if (now == 0) focus(0) else focus(now - 1) + (focus(now) - focus(now - 1)) * moved
    }

    /**
     * Draws the lines into [area], scrolling with the song when they do not fit. [behind] draws under a line,
     * in its own coordinates; [shift] moves a line sideways.
     */
    fun draw(
        canvas: Canvas,
        area: RectF,
        t: Long?,
        look: ShareKaraoke,
        ink: LyricInk,
        center: Float = 0.5f,
        shift: (Int) -> Float = { 0f },
        behind: ((Canvas, Int, Float) -> Unit)? = null,
    ) {
        if (lines.isEmpty()) return
        val room = area.height()
        val scrolls = t != null && height > room
        val top = if (scrolls) area.top - scroll(t, room) else area.top + (room - height).coerceAtLeast(0f) * center
        val layer = canvas.save()
        if (scrolls) {
            canvas.clipRect(0f, area.top, area.right * 2, area.bottom)
            canvas.saveLayer(0f, area.top, area.right * 2, area.bottom, null)
        }
        lines.indices.forEach { i ->
            val y = top + tops[i]
            if (y > area.bottom || y + layouts[i].height < area.top) return@forEach
            canvas.save()
            canvas.translate(area.left + shift(i), y)
            behind?.invoke(canvas, i, presence(i, t))
            drawLine(canvas, i, t, look, ink)
            canvas.restore()
        }
        if (scrolls) fadeEdges(canvas, area)
        canvas.restoreToCount(layer)
    }

    /** Only the line being sung, fading in and out, like a film's subtitles. */
    fun drawSingle(canvas: Canvas, area: RectF, t: Long, look: ShareKaraoke, ink: LyricInk) {
        val i = active(t)
        canvas.save()
        canvas.translate(area.left, area.bottom - layouts[i].height)
        drawLine(canvas, i, t, look, ink)
        canvas.restore()
    }

    /** 0 to 1 as a line arrives; a still card has them all. */
    private fun presence(i: Int, t: Long?): Float = if (t == null) 1f else ease((t - lines[i].startMs + SCROLL_LEAD_MS) / FADE_MS)

    private fun fadeEdges(canvas: Canvas, area: RectF) {
        val edge = minOf(area.height() * 0.12f, paint.textSize)
        val fade = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT) }
        val right = area.right * 2
        fade.shader = LinearGradient(0f, area.top, 0f, area.top + edge, -0x1000000, 0, Shader.TileMode.CLAMP)
        canvas.drawRect(0f, area.top, right, area.top + edge, fade)
        fade.shader = LinearGradient(0f, area.bottom - edge, 0f, area.bottom, 0, -0x1000000, Shader.TileMode.CLAMP)
        canvas.drawRect(0f, area.bottom - edge, right, area.bottom, fade)
    }

    private fun text(canvas: Canvas, i: Int, color: Int) {
        paint.color = color
        layouts[i].draw(canvas)
    }

    private fun drawLine(canvas: Canvas, i: Int, t: Long?, look: ShareKaraoke, ink: LyricInk) {
        val line = lines[i]
        if (t == null) {
            if (look == ShareKaraoke.GLOW) glow(ink)
            text(canvas, i, ink.text)
            paint.clearShadowLayer()
            return
        }
        // A sung line steps back once the next one is on.
        val after = lines.getOrNull(i + 1)?.let { ease((t - maxOf(line.endMs, it.startMs)) / FADE_MS) } ?: 0f
        val strength = 1f - (1f - SUNG_BEFORE) * after
        val word = sungAt(i, t)
        val started = if (line.words.isEmpty()) ease((t - line.startMs) / FADE_MS) else 1f
        if (look != ShareKaraoke.TYPE) text(canvas, i, ink.text.alpha(UNSUNG))
        if (sungPath.isEmpty || started == 0f) return

        val marker = look == ShareKaraoke.MARKER
        if (marker) {
            paint.color = ink.accent.alpha(strength * started)
            canvas.drawPath(sungPath, paint)
        }
        canvas.save()
        canvas.clipPath(sungPath)
        if (look == ShareKaraoke.GLOW) glow(ink)
        text(canvas, i, (if (marker) ink.onAccent else ink.text).alpha(strength * started))
        paint.clearShadowLayer()
        canvas.restore()

        if (look == ShareKaraoke.POP && word != null) pop(canvas, i, word, ((t - word.startMs).toFloat() / (word.endMs - word.startMs)).coerceIn(0f, 1f), ink)
    }

    private fun glow(ink: LyricInk) = paint.setShadowLayer(paint.textSize * 0.3f, 0f, 0f, ink.accent)

    /** The word being sung jumps up in the accent colour and lands again. */
    private fun pop(canvas: Canvas, i: Int, word: ShareWord, progress: Float, ink: LyricInk) {
        val jump = sin(progress * PI).toFloat()
        layouts[i].getSelectionPath(word.start, word.end, wordPath)
        wordPath.computeBounds(box, true)
        if (box.isEmpty) return
        canvas.save()
        canvas.translate(0f, -paint.textSize * 0.1f * jump)
        canvas.scale(1f + 0.14f * jump, 1f + 0.14f * jump, box.centerX(), box.bottom)
        canvas.clipPath(wordPath)
        text(canvas, i, ink.accent)
        canvas.restore()
    }

    /** Fills [sungPath] with what is sung of line [i] and gives the word being sung. */
    private fun sungAt(i: Int, t: Long): ShareWord? {
        val line = lines[i]
        val layout = layouts[i]
        sungPath.reset()
        if (t < line.startMs) return null
        if (line.words.isEmpty()) {
            layout.getSelectionPath(0, layout.text.length, sungPath)
            return null
        }
        val done = line.words.lastOrNull { it.endMs <= t }
        if (done != null) layout.getSelectionPath(0, done.end, sungPath)
        val word = line.words.firstOrNull { t in it.startMs until it.endMs } ?: return null
        val progress = (t - word.startMs).toFloat() / (word.endMs - word.startMs)
        val rows = (layout.getLineForOffset(word.start)..layout.getLineForOffset(word.end - 1)).map { row ->
            maxOf(word.start, layout.getLineStart(row)) to minOf(word.end, layout.getLineEnd(row))
        }
        val widths = rows.map { (from, to) -> paint.measureText(layout.text, from, to) }
        val all = widths.sum().coerceAtLeast(1f)
        var before = 0f
        rows.forEachIndexed { n, (from, _) ->
            val row = layout.getLineForOffset(from)
            val sung = widths[n] * pieceProgress(before / all, (before + widths[n]) / all, progress)
            before += widths[n]
            val x = layout.getPrimaryHorizontal(from)
            val rtl = layout.isRtlCharAt(from)
            sungPath.addRect(if (rtl) x - sung else x, layout.getLineTop(row).toFloat(), if (rtl) x else x + sung, layout.getLineBottom(row).toFloat(), Path.Direction.CW)
        }
        return word
    }

    companion object {
        /** The largest size from [max] down whose lines fit [height]; lines that scroll only have to fit one by one. */
        fun fitted(max: Float, min: Float, height: Float, scrolls: Boolean, make: (Float) -> ShareLyricText): ShareLyricText {
            var size = max
            while (true) {
                val text = make(size)
                val fits = if (scrolls) text.tallest <= height * 0.7f else text.height <= height
                if (size <= min || fits && !text.breaksWords()) return text
                size *= 0.93f
            }
        }
    }
}

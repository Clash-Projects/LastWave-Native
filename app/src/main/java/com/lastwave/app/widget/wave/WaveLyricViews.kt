package com.lastwave.app.widget.wave

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.os.Build
import android.text.Layout
import android.text.SpannableString
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextPaint
import android.text.style.AlignmentSpan
import android.text.style.ForegroundColorSpan
import android.util.TypedValue
import android.widget.RemoteViews
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.ColorUtils
import com.lastwave.app.R
import com.lastwave.app.data.lyrics.VocalRole
import java.text.BreakIterator

/**
 * Karaoke in a widget. A widget can't run our code, so it gets the next second as ready-made
 * frames inside a ViewFlipper, and the launcher plays them by itself.
 */
internal object WaveLyricViews {
    private const val FRAME_MS = 40L

    /** Extra frames for a late next update: past the last frame the flipper starts over. */
    private const val SPARE_FRAMES = 12

    /** The launcher's own delay between two flips, taken off so the frames don't fall behind the song. */
    private const val FLIP_COST_MS = 2L
    private const val STILL_MS = 3_600_000

    private const val PAGE_STEP_MS = 200L

    /** Enough to reach the next redraw, which comes within 6 seconds. */
    private const val PAGE_FRAMES = 35

    /** An update this soon after a line starts is the one that brings it in. */
    private const val ENTER_MS = 300L
    private const val WAITING = 0x80FFFFFF.toInt()
    private const val LEAST_DP = 12f

    /** The biggest text size at which a line fits, or the smallest one and the rows that fit then. */
    class Fit(val sizeDp: Float, private val layout: StaticLayout, val rows: Int) {
        /** How many screens of [rows] the whole line needs. */
        val pages: Int = (layout.lineCount + rows - 1) / rows

        fun pageStart(page: Int): Int =
            layout.getLineStart((page * rows).coerceAtMost((layout.lineCount - rows).coerceAtLeast(0)))

        /** Where the visible part starts, so that the row with [char] shows. */
        fun startFor(char: Int): Int = layout.getLineStart(
            layout.getLineForOffset(char).coerceAtMost((layout.lineCount - rows).coerceAtLeast(0)),
        )
    }

    fun fit(context: Context, text: String, widthDp: Float, heightDp: Float, mostDp: Float): Fit {
        val density = context.resources.displayMetrics.density
        val typeface = Typeface.create(ResourcesCompat.getFont(context, R.font.google_sans_flex), Typeface.BOLD)
        val words = BreakIterator.getLineInstance().also { it.setText(text) }
        // A hair narrower than the real box, so a rounding difference never wraps a line we counted as fitting.
        val width = (widthDp * density * 0.98f).toInt().coerceAtLeast(1)
        val height = heightDp * density
        var size = mostDp.coerceAtLeast(LEAST_DP)
        while (true) {
            val paint = TextPaint(TextPaint.ANTI_ALIAS_FLAG).apply {
                this.typeface = typeface
                textSize = size * density
            }
            val layout = StaticLayout.Builder.obtain(text, 0, text.length, paint, width)
                .setIncludePad(false)
                .apply { if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) setUseLineSpacingFromFallbacks(true) }
                .build()
            val wholeWords = (0 until layout.lineCount - 1).all { words.isBoundary(layout.getLineEnd(it)) }
            if (layout.height <= height && wholeWords) return Fit(size, layout, layout.lineCount)
            if (size <= LEAST_DP) {
                return Fit(size, layout, (height / layout.getLineBottom(0).coerceAtLeast(1)).toInt().coerceAtLeast(1))
            }
            // Few steps, so lines of similar length keep the same size.
            size = (size * 0.86f).coerceAtLeast(LEAST_DP)
        }
    }

    fun line(
        context: Context, line: WaveLyricLine, positionMs: Long, speed: Float,
        widthDp: Float, heightDp: Float, mostDp: Float,
    ): RemoteViews {
        val fit = fit(context, line.text, widthDp, heightDp, mostDp)
        val frames = frames(line, positionMs, speed, fit)
        val entering = positionMs - line.startMs in 0..ENTER_MS
        val views = RemoteViews(context.packageName,
            if (entering) R.layout.widget_wave_lyric_line_enter else R.layout.widget_wave_lyric_line)
        views.setInt(R.id.wave_lyric_flipper, "setFlipInterval",
            if (frames.size > 1) (stepMs(line, fit) - FLIP_COST_MS).toInt() else STILL_MS)
        frames.forEach { text ->
            views.addView(R.id.wave_lyric_flipper, RemoteViews(context.packageName, R.layout.widget_wave_lyric_frame).apply {
                setTextViewText(R.id.wave_lyric_frame, text)
                setTextViewTextSize(R.id.wave_lyric_frame, TypedValue.COMPLEX_UNIT_DIP, fit.sizeDp)
                setInt(R.id.wave_lyric_frame, "setMaxLines", fit.rows)
            })
        }
        return views
    }

    /** With no words to follow, a line too long to show at once turns its pages while it lasts. */
    private fun isPaged(line: WaveLyricLine, fit: Fit) = line.units.isEmpty() && fit.pages > 1

    private fun stepMs(line: WaveLyricLine, fit: Fit) = if (isPaged(line, fit)) PAGE_STEP_MS else FRAME_MS

    private fun frames(line: WaveLyricLine, positionMs: Long, speed: Float, fit: Fit): List<CharSequence> {
        val paged = isPaged(line, fit)
        val count = when {
            paged -> PAGE_FRAMES
            line.isMoving(positionMs) -> (WaveLyricSheet.CHUNK_MS / FRAME_MS).toInt() + SPARE_FRAMES
            else -> 1
        }
        val moments = List(count) { index ->
            val at = positionMs + (index * stepMs(line, fit) * speed).toLong()
            val from = if (paged) fit.pageStart(line.pageAt(at, fit.pages)) else fit.startFor(line.charAt(at))
            from to line.levelsAt(at)
        }
        // Nothing changes in a pause between two words, so there is nothing to play.
        val still = moments.all { it.first == moments[0].first && it.second.contentEquals(moments[0].second) }
        return (if (still) moments.take(1) else moments).map { (from, levels) -> coloured(line, from, levels) }
    }

    private fun coloured(line: WaveLyricLine, from: Int, levels: IntArray): CharSequence {
        val text = SpannableString(line.text.substring(from))
        var start = 0
        while (start < levels.size) {
            var end = start + 1
            while (end < levels.size && levels[end] == levels[start]) end++
            val left = line.clusters[start] - from
            val right = line.clusters[end] - from
            if (right > 0 && levels[start] < WaveLyricLine.LEVELS) {
                text.setSpan(ForegroundColorSpan(ColorUtils.blendARGB(WAITING, Color.WHITE,
                    levels[start].toFloat() / WaveLyricLine.LEVELS)), left.coerceAtLeast(0), right, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            start = end
        }
        // A duet's second voice sings from the other side.
        val side = when (line.role) {
            VocalRole.DUET_RIGHT -> Layout.Alignment.ALIGN_OPPOSITE
            VocalRole.UNISON_CENTER -> Layout.Alignment.ALIGN_CENTER
            else -> null
        }
        if (side != null) text.setSpan(AlignmentSpan.Standard(side), 0, text.length, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
        return text
    }
}

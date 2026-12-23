package com.lastwave.app.tv

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.style.ResolvedTextDirection
import com.lastwave.app.data.lyrics.LyricSyllable
import com.lastwave.app.playback.PlaybackProgressState
import com.lastwave.app.ui.player.LyricsPlaybackClock
import com.lastwave.app.ui.player.StagedVocal
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withTimeoutOrNull

/** The song ticks every 60 ms while it plays, so a longer silence means it stopped. */
private const val TICK_GAP_MS = 200L

/** Without an end time a word is filled for at most this long, also when the singer then pauses. */
private const val OPEN_WORD_MS = 1_500L

/**
 * One sung text, laid out once. Unsung ink is drawn at [rest]; the sung part is drawn over it at [lit],
 * so becoming the current line and filling up only ever repaint.
 */
@Composable
internal fun TvKaraokeText(
    vocal: StagedVocal,
    style: TextStyle,
    ink: Color,
    rest: () -> Float,
    lit: () -> Float,
    positionMs: () -> Long,
    modifier: Modifier = Modifier,
) {
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    Text(
        vocal.text,
        modifier.fillMaxWidth().drawWithCache {
            val text = layout
            // Measured only once the line is sung.
            val runs by lazy(LazyThreadSafetyMode.NONE) { if (text == null) emptyList() else tvFillRuns(vocal, text) }
            val fade = listOf(ink, ink.copy(alpha = 0f))
            onDrawWithContent {
                val strength = lit()
                when {
                    text == null -> drawContent()
                    !vocal.isWordSynced -> drawText(text, ink.copy(alpha = rest() + (1f - rest()) * strength))
                    else -> {
                        drawText(text, ink.copy(alpha = rest()))
                        if (strength > 0f) drawFill(text, runs, positionMs(), fade, strength)
                    }
                }
            }
        },
        color = ink, style = style, onTextLayout = { layout = it },
    )
}

private fun DrawScope.drawFill(text: TextLayoutResult, runs: List<TvFillRun>, positionMs: Long, fade: List<Color>, strength: Float) {
    val ink = fade.first().copy(alpha = strength)
    val last = runs.lastOrNull()
    if (last == null || last.edge(positionMs) == last.to) return drawText(text, ink)
    for (run in runs) {
        val edge = run.edge(positionMs)
        if (edge == run.from) continue
        val softness = (run.bottom - run.top) * 0.35f
        val soft = if (run.rtl) -softness else softness
        if (edge == run.to) {
            clipRect(minOf(run.from, run.to) - softness, run.top, maxOf(run.from, run.to) + softness, run.bottom) { drawText(text, ink) }
        } else {
            // Runs a little ahead of the edge, so the soft end has left the text when the last word is over.
            val head = edge + soft * (edge - run.from) / (run.to - run.from)
            clipRect(minOf(run.from - soft, head), run.top, maxOf(run.from - soft, head), run.bottom) {
                drawText(text, Brush.horizontalGradient(fade, startX = head - soft, endX = head), alpha = strength)
            }
        }
    }
}

/** A stretch of one visual line that is read in one direction, and how far its fill has come. */
internal class TvFillRun(val line: Int, val rtl: Boolean, val from: Float, val top: Float, val bottom: Float) {
    private val starts = ArrayList<Long>()
    private val ends = ArrayList<Long>()
    private val edges = ArrayList<Float>()
    var to = from
        private set

    /** Between [startMs] and [endMs] the fill moves on to [edge]. */
    fun add(startMs: Long, endMs: Long, edge: Float) {
        starts += startMs
        ends += endMs
        edges += edge
        to = edge
    }

    fun edge(positionMs: Long): Float {
        var x = from
        for (i in starts.indices) {
            if (positionMs < starts[i]) break
            x = if (positionMs >= ends[i]) edges[i]
            else x + (edges[i] - x) * (positionMs - starts[i]) / (ends[i] - starts[i])
        }
        return x
    }
}

/** Where every word is on screen and when it is filled. */
private fun tvFillRuns(vocal: StagedVocal, text: TextLayoutResult): List<TvFillRun> {
    class Piece(val line: Int, val rtl: Boolean, var left: Float, var right: Float)

    val ends = tvSyllableEnds(vocal.units, vocal.endMs)
    val runs = ArrayList<TvFillRun>()
    vocal.charRanges.forEachIndexed { unit, (first, end) ->
        // A word can wrap or change direction half way. Its parts share its time by their width.
        val pieces = ArrayList<Piece>()
        for (offset in first until end) {
            if (vocal.text[offset].isWhitespace()) continue
            val box = text.getBoundingBox(offset)
            val line = text.getLineForOffset(offset)
            val rtl = text.getBidiRunDirection(offset) == ResolvedTextDirection.Rtl
            val piece = pieces.lastOrNull()
            if (piece != null && piece.line == line && piece.rtl == rtl) {
                piece.left = minOf(piece.left, box.left)
                piece.right = maxOf(piece.right, box.right)
            } else pieces += Piece(line, rtl, box.left, box.right)
        }
        val width = pieces.fold(0f) { sum, piece -> sum + piece.right - piece.left }.coerceAtLeast(1f)
        val startMs = vocal.units[unit].timeMs
        var done = 0f
        for (piece in pieces) {
            val run = runs.lastOrNull()?.takeIf { it.line == piece.line && it.rtl == piece.rtl } ?: TvFillRun(
                piece.line, piece.rtl, if (piece.rtl) piece.right else piece.left, text.getLineTop(piece.line), text.getLineBottom(piece.line),
            ).also { runs += it }
            val before = done
            done += piece.right - piece.left
            val length = ends[unit] - startMs
            run.add(startMs + (length * (before / width)).toLong(), startMs + (length * (done / width)).toLong(), if (piece.rtl) piece.left else piece.right)
        }
    }
    return runs
}

/** When each word is over. Many sources leave the length out or let one word run into the next. */
internal fun tvSyllableEnds(units: List<LyricSyllable>, endMs: Long?): LongArray = LongArray(units.size) { i ->
    val start = units[i].timeMs
    val next = units.getOrNull(i + 1)?.timeMs?.takeIf { it >= start }
    val end = if (units[i].durationMs > 0L) start + units[i].durationMs
    else minOf(next ?: endMs?.takeIf { it > start } ?: (start + 400L), start + OPEN_WORD_MS)
    minOf(end, next ?: end)
}

/** Moves [position] on every frame between the player's ticks. Runs until cancelled, but only asks for frames while the song moves. */
internal suspend fun followTvPlayhead(progress: StateFlow<PlaybackProgressState>, speed: Float, position: MutableLongState) {
    val clock = LyricsPlaybackClock(progress.value.positionMs, System.nanoTime())
    var lastTick = System.nanoTime() - TICK_GAP_MS * 1_000_000L
    progress.map { it.positionMs }.distinctUntilChanged().collectLatest { tick ->
        val now = System.nanoTime()
        // A single tick is a seek while paused; only a second one soon after it means the song plays.
        val moving = now - lastTick < TICK_GAP_MS * 1_000_000L
        lastTick = now
        clock.setPlayback(moving, speed, now)
        clock.observe(tick, now)
        position.longValue = clock.frame(now)
        if (moving) {
            withTimeoutOrNull(TICK_GAP_MS) { while (true) withFrameNanos { position.longValue = clock.frame(it) } }
            clock.setPlayback(false, speed, System.nanoTime())
        }
    }
}

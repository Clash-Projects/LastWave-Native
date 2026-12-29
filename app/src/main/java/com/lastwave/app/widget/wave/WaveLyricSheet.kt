package com.lastwave.app.widget.wave

import com.lastwave.app.data.lyrics.LyricLine
import com.lastwave.app.data.lyrics.VocalRole
import com.lastwave.app.ui.player.LyricsWordTiming
import java.text.BreakIterator
import kotlin.math.roundToInt

/** Characters [from] until [to] of a line, sung from [startMs] to [endMs]. */
internal data class WaveLyricUnit(val startMs: Long, val endMs: Long, val from: Int, val to: Int)

internal data class WaveLyricLine(
    val startMs: Long,
    /** [Long.MAX_VALUE] when the source gives no end. */
    val endMs: Long,
    val text: String,
    /** Empty for a line with no word timings: it lights up whole. */
    val units: List<WaveLyricUnit>,
    val role: VocalRole = VocalRole.LEAD_LEFT,
    /** Dots that fill up while nobody sings. */
    val isBreak: Boolean = false,
) {
    /** Letters with their accents and joined signs, which must never get two colours. */
    val clusters: IntArray by lazy {
        val iterator = BreakIterator.getCharacterInstance().also { it.setText(text) }
        generateSequence(iterator.first()) { iterator.next() }.takeWhile { it != BreakIterator.DONE }.toList().toIntArray()
    }

    fun isMoving(positionMs: Long): Boolean = units.isNotEmpty() && positionMs < units.last().endMs

    /** Which of [pages] shows, sharing the line's time equally so the last one is always seen. */
    fun pageAt(positionMs: Long, pages: Int): Int {
        val length = if (endMs == Long.MAX_VALUE) UNKNOWN_PAGE_MS * pages else (endMs - startMs).coerceAtLeast(1L)
        return ((positionMs - startMs) * pages / length).coerceIn(0L, pages - 1L).toInt()
    }

    /** The character being sung, for keeping a long line's active row in view. */
    fun charAt(positionMs: Long): Int = units.lastOrNull { it.startMs <= positionMs }?.from ?: 0

    /** How brightly each cluster shows, 0 (waiting) to [LEVELS] (sung), with a soft edge at the voice. */
    fun levelsAt(positionMs: Long): IntArray {
        val count = clusters.size - 1
        if (units.isEmpty()) return IntArray(count) { if (positionMs >= startMs) LEVELS else 0 }
        val unit = units.lastOrNull { it.startMs <= positionMs } ?: return IntArray(count)
        val progress = ((positionMs - unit.startMs).toFloat() / (unit.endMs - unit.startMs).coerceAtLeast(1L)).coerceIn(0f, 1f)
        val head = unit.from + (unit.to - unit.from - 1 + SOFT_EDGE) * progress
        return IntArray(count) { index ->
            val at = clusters[index]
            when {
                at < unit.from -> LEVELS
                at >= unit.to -> 0
                else -> (((head - at) / SOFT_EDGE).coerceIn(0f, 1f) * LEVELS).roundToInt()
            }
        }
    }

    companion object {
        const val LEVELS = 10

        /** For a last line whose end the source doesn't give. */
        private const val UNKNOWN_PAGE_MS = 3_000L

        /** Characters the light needs to pass over one letter. */
        private const val SOFT_EDGE = 2.2f
    }
}

/** A song's synced lyrics, cut down to what the karaoke widget draws. */
internal class WaveLyricSheet private constructor(val lines: List<WaveLyricLine>) {
    /** -1 before the first line. */
    fun indexAt(positionMs: Long): Int = lines.indexOfLast { it.startMs <= positionMs }

    /** How long what was sent at [positionMs] stays right, in real time. */
    fun waitMs(positionMs: Long, speed: Float): Long {
        val next = lines.getOrNull(indexAt(positionMs) + 1) ?: return CHUNK_MS
        return ((next.startMs - positionMs) / speed.coerceAtLeast(0.1f)).toLong().coerceIn(MIN_WAIT_MS, CHUNK_MS)
    }

    companion object {
        /** The widget is sent this much karaoke at a time, so it is never further out of step than that. */
        const val CHUNK_MS = 1_000L
        private const val MIN_WAIT_MS = 60L

        /** A shorter silence is just a breath. */
        private const val BREAK_MS = 5_000L
        private const val BREAK_TEXT = "●  ●  ●"

        /** Null when the song has no line that can be followed. */
        fun of(source: List<LyricLine>): WaveLyricSheet? {
            if (source.all { it.timeMs <= 0L }) return null
            val lines = mutableListOf<WaveLyricLine>()
            source.filter { it.role != VocalRole.BACKGROUND_SUBLINE }.sortedBy { it.timeMs }.forEach { row ->
                val previous = lines.lastOrNull()
                // The next row, even an empty or "♪" one, ends the line before it.
                if (previous != null && previous.endMs > row.timeMs) lines[lines.lastIndex] = previous.copy(endMs = row.timeMs)
                if (row.text.none(Char::isLetterOrDigit)) return@forEach
                val silentFrom = lines.lastOrNull()?.endMs ?: 0L
                if (row.timeMs - silentFrom >= BREAK_MS) lines += breakLine(silentFrom, row.timeMs)
                lines += lineOf(row)
            }
            return lines.takeIf { it.isNotEmpty() }?.let(::WaveLyricSheet)
        }

        private fun breakLine(from: Long, to: Long): WaveLyricLine {
            val third = (to - from) / 3
            return WaveLyricLine(from, to, BREAK_TEXT, isBreak = true, units = BREAK_TEXT.indices.filter { BREAK_TEXT[it] == '●' }
                .mapIndexed { index, at -> WaveLyricUnit(from + third * index, from + third * (index + 1), at, at + 1) })
        }

        private fun lineOf(row: LyricLine): WaveLyricLine {
            val sung = row.syllables.filter { !it.isBackground && it.text.isNotBlank() }.sortedBy { it.timeMs }
            val end = if (row.durationMs > 0L) row.timeMs + row.durationMs else null
            if (sung.isEmpty()) return WaveLyricLine(row.timeMs, end ?: Long.MAX_VALUE, row.text.trim(), emptyList(), row.role)
            val timing = LyricsWordTiming(sung, end)
            fun unit(index: Int, from: Int, to: Int) =
                WaveLyricUnit(timing.starts[index], timing.starts[index] + timing.durations[index], from, to)

            var text = row.text.trim()
            var cursor = 0
            var units = sung.mapIndexedNotNull { index, word ->
                val token = word.text.trim()
                val at = text.indexOf(token, cursor)
                if (at < 0) null else unit(index, at, at + token.length).also { cursor = it.to }
            }
            if (units.size != sung.size) {
                // The words and the line disagree, and the words carry the timing.
                val rebuilt = StringBuilder()
                units = sung.mapIndexed { index, word ->
                    if (index > 0 && !word.appendToPrevious) rebuilt.append(' ')
                    val from = rebuilt.length
                    rebuilt.append(word.text.trim())
                    unit(index, from, rebuilt.length)
                }
                text = rebuilt.toString()
            }
            return WaveLyricLine(row.timeMs, maxOf(end ?: 0L, units.last().endMs), text, units, row.role)
        }
    }
}

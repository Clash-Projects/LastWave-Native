package com.lastwave.app.ui.player

import com.lastwave.app.data.lyrics.LyricSyllable
import kotlin.math.abs
import kotlin.math.cos

/** One timing source for letter reveal, lift and both glow layers. */
internal class LyricsWordTiming(units: List<LyricSyllable>, endMs: Long?) {
    val starts = LongArray(units.size) { units[it].timeMs }
    val durations = LongArray(units.size) { i ->
        val unit = units[i]
        val next = units.getOrNull(i + 1)?.timeMs
        val duration = when {
            unit.durationMs > 0L -> unit.durationMs
            next != null && next > unit.timeMs -> (next - unit.timeMs).coerceIn(120L, 1500L)
            endMs != null && endMs > unit.timeMs -> (endMs - unit.timeMs).coerceIn(150L, 1000L)
            else -> 350L
        }
        // Overlapping provider timestamps must not restart a half-finished wipe.
        if (next != null && next > unit.timeMs) minOf(duration, next - unit.timeMs) else duration
    }
    private val runStarts = starts.copyOf()
    private val runEnds = LongArray(units.size) { starts[it] + durations[it] }

    init {
        for (i in 1 until starts.size) {
            if (starts[i] <= runEnds[i - 1] + 140L) {
                runStarts[i] = runStarts[i - 1]
                runEnds[i] = maxOf(runEnds[i], runEnds[i - 1])
            }
        }
        for (i in starts.lastIndex - 1 downTo 0) {
            if (runStarts[i + 1] == runStarts[i]) runEnds[i] = runEnds[i + 1]
        }
    }

    fun indexAt(positionMs: Long): Int {
        var low = 0
        var high = starts.size
        while (low < high) {
            val mid = (low + high) ushr 1
            if (starts[mid] <= positionMs) low = mid + 1 else high = mid
        }
        return low - 1
    }

    fun progress(index: Int, positionMs: Long): Float =
        ((positionMs - starts[index]).toDouble() / durations[index].coerceAtLeast(1L)).toFloat().coerceIn(0f, 1f)

    fun amplitude(index: Int, positionMs: Long): Float =
        lyricSmoothStep((positionMs - runStarts[index]) / 80f) *
            (1f - lyricSmoothStep((positionMs - runEnds[index]) / 140f))
}

/** Compact support gives at most the sung cluster and its two neighbours.
 *  Both the value and slope reach zero before a neighbour leaves the window. */
internal fun lyricLetterEnvelope(distance: Float): Float {
    if (abs(distance) >= 1.5f) return 0f
    val c = cos(distance * (Math.PI / 3.0)).toFloat()
    return c * c
}

internal fun lyricSmoothStep(value: Float): Float {
    val t = value.coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

/** Cursive connections and Indic headlines cannot be split by independent rigid transforms.
 *  Their highlight and halos still travel; keeping the shaped ink at rest prevents torn joins. */
internal fun lyricClusterMovesIndependently(text: String, start: Int, end: Int): Boolean {
    var offset = start
    while (offset < end) {
        val codePoint = text.codePointAt(offset)
        when (Character.UnicodeScript.of(codePoint)) {
            Character.UnicodeScript.ARABIC, Character.UnicodeScript.SYRIAC,
            Character.UnicodeScript.MANDAIC, Character.UnicodeScript.NKO,
            Character.UnicodeScript.MONGOLIAN, Character.UnicodeScript.DEVANAGARI,
            Character.UnicodeScript.BENGALI, Character.UnicodeScript.GURMUKHI -> return false
            else -> Unit
        }
        offset += Character.charCount(codePoint)
    }
    return true
}

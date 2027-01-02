package com.lastwave.app.ui.player.lyricsshare

import com.lastwave.app.data.lyrics.LyricLine
import com.lastwave.app.data.lyrics.LyricSyllable

/** The longest karaoke clip; a line that would go past it is not taken at all. */
internal const val MAX_CLIP_MS = 60_000L
private const val LEAD_MS = 300L
private const val TAIL_MS = 450L

/** Used when neither the line nor the one after it says when it ends. */
private const val UNKNOWN_LINE_MS = 5_000L

/** The characters [start, end) of a line and when they are sung. */
data class ShareWord(val start: Int, val end: Int, val startMs: Long, val endMs: Long)

/** Where each timed word stands in [text]; empty when they do not match it, so the line lights up whole. */
internal fun shareWords(text: String, syllables: List<LyricSyllable>): List<ShareWord> {
    var from = 0
    return syllables.mapNotNull { syllable ->
        val word = syllable.text.trim()
        if (word.isEmpty()) return@mapNotNull null
        val at = text.indexOf(word, from, ignoreCase = true)
        if (at < 0) return if (syllable.isBackground) return@mapNotNull null else emptyList()
        from = at + word.length
        ShareWord(at, from, syllable.timeMs, syllable.timeMs + syllable.durationMs.coerceAtLeast(1))
    }
}

/** When [index] stops being sung: its last word, its own length, or the next line's start. */
internal fun lineEndMs(lines: List<LyricLine>, index: Int): Long {
    val line = lines[index]
    val next = lines.drop(index + 1).firstOrNull { it.timeMs > line.timeMs }?.timeMs
    val sung = line.syllables.maxOfOrNull { it.timeMs + it.durationMs }?.takeIf { it > line.timeMs }
    val end = sung ?: line.durationMs.takeIf { it > 0 }?.let { line.timeMs + it } ?: next ?: (line.timeMs + UNKNOWN_LINE_MS)
    return end.coerceIn(line.timeMs + 1, line.timeMs + MAX_CLIP_MS - LEAD_MS - TAIL_MS)
}

internal val LyricsSnapshot.canMakeClip: Boolean
    get() = trackInfo.track != null && lines.any { it.isTimed }

/** The part of the song a clip of these lines plays, on the lyrics' clock; null without times. */
internal fun clipRange(lines: List<ShareLine>): LongRange? {
    if (lines.isEmpty() || lines.any { !it.isTimed }) return null
    return (lines.first().startMs - LEAD_MS).coerceAtLeast(0)..(lines.maxOf { it.endMs } + TAIL_MS)
}

internal fun clipLengthMs(lines: List<ShareLine>): Long = clipRange(lines)?.let { it.last - it.first } ?: 0

/**
 * A tap while picking the lines of a clip: beyond the range it takes every line up to the tapped one, on an
 * edge it drops that line, anywhere else it starts over. Lines are only taken whole and within [maxMs].
 */
internal fun updateClipSelection(
    current: IntRange,
    tapped: Int,
    lines: List<ShareLine>,
    maxMs: Long = MAX_CLIP_MS,
    onCapReached: () -> Unit = {},
): IntRange {
    if (tapped !in lines.indices) return current
    if (current.isEmpty()) return tapped..tapped
    if (tapped in current) return when {
        current.first == current.last -> current
        tapped == current.first -> tapped + 1..current.last
        tapped == current.last -> current.first..tapped - 1
        else -> tapped..tapped
    }
    val wider = minOf(tapped, current.first)..maxOf(tapped, current.last)
    if (clipLengthMs(lines.slice(wider)) in 1..maxMs) return wider
    onCapReached()
    // Next to the range the tap meant "one more"; further away it can only mean "from here".
    return if (tapped == current.first - 1 || tapped == current.last + 1) current else tapped..tapped
}

/** As many of the lines from the start of [range] as fit a clip. */
internal fun fitClip(range: IntRange, lines: List<ShareLine>, maxMs: Long = MAX_CLIP_MS): IntRange {
    var last = range.last
    while (last > range.first && clipLengthMs(lines.slice(range.first..last)) !in 1..maxMs) last--
    return range.first..last
}

package com.lastwave.app.data.lyrics

/**
 * Word timing for the romanized copy of a lyric line (issue #1102).
 *
 * Romanization providers return one string per line, while the karaoke sweep
 * needs one timed unit per visible word. The romanized text is split at its
 * word separators and each token receives a share of the original line's
 * syllable timing, so the romanized sub-line lights up word by word in step
 * with the line above it. No network or cache format changes: the text stays
 * a plain string, only its display timing is derived here.
 */
object RomanizedSyllables {
    private val WHITESPACE = Regex("""[\s\u00A0\u3000]+""")
    private const val FALLBACK_UNIT_MS = 300L

    /** Whitespace-separated words of [text]. */
    fun tokenize(text: String): List<String> =
        text.trim().split(WHITESPACE).filter { it.isNotEmpty() }

    /**
     * True when [units] spell [text], ignoring whitespace. Used to trust
     * stored transliteration timings (TTML `x-roman` spans) only when they
     * describe the same displayed string.
     */
    fun spellsSame(units: List<LyricSyllable>, text: String): Boolean =
        units.joinToString("") { it.text }.filterNot { it.isWhitespace() } ==
            text.filterNot { it.isWhitespace() }

    /**
     * One timed unit per token of [romanized], timed from [source] (the
     * original line's syllables). When the source has no syllables (line-synced
     * lyrics) the line span [lineStartMs]..[lineEndMs] is shared by token
     * weight. Returns an empty list when [romanized] has no words.
     */
    fun align(
        romanized: String,
        source: List<LyricSyllable>,
        lineStartMs: Long,
        lineEndMs: Long? = null,
    ): List<LyricSyllable> {
        val rawTokens = tokenize(romanized)
        if (rawTokens.isEmpty()) return emptyList()

        // Lead timing drives the sweep; fall back to every syllable when the
        // row has only backing units.
        val timed = source
            .filter { it.text.isNotBlank() }
            .let { lead -> lead.filter { !it.isBackground }.ifEmpty { lead } }
            .sortedBy { it.timeMs }

        if (timed.isEmpty()) {
            val end = lineEndMs?.takeIf { it > lineStartMs }
                ?: (lineStartMs + rawTokens.size * FALLBACK_UNIT_MS)
            return distribute(rawTokens, lineStartMs, end)
        }

        // A single romanized word (common for Japanese "こんにちは" -> "konnichiwa")
        // is split across the source syllables so it still sweeps word by word.
        val tokens = if (rawTokens.size == 1 && timed.size > 1) {
            splitToken(rawTokens[0], timed.size).ifEmpty { rawTokens }
        } else rawTokens

        val sourceEnd = timed.maxOf { it.timeMs + it.durationMs }
        val finalEnd = when {
            sourceEnd > timed.first().timeMs -> sourceEnd
            lineEndMs != null && lineEndMs > timed.first().timeMs -> lineEndMs
            else -> timed.last().timeMs + tokens.size * FALLBACK_UNIT_MS
        }

        if (tokens.size == timed.size) {
            return tokens.mapIndexed { i, token ->
                val unit = timed[i]
                val nextStart = timed.getOrNull(i + 1)?.timeMs
                val end = when {
                    unit.durationMs > 0L -> unit.timeMs + unit.durationMs
                    nextStart != null && nextStart > unit.timeMs -> nextStart
                    i == timed.lastIndex -> finalEnd
                    else -> unit.timeMs
                }
                LyricSyllable(
                    timeMs = unit.timeMs,
                    durationMs = (end - unit.timeMs).coerceAtLeast(0L),
                    text = token,
                )
            }
        }

        // Token and source counts differ: map every token to a source unit by
        // index, then share each mapped group's span across its tokens. The
        // first word starts with the line and the last ends with the song.
        val count = tokens.size
        val sourceCount = timed.size
        val mapped = IntArray(count) { i ->
            ((i.toLong() * sourceCount) / count).toInt().coerceIn(0, sourceCount - 1)
        }
        val out = ArrayList<LyricSyllable>(count)
        var i = 0
        while (i < count) {
            var j = i
            while (j + 1 < count && mapped[j + 1] == mapped[i]) j++
            val groupStart = timed[mapped[i]].timeMs
            val nextGroupStart = if (j + 1 < count) timed[mapped[j + 1]].timeMs else finalEnd
            val groupEnd = maxOf(nextGroupStart, groupStart)
            val groupSize = j - i + 1
            val span = groupEnd - groupStart
            for (k in 0 until groupSize) {
                val start = groupStart + (span * k) / groupSize
                val end = groupStart + (span * (k + 1)) / groupSize
                out += LyricSyllable(
                    timeMs = start,
                    durationMs = (end - start).coerceAtLeast(0L),
                    text = tokens[i + k],
                )
            }
            i = j + 1
        }
        return out
    }

    /**
     * Timing for [text] shown as the romanized copy of [line].
     *
     * Stored [LyricLine.transliterationSyllables] win when they spell the same
     * text; otherwise the line's syllables time the words, falling back to the
     * line span (or [fallbackStartMs]..[fallbackEndMs]) for line-synced rows.
     */
    fun forLine(
        line: LyricLine?,
        text: String?,
        fallbackStartMs: Long = 0L,
        fallbackEndMs: Long? = null,
    ): List<LyricSyllable> {
        val clean = text?.trim().orEmpty()
        if (clean.isEmpty()) return emptyList()
        if (line != null) {
            val stored = line.transliterationSyllables.filter { it.text.isNotBlank() }
            if (stored.isNotEmpty() && spellsSame(stored, clean)) return stored
            val start = line.timeMs
            val source = line.syllables
            val end = line.durationMs.takeIf { it > 0L }?.let { start + it }
                ?: fallbackEndMs?.takeIf { it > start }
                ?: source.maxOfOrNull { it.timeMs + it.durationMs }?.takeIf { it > start }
            if (source.isNotEmpty() || end != null) {
                return align(clean, source, start, end)
            }
        }
        return if (fallbackEndMs != null && fallbackEndMs > fallbackStartMs) {
            align(clean, emptyList(), fallbackStartMs, fallbackEndMs)
        } else {
            emptyList()
        }
    }

    /** Splits one token into [pieces] chunks by code point, keeping every character. */
    private fun splitToken(token: String, pieces: Int): List<String> {
        if (pieces <= 1) return listOf(token)
        val codePoints = token.codePoints().toArray()
        if (codePoints.size < pieces) return listOf(token)
        val out = ArrayList<String>(pieces)
        var offset = 0
        for (i in 0 until pieces) {
            val end = if (i == pieces - 1) codePoints.size else ((i + 1) * codePoints.size) / pieces
            val count = end - offset
            if (count > 0) out += String(codePoints, offset, count)
            offset = end
        }
        return out
    }

    private fun distribute(tokens: List<String>, startMs: Long, endMs: Long): List<LyricSyllable> {
        val weights = tokens.map { tokenWeight(it) }
        val totalWeight = weights.sum().coerceAtLeast(1)
        val span = (endMs - startMs).coerceAtLeast(0L)
        val out = ArrayList<LyricSyllable>(tokens.size)
        var cursor = startMs
        var weightSoFar = 0
        for (i in tokens.indices) {
            weightSoFar += weights[i]
            val end = if (i == tokens.lastIndex) endMs else startMs + (span * weightSoFar) / totalWeight
            out += LyricSyllable(
                timeMs = cursor,
                durationMs = (end - cursor).coerceAtLeast(0L),
                text = tokens[i],
            )
            cursor = end
        }
        return out
    }

    private fun tokenWeight(token: String): Int {
        val letters = token.count { it.isLetterOrDigit() }
        return if (letters > 0) letters else 1
    }
}

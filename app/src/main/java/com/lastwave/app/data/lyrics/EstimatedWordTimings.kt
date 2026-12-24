package com.lastwave.app.data.lyrics

/**
 * Synthesizes word-level timing for line-synced lyrics so a line-synced source
 * (LRCLIB, LastWave Originals line-sync, etc.) gets a karaoke wipe without a
 * word-synced provider having matched.
 *
 * Estimation never touches results from providers that already reported word
 * sync — those keep their exact syllables. Estimation also never writes into
 * [LyricsRepository] results: [LyricsCollector] uploads word timings whenever
 * `LyricsResult.Success.isWordSynced` is true, provider short-circuiting keys
 * off `isWordSynced`, and downloads serialize syllables via `toLrc()`. All of
 * that must stay on real provider data.
 *
 * Estimation happens in `PlayerViewModel.publishLyrics`, purely on the UI side.
 */
object EstimatedWordTimings {

    /** A line with no tokens at all, or only background-only syllables, is left untouched. */
    fun estimateWordTimings(lines: List<LyricLine>): List<LyricLine> {
        if (lines.isEmpty()) return lines
        return lines.mapIndexed { index, line -> estimateLine(line, lines.getOrNull(index + 1)) }
    }

    private fun estimateLine(line: LyricLine, nextLine: LyricLine?): LyricLine {
        // Already word-synced: nothing to estimate.
        if (line.hasSyllables) return line

        // Background-only / marker rows are never estimation targets.
        if (line.role == VocalRole.BACKGROUND_SUBLINE || line.isMarker()) return line

        val text = line.text.trim()
        if (text.isEmpty()) return line

        val endMs = effectiveEndMs(line, nextLine)
        if (endMs - line.timeMs <= 0L) return line

        val tokens = tokenize(text)
        if (tokens.size < 2) return line

        val syllables = buildSyllables(tokens, line.timeMs, endMs)
        return line.copy(syllables = syllables)
    }

    private fun effectiveEndMs(line: LyricLine, nextLine: LyricLine?): Long {
        if (line.durationMs > 0L) return line.timeMs + line.durationMs
        val nextStart = nextLine?.timeMs
        if (nextStart != null && nextStart > line.timeMs) return nextStart
        return line.timeMs + 4_500L
    }

    private fun tokenize(text: String): List<String> {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return emptyList()
        if (trimmed.contains(' ') || trimmed.contains('\u00A0') || trimmed.contains('\u3000')) {
            return trimmed.split(Regex("""[\s\u00A0\u3000]+""")).filter { it.isNotEmpty() }
        }
        // Spaceless scripts (CJK/Thai/Lao/Khmer/Myanmar): one token per code point.
        if (trimmed.any(::isSpaceless)) {
            return trimmed.map { it.toString() }
        }
        // Latin or other whitespace-separated scripts without a space: one token.
        return listOf(trimmed)
    }

    private fun isSpaceless(c: Char): Boolean {
        val block = Character.UnicodeBlock.of(c) ?: return false
        return block == Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS ||
            block == Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS_EXTENSION_A ||
            block == Character.UnicodeBlock.CJK_COMPATIBILITY_IDEOGRAPHS ||
            block == Character.UnicodeBlock.CJK_SYMBOLS_AND_PUNCTUATION ||
            block == Character.UnicodeBlock.HIRAGANA ||
            block == Character.UnicodeBlock.KATAKANA ||
            block == Character.UnicodeBlock.KATAKANA_PHONETIC_EXTENSIONS ||
            block == Character.UnicodeBlock.HALFWIDTH_AND_FULLWIDTH_FORMS ||
            block == Character.UnicodeBlock.THAI ||
            block == Character.UnicodeBlock.LAO ||
            block == Character.UnicodeBlock.KHMER ||
            block == Character.UnicodeBlock.MYANMAR
    }

    private fun buildSyllables(tokens: List<String>, startMs: Long, endMs: Long): List<LyricSyllable> {
        val weights = tokens.map { tokenWeight(it) }
        val totalWeight = weights.sum()
        if (totalWeight <= 0) return emptyList()

        val span = endMs - startMs
        val syllables = ArrayList<LyricSyllable>(tokens.size)
        var cursorMs = startMs
        for (i in tokens.indices) {
            val weight = weights[i].coerceAtLeast(1)
            val share = if (i == tokens.lastIndex) {
                endMs - cursorMs
            } else {
                ((weight * span) / totalWeight).toLong()
            }
            val duration = share.coerceAtLeast(0L)
            syllables += LyricSyllable(
                timeMs = cursorMs,
                durationMs = duration,
                text = tokens[i],
            )
            cursorMs += duration
        }
        // Force the last token to end exactly at the line end so no drift remains.
        val lastIndex = syllables.lastIndex
        syllables[lastIndex] = syllables[lastIndex].copy(
            durationMs = (endMs - syllables[lastIndex].timeMs).coerceAtLeast(0L),
        )
        return syllables
    }

    private fun tokenWeight(token: String): Int {
        val letters = token.count { it.isLetterOrDigit() }
        return if (letters > 0) letters else 1
    }
}

private fun LyricLine.isMarker(): Boolean {
    val t = text.trim()
    return (t.isEmpty() || t.all { it == '♪' || it == '♫' || it == '…' || it == '.' || it.isWhitespace() }) &&
        syllables.none { s -> s.text.any { it.isLetterOrDigit() } }
}

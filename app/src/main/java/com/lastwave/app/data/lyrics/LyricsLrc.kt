package com.lastwave.app.data.lyrics

import java.util.Locale

/**
 * LRC text for these lines. A line with word timings is written as enhanced LRC
 * (`[mm:ss.xx]<mm:ss.xx>word <mm:ss.xx>word`), which [LyricsRepository.parseLrc] reads back as word-synced;
 * a line without them keeps its single line stamp. Background voices get their own parenthesised row,
 * the form the parser reads back as background vocals.
 */
fun List<LyricLine>.toLrc(): String = flatMap { it.lrcRows() }.joinToString("\n")

private fun LyricLine.lrcRows(): List<String> {
    val voiced = syllables.filter { it.text.isNotBlank() }
    if (voiced.isEmpty()) return listOf("[${lrcStamp(timeMs)}]$text")
    val lead = voiced.filterNot { it.isBackground }
    val background = voiced.filter { it.isBackground }
    return listOfNotNull(
        lead.takeIf { it.isNotEmpty() }?.let { wordRow(timeMs, it, text, "", "") },
        background.takeIf { it.isNotEmpty() }?.let { wordRow(it.first().timeMs, it, null, "(", ")") },
    )
}

private fun wordRow(rowTimeMs: Long, words: List<LyricSyllable>, authored: String?, open: String, close: String): String =
    buildString {
        append('[').append(lrcStamp(rowTimeMs)).append(']')
        val spaceBefore = spaceBeforeEachWord(words, authored)
        words.forEachIndexed { index, word ->
            if (spaceBefore[index]) append(' ')
            append('<').append(lrcStamp(word.timeMs)).append('>')
            if (index == 0) append(open)
            append(word.text.trim().replace('\n', ' '))
            if (index == words.lastIndex) append(close)
        }
    }

/**
 * Word boundaries as authored: a gap with whitespace between two words in [authored] is a space. Sources such as
 * Kugou leave `appendToPrevious` unset for text like "我爱你", so it only decides when a word can't be found.
 */
private fun spaceBeforeEachWord(words: List<LyricSyllable>, authored: String?): List<Boolean> {
    val text = authored.orEmpty()
    var cursor = 0
    return words.mapIndexed { index, word ->
        val token = word.text.trim()
        val at = if (authored != null) text.indexOf(token, cursor) else -1
        val found = at >= 0 && at - cursor <= MAX_AUTHORED_GAP
        val space = if (found) text.substring(cursor, at).any(Char::isWhitespace) else !word.appendToPrevious
        if (found) cursor = at + token.length
        index > 0 && space
    }
}

private const val MAX_AUTHORED_GAP = 3

private fun lrcStamp(timeMs: Long): String {
    val ms = timeMs.coerceAtLeast(0L)
    return String.format(Locale.ROOT, "%02d:%02d.%02d", ms / 60_000, ms / 1_000 % 60, ms / 10 % 100)
}

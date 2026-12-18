package com.lastwave.app.data.lyrics

import java.util.Locale

/**
 * LRC text for these lines. A line with word timings is written as enhanced LRC
 * (`[mm:ss.xx]<mm:ss.xx>word <mm:ss.xx>word`), which [LyricsRepository.parseLrc] reads back as word-synced;
 * a line without them keeps its single line stamp.
 */
fun List<LyricLine>.toLrc(): String = joinToString("\n") { line ->
    val words = line.syllables.filter { it.text.isNotBlank() }
    if (words.isEmpty()) {
        "[${lrcStamp(line.timeMs)}]${line.text}"
    } else {
        buildString {
            append('[').append(lrcStamp(line.timeMs)).append(']')
            words.forEachIndexed { index, word ->
                if (index > 0 && !word.appendToPrevious) append(' ')
                append('<').append(lrcStamp(word.timeMs)).append('>').append(word.text.trim().replace('\n', ' '))
            }
        }
    }
}

private fun lrcStamp(timeMs: Long): String {
    val ms = timeMs.coerceAtLeast(0L)
    return String.format(Locale.ROOT, "%02d:%02d.%02d", ms / 60_000, ms / 1_000 % 60, ms / 10 % 100)
}

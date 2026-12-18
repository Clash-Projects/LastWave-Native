package com.lastwave.app.data.lyrics

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class LyricsLrcTest {
    @Test
    fun `a line without word timings keeps one line stamp`() {
        assertThat(listOf(LyricLine(timeMs = 65_430L, text = "Hello")).toLrc()).isEqualTo("[01:05.43]Hello")
    }

    @Test
    fun `a word-synced line writes a stamp before every word`() {
        val line = LyricLine(
            timeMs = 10_000L,
            text = "Hello world",
            syllables = listOf(
                LyricSyllable(timeMs = 10_000L, durationMs = 400L, text = "Hello"),
                LyricSyllable(timeMs = 10_500L, durationMs = 400L, text = "world"),
            ),
        )
        assertThat(listOf(line).toLrc()).isEqualTo("[00:10.00]<00:10.00>Hello <00:10.50>world")
    }

    @Test
    fun `a fragment that continues the previous word has no space before it`() {
        val line = LyricLine(
            timeMs = 1_000L,
            text = "withdrawals",
            syllables = listOf(
                LyricSyllable(timeMs = 1_000L, durationMs = 300L, text = "with"),
                LyricSyllable(timeMs = 1_300L, durationMs = 300L, text = "drawals", appendToPrevious = true),
            ),
        )
        assertThat(listOf(line).toLrc()).isEqualTo("[00:01.00]<00:01.00>with<00:01.30>drawals")
    }

    @Test
    fun `word and line rows can share one file`() {
        val lines = listOf(
            LyricLine(timeMs = 0L, text = "Intro"),
            LyricLine(
                timeMs = 2_000L,
                text = "Go",
                syllables = listOf(LyricSyllable(timeMs = 2_000L, durationMs = 500L, text = "Go")),
            ),
        )
        assertThat(lines.toLrc()).isEqualTo("[00:00.00]Intro\n[00:02.00]<00:02.00>Go")
    }

    @Test
    fun `negative times are clamped to zero`() {
        assertThat(listOf(LyricLine(timeMs = -5L, text = "Early")).toLrc()).isEqualTo("[00:00.00]Early")
    }

    @Test
    fun `characters written without spaces stay joined even when appendToPrevious is unset`() {
        val line = LyricLine(
            timeMs = 3_000L,
            text = "我爱你",
            syllables = listOf(
                LyricSyllable(timeMs = 3_000L, durationMs = 200L, text = "我"),
                LyricSyllable(timeMs = 3_200L, durationMs = 200L, text = "爱"),
                LyricSyllable(timeMs = 3_400L, durationMs = 200L, text = "你"),
            ),
        )
        assertThat(listOf(line).toLrc()).isEqualTo("[00:03.00]<00:03.00>我<00:03.20>爱<00:03.40>你")
    }

    @Test
    fun `background voices get their own parenthesised row`() {
        val line = LyricLine(
            timeMs = 2_000L,
            text = "Go",
            syllables = listOf(
                LyricSyllable(timeMs = 2_000L, durationMs = 200L, text = "Go"),
                LyricSyllable(timeMs = 2_200L, durationMs = 200L, text = "ooh", isBackground = true),
                LyricSyllable(timeMs = 2_400L, durationMs = 200L, text = "yeah", isBackground = true),
            ),
        )
        assertThat(listOf(line).toLrc())
            .isEqualTo("[00:02.00]<00:02.00>Go\n[00:02.20]<00:02.20>(ooh <00:02.40>yeah)")
    }
}

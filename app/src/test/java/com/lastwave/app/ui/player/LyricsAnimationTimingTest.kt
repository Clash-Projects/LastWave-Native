package com.lastwave.app.ui.player

import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.lyrics.LyricSyllable
import org.junit.Test
import kotlin.math.abs

class LyricsAnimationTimingTest {
    @Test
    fun waveNeverMovesMoreThanThreeNeighbours() {
        for (step in -200..2200) {
            val center = step / 100f
            val moving = (-5..25).filter { lyricLetterEnvelope(it - center) > 0f }
            assertThat(moving.size).isAtMost(3)
            assertThat(moving.all { abs(it - center) < 1.5f }).isTrue()
        }
        assertThat(lyricLetterEnvelope(0f)).isEqualTo(1f)
        assertThat(lyricLetterEnvelope(1f)).isWithin(0.0001f).of(0.25f)
        assertThat(lyricLetterEnvelope(1.5f)).isEqualTo(0f)
        assertThat(lyricLetterEnvelope(5f)).isEqualTo(0f)
    }

    @Test
    fun enteringAndLeavingNeighboursHaveNoStep() {
        for (edge in listOf(-1.5f, 1.5f)) {
            assertThat(lyricLetterEnvelope(edge - 0.001f)).isWithin(0.00001f)
                .of(lyricLetterEnvelope(edge + 0.001f))
        }
    }

    @Test
    fun missingDurationsAndOverlapShareOneContinuousProgress() {
        val timing = LyricsWordTiming(listOf(
            LyricSyllable(1000L, 0L, "one"),
            LyricSyllable(1100L, 1000L, "two"),
            LyricSyllable(1500L, 0L, "three"),
        ), 2000L)
        assertThat(timing.durations.toList()).containsExactly(100L, 400L, 500L).inOrder()
        assertThat(timing.progress(0, 1050L)).isEqualTo(0.5f)
        assertThat(timing.progress(1, 1500L)).isEqualTo(1f)
        assertThat(timing.indexAt(1100L)).isEqualTo(1)
        assertThat(timing.indexAt(999L)).isEqualTo(-1)
    }

    @Test
    fun adjacentFastWordsDoNotRestartTheWaveAttack() {
        val timing = LyricsWordTiming(listOf(
            LyricSyllable(1000L, 100L, "a"),
            LyricSyllable(1100L, 100L, "b"),
            LyricSyllable(1200L, 100L, "c"),
        ), 1300L)
        assertThat(timing.amplitude(0, 1099L)).isEqualTo(1f)
        assertThat(timing.amplitude(1, 1100L)).isEqualTo(1f)
        assertThat(timing.amplitude(2, 1200L)).isEqualTo(1f)
    }

    @Test
    fun silenceAndCompletedWordsReturnToRestWithoutResidualGlow() {
        val timing = LyricsWordTiming(listOf(
            LyricSyllable(1000L, 300L, "one"),
            LyricSyllable(3000L, 300L, "two"),
        ), 5000L)
        assertThat(timing.amplitude(0, 1000L)).isEqualTo(0f)
        assertThat(timing.amplitude(0, 1500L)).isEqualTo(0f)
        assertThat(timing.amplitude(1, 3000L)).isEqualTo(0f)
        assertThat(timing.amplitude(1, 3500L)).isEqualTo(0f)
    }
    @Test
    fun joiningScriptsKeepTheirShapedInkIntact() {
        for (text in listOf("\u0645\u0631\u062D\u0628\u0627", "\u0928\u092E\u0938\u094D\u0924\u0947", "\u09AC\u09BE\u0982\u09B2\u09BE")) {
            assertThat(lyricClusterMovesIndependently(text, 0, text.length)).isFalse()
        }
        for (text in listOf("hello", "caf\u00E9", "\u4F60\u597D", "\uD55C\uAE00", "\uD83D\uDE00")) {
            assertThat(lyricClusterMovesIndependently(text, 0, text.length)).isTrue()
        }
    }
}

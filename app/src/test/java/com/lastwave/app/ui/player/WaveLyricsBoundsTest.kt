package com.lastwave.app.ui.player

import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.lyrics.LyricLine
import com.lastwave.app.data.lyrics.LyricSyllable
import com.lastwave.app.data.lyrics.VocalRole
import org.junit.Test

class WaveLyricsBoundsTest {
    @Test
    fun explicitLineEndWinsOverAnOversizedLastWord() {
        val lines = listOf(
            LyricLine(0L, 1000L, "first last", listOf(word(0L, 300L), word(800L, 900L))),
            LyricLine(2000L, text = "next"),
        )
        assertThat(end(lines)).isEqualTo(1000L)
    }

    @Test
    fun nextSameVoiceBoundsAProviderOverrun() {
        val lines = listOf(
            LyricLine(0L, text = "first last", syllables = listOf(word(0L, 300L), word(800L, 900L))),
            LyricLine(1000L, text = "next"),
        )
        assertThat(end(lines)).isEqualTo(1000L)
    }

    @Test
    fun otherDuetVoiceDoesNotCutOffTheCurrentSinger() {
        val lines = listOf(
            LyricLine(0L, text = "held", syllables = listOf(word(0L, 5000L))),
            LyricLine(1000L, 1000L, "other", role = VocalRole.DUET_RIGHT),
            LyricLine(4000L, text = "same voice"),
        )
        assertThat(end(lines)).isEqualTo(4000L)
    }

    @Test
    fun anotherDuetVoicesMarkerDoesNotTruncateTheCurrentSinger() {
        val lines = listOf(
            LyricLine(0L, text = "held", syllables = listOf(word(0L, 5000L))),
            LyricLine(1000L, 1000L, "other", role = VocalRole.DUET_RIGHT),
            LyricLine(2000L, text = ""),
            LyricLine(4000L, text = "same voice"),
        )
        assertThat(end(lines)).isEqualTo(4000L)
    }

    @Test
    fun harmonyKeepsItsOwnEndAcrossTheNextLead() {
        val lines = listOf(
            LyricLine(0L, text = "lead", syllables = listOf(word(0L, 200L), word(400L, 2500L, true))),
            LyricLine(1000L, text = "next"),
        )
        assertThat(end(lines, background = true)).isEqualTo(2900L)
    }

    @Test
    fun markerEndsTheRunEvenWhenTheGapIsTooShortForAnInterlude() {
        val lines = listOf(
            LyricLine(0L, text = "held", syllables = listOf(word(0L, 5000L))),
            LyricLine(1000L, text = ""),
            LyricLine(2000L, text = "next"),
        )
        assertThat(end(lines)).isEqualTo(1000L)
    }

    @Test
    fun finalZeroDurationWordDoesNotBecomeAnInstantaneousLineEnd() {
        val lines = listOf(
            LyricLine(0L, text = "first last", syllables = listOf(word(0L, 300L), word(800L, 0L))),
        )
        assertThat(end(lines)).isNull()
    }

    @Test
    fun sungTailStaysFullyActiveThenReleasesFromTheClock() {
        assertThat(waveLyricsActivation(990L, 0L, 1000L, 0.01f)).isEqualTo(1f)
        assertThat(waveLyricsActivation(1000L, 0L, 1000L, 0f)).isEqualTo(1f)
        assertThat(waveLyricsActivation(1080L, 0L, 1000L, 0f)).isWithin(0.0001f).of(0.5f)
        assertThat(waveLyricsActivation(1160L, 0L, 1000L, 0f)).isEqualTo(0f)
        assertThat(waveLyricsActivation(2000L, 0L, 1000L, 0.7f)).isEqualTo(0.7f)
        assertThat(waveLyricsActivation(1080L, 0L, 1000L, 0f)).isWithin(0.0001f).of(0.5f)
        assertThat(waveLyricsActivation(-1L, 0L, 1000L, 0f)).isEqualTo(0f)
    }

    private fun word(start: Long, duration: Long, background: Boolean = false) =
        LyricSyllable(start, duration, if (background) "harmony" else "word", isBackground = background)

    private fun end(lines: List<LyricLine>, background: Boolean = false): Long? {
        val stage = buildLyricsStage(lines)
        val index = stage.items.indexOfFirst { it is LyricLineGroup }
        val group = stage.items[index] as LyricLineGroup
        val vocal = if (background) group.backgrounds.first() else group.lead!!
        return waveLyricsEndMs(stage, lines, index, vocal, background)
    }
}

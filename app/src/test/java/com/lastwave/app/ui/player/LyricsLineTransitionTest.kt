package com.lastwave.app.ui.player

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class LyricsLineTransitionTest {
    @Test
    fun transitionPreparesNextLineAndLandsAtItsTimestamp() {
        val starts = longArrayOf(0, 1000, 2000)
        assertThat(lyricsTransitionFocus(starts, 579)).isEqualTo(0f)
        assertThat(lyricsTransitionFocus(starts, 790)).isWithin(0.0001f).of(0.5f)
        assertThat(lyricsTransitionFocus(starts, 999)).isWithin(0.0001f).of(1f)
        assertThat(lyricsTransitionFocus(starts, 1000)).isEqualTo(1f)
    }

    @Test
    fun fastLinesDoNotOverlapTransitionWindows() {
        val starts = longArrayOf(0, 100, 180)
        assertThat(lyricsTransitionFocus(starts, 49)).isEqualTo(0f)
        assertThat(lyricsTransitionFocus(starts, 75)).isWithin(0.0001f).of(0.5f)
        assertThat(lyricsTransitionFocus(starts, 100)).isEqualTo(1f)
        assertThat(lyricsTransitionFocus(starts, 139)).isEqualTo(1f)
        assertThat(lyricsTransitionFocus(starts, 160)).isWithin(0.0001f).of(1.5f)
        assertThat(lyricsTransitionFocus(starts, 180)).isEqualTo(2f)
    }

    @Test
    fun longInstrumentalRestHoldsUntilNextLeadIn() {
        val starts = longArrayOf(0, 3000, 20000)
        assertThat(lyricsTransitionFocus(starts, 10000)).isEqualTo(1f)
        assertThat(lyricsTransitionFocus(starts, 19579)).isEqualTo(1f)
        assertThat(lyricsTransitionFocus(starts, 19790)).isWithin(0.0001f).of(1.5f)
    }

    @Test
    fun equalTimestampsLandTogetherWithoutBoundaryJump() {
        val starts = longArrayOf(0, 1000, 1000, 2000)
        assertThat(lyricsTransitionFocus(starts, 790)).isWithin(0.0001f).of(1f)
        assertThat(lyricsTransitionFocus(starts, 999)).isWithin(0.0001f).of(2f)
        assertThat(lyricsTransitionFocus(starts, 1000)).isEqualTo(2f)
    }

    @Test
    fun seekingReconstructsFocusWithoutAnimationHistory() {
        val starts = longArrayOf(0, 1000, 2000)
        assertThat(lyricsTransitionFocus(starts, 2500)).isEqualTo(2f)
        assertThat(lyricsTransitionFocus(starts, 0)).isEqualTo(0f)
        assertThat(lyricsTransitionFocus(longArrayOf(), 0)).isEqualTo(-1f)
    }

    @Test
    fun adjacentRowsUseTheSameFractionForAllProperties() {
        val focus = 0.5f
        val outgoing = lyricRowTransitionValue(0, focus) { if (it == 0) 1f else 0.4f }
        val incoming = lyricRowTransitionValue(1, focus) { if (it == 0) 1f else 0.4f }
        assertThat(outgoing).isWithin(0.0001f).of(0.7f)
        assertThat(incoming).isWithin(0.0001f).of(outgoing)
    }
}

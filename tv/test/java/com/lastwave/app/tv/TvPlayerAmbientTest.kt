package com.lastwave.app.tv

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class TvPlayerAmbientTest {
    @Test fun lyricsButtonGoesFromSideToFullScreenToOff() {
        assertThat(tvNextLyrics(null)).isEqualTo(TvPanel.LYRICS)
        assertThat(tvNextLyrics(TvPanel.QUEUE)).isEqualTo(TvPanel.LYRICS)
        assertThat(tvNextLyrics(TvPanel.LYRICS)).isEqualTo(TvPanel.LYRICS_FULL)
        assertThat(tvNextLyrics(TvPanel.LYRICS_FULL)).isNull()
    }

    @Test fun seekStepsGrowWhileTheKeyIsHeld() {
        assertThat(listOf(0L, 1_499L, 1_500L, 3_000L, 5_000L, 60_000L).map(::tvSeekStep))
            .containsExactly(10_000L, 10_000L, 20_000L, 30_000L, 60_000L, 60_000L).inOrder()
    }

    @Test fun controlsAreGoneBeforeTheMusicMoves() {
        assertThat(tvPhase(0.4f, 0f, 0.4f)).isEqualTo(1f)
        assertThat(tvPhase(0.4f, 0.4f, 1f)).isEqualTo(0f)
        assertThat(tvPhase(1f, 0.4f, 1f)).isEqualTo(1f)
    }

    @Test fun ambientPictureNeverRestsTwiceInOnePlace() {
        val places = (0..8).map(::tvBurnInShift)
        places.zipWithNext { one, next -> assertThat((one - next).getDistance()).isGreaterThan(0.5f) }
        places.forEach { assertThat(it.getDistance()).isWithin(0.001f).of(1f) }
    }

    @Test fun brightCoversAreTonedDownAndDarkOnesAreNot() {
        val white = tvBrightness(IntArray(4) { 0xFFFFFFFF.toInt() })
        assertThat(white).isWithin(0.001f).of(1f)
        assertThat(tvBrightness(IntArray(4) { 0xFF000000.toInt() })).isEqualTo(0f)
        assertThat(tvWashStrength(0.75f, white)).isWithin(0.001f).of(0.3f)
        assertThat(tvWashStrength(0.75f, 0.2f)).isWithin(0.001f).of(0.75f)
    }
}

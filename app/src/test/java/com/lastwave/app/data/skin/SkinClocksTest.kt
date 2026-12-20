package com.lastwave.app.data.skin

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class SkinClocksTest {
    private val before = SkinMoment("a", playing = true, liked = false, queueSize = 3)

    @Test fun eventsComeFromWhatChanged() {
        assertThat(before.eventsSince(before)).isEmpty()
        assertThat(before.copy(liked = true).eventsSince(before)).containsExactly(SkinEvent.LIKE)
        assertThat(before.copy(song = "b", liked = true).eventsSince(before)).containsExactly(SkinEvent.SONG)
        assertThat(before.copy(playing = false, queueSize = 4).eventsSince(before)).containsExactly(SkinEvent.PAUSE, SkinEvent.QUEUE)
    }

    @Test fun aBeatCountsOnceUntilItFalls() {
        val trigger = SkinBeatTrigger()
        val hits = listOf(0.05f, 0.3f, 0.6f, 0.55f, 0.4f, 0.35f, 0.5f, 0.7f, 0.1f).map(trigger::hit)
        assertThat(hits).containsExactly(false, true, false, false, false, false, false, true, false).inOrder()
    }

    @Test fun spectrumPartsDoNotOverlap() {
        val bands = FloatArray(24) { if (it < 7) 1f else 0f }
        assertThat(spectrumLevel(bands, SkinClock.BASS)).isEqualTo(1f)
        assertThat(spectrumLevel(bands, SkinClock.MID)).isEqualTo(0f)
        assertThat(spectrumLevel(bands, SkinClock.TREBLE)).isEqualTo(0f)
    }

    @Test fun lineProgressEndsWithTheLineOrTheNextOne() {
        assertThat(lineProgress(1500, 1000, 1000, 5000)).isEqualTo(0.5f)
        assertThat(lineProgress(3000, 1000, 0, 5000)).isEqualTo(0.5f)
        assertThat(lineProgress(3500, 1000, 0, null)).isEqualTo(0.5f)
        assertThat(lineProgress(1000, 1000, 0, 1000)).isEqualTo(0f)
        assertThat(lineProgress(9000, 1000, 1000, null)).isEqualTo(1f)
    }
}

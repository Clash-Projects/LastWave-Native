package com.lastwave.app.playback.rhythm

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

class SpectrumBandsTest {
    private fun levels(rate: Int, sample: (Int) -> Float): FloatArray {
        val bands = SpectrumBands()
        return (0 until 512).firstNotNullOf { bands.add(sample(it), rate) }
    }

    @Test fun silenceIsFlat() {
        assertThat(levels(24_000) { 0f }.max()).isEqualTo(0f)
    }

    @Test fun aToneLightsItsOwnBand() {
        fun loudest(hz: Int, rate: Int) =
            levels(rate) { 0.5f * sin(2 * PI * hz * it / rate).toFloat() }.let { l -> l.indices.maxBy { l[it] } }
        assertThat(loudest(100, 24_000)).isLessThan(5)
        assertThat(loudest(8_000, 24_000)).isAtLeast(20)
        // Every output rate has to give usable bands, hi-res and phone-call alike.
        for (rate in listOf(4_000, 22_050, 96_000, 384_000)) assertThat(levels(rate) { 0.5f }).hasLength(24)
    }
}

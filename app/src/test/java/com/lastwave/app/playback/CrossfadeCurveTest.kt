package com.lastwave.app.playback

import com.google.common.truth.Truth.assertThat
import com.lastwave.app.playback.automix.api.MixShape
import com.lastwave.app.playback.automix.engine.MixCurve
import org.junit.Test

class CrossfadeCurveTest {

    @Test
    fun twoFullScaleSongsNeverPassFullScaleTogether() {
        for (step in 0..100) {
            val p = step / 100f
            val pairs = CrossfadeShape.values().map { CrossfadeCurve.outgoingGain(p, it) to CrossfadeCurve.incomingGain(p, it) } +
                MixShape.values().map { MixCurve.gains(p, it) }
            for ((outgoing, incoming) in pairs) {
                val trim = CrossfadeCurve.headroom(incoming, outgoing)
                assertThat((outgoing + incoming) * trim).isAtMost(1f + 1e-5f)
                assertThat(trim).isAtLeast(0.5f - 1e-5f)
            }
        }
    }

    @Test
    fun aSongAloneKeepsItsFullLevel() {
        assertThat(CrossfadeCurve.headroom(1f, 0f)).isEqualTo(1f)
        assertThat(CrossfadeCurve.headroom(0f, 1f)).isEqualTo(1f)
    }
}

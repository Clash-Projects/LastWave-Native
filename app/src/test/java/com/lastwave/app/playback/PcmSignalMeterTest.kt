package com.lastwave.app.playback

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class PcmSignalMeterTest {

    @Test
    fun silenceReportsNegativeInfinityAndNoClipping() {
        val meter = PcmSignalMeter()
        meter.observeRaw(ByteArray(16), ExclusiveUsbOutput.RAW_PCM16)
        val snap = meter.snapshot()
        assertThat(snap.peakDbFs).isEqualTo(Float.NEGATIVE_INFINITY)
        assertThat(snap.clipped).isFalse()
        assertThat(snap.clippedRuns).isEqualTo(0L)
        assertThat(snap.floatExact).isNull()
        assertThat(snap.totalSamples).isEqualTo(8L)
    }

    @Test
    fun isolatedFullScaleSampleDoesNotFlagSustainedClipping() {
        val meter = PcmSignalMeter()
        meter.observeFloat(floatArrayOf(0f, 1f, 0f, -1f, 0.5f), expectedBits = 16)
        val snap = meter.snapshot()
        assertThat(snap.peakDbFs).isWithin(0.01f).of(0f)
        assertThat(snap.maxConsecutiveFullScale).isEqualTo(1)
        assertThat(snap.clipped).isFalse()
        assertThat(snap.clippedRuns).isEqualTo(0L)
        assertThat(snap.floatExact).isTrue()
    }

    @Test
    fun threeConsecutiveFullScaleSamplesFlagOneClippedRun() {
        val meter = PcmSignalMeter()
        meter.observeRaw(
            pcm16Bytes(0, 32767, 32767, -32768, 32767, 0, -32768, -32768, -32768),
            ExclusiveUsbOutput.RAW_PCM16,
        )
        val snap = meter.snapshot()
        assertThat(snap.clipped).isTrue()
        assertThat(snap.clippedRuns).isEqualTo(2L)
        assertThat(snap.maxConsecutiveFullScale).isEqualTo(4)
        assertThat(snap.peakDbFs).isWithin(0.01f).of(0f)
    }

    @Test
    fun floatExactDetectsUpstreamScalingOffIntegerGrid() {
        val meter = PcmSignalMeter()
        meter.observeFloat(floatArrayOf(1234f / 32768f, -5678f / 32768f), expectedBits = 16)
        assertThat(meter.snapshot().floatExact).isTrue()

        meter.observeFloat(floatArrayOf((1234f / 32768f) * 0.73f), expectedBits = 16)
        assertThat(meter.snapshot().floatExact).isFalse()
    }

    @Test
    fun pcm24AndPcm32MeasurePeakAndResetClearsCounters() {
        val meter = PcmSignalMeter()
        val sample24 = 4194304 // -6.02 dBFS in signed 24-bit
        val pcm24 = byteArrayOf(
            (sample24 and 0xFF).toByte(),
            ((sample24 shr 8) and 0xFF).toByte(),
            ((sample24 shr 16) and 0xFF).toByte(),
        )
        meter.observeRaw(pcm24, ExclusiveUsbOutput.RAW_PCM24)
        assertThat(meter.snapshot().peakDbFs).isWithin(0.05f).of(-6.02f)

        val sample32 = 1073741824 // -6.02 dBFS in signed 32-bit
        val pcm32 = byteArrayOf(
            (sample32 and 0xFF).toByte(),
            ((sample32 shr 8) and 0xFF).toByte(),
            ((sample32 shr 16) and 0xFF).toByte(),
            ((sample32 shr 24) and 0xFF).toByte(),
        )
        meter.reset()
        assertThat(meter.snapshot().totalSamples).isEqualTo(0L)
        meter.observeRaw(pcm32, ExclusiveUsbOutput.RAW_PCM32)
        assertThat(meter.snapshot().peakDbFs).isWithin(0.05f).of(-6.02f)
    }

    private fun pcm16Bytes(vararg samples: Int): ByteArray {
        val out = ByteArray(samples.size * 2)
        for (i in samples.indices) {
            val s = samples[i]
            out[i * 2] = (s and 0xFF).toByte()
            out[i * 2 + 1] = ((s shr 8) and 0xFF).toByte()
        }
        return out
    }
}

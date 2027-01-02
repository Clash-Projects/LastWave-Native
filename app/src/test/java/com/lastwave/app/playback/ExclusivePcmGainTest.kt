package com.lastwave.app.playback

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ExclusivePcmGainTest {
    @Test
    fun fallbackFloatPcmReceivesSoftwareGainAtExclusiveWriterOnce() {
        val convertedPcm = floatArrayOf(0.5f, -0.5f, 1.0f, -1.0f)

        // Fallback conversion feeds this shared exclusive-writer stage. The
        // converter itself must leave samples unscaled to avoid gain squared.
        ExclusivePcmGain.apply(convertedPcm, 0.5f)

        assertThat(convertedPcm.toList()).containsExactly(0.25f, -0.25f, 0.5f, -0.5f).inOrder()
    }

    @Test
    fun unityGainPreservesConvertedFloatSamplesExactly() {
        val convertedPcm = floatArrayOf(0.25f, -0.75f, 1.0f)
        val original = convertedPcm.copyOf()

        ExclusivePcmGain.apply(convertedPcm, 1f)

        assertThat(convertedPcm.toList()).containsExactlyElementsIn(original.toList()).inOrder()
    }

    @Test
    fun volumeChangeGlidesAcrossRampInsteadOfStepping() {
        // 4 stereo frames of full-scale samples, ramp over the first 2 frames.
        val pcm = FloatArray(8) { 1f }

        ExclusivePcmGain.applyRamped(pcm, from = 1f, to = 0.5f, channels = 2, rampFrames = 2)

        // frame 0 = from, frame 1 = halfway, frames 2..3 = target; both channels equal.
        assertThat(pcm.toList()).containsExactly(1f, 1f, 0.75f, 0.75f, 0.5f, 0.5f, 0.5f, 0.5f).inOrder()
    }

    @Test
    fun steadyGainTakesConstantPath() {
        val ramped = floatArrayOf(0.5f, -0.5f, 0.25f, -0.25f)
        val constant = ramped.copyOf()

        ExclusivePcmGain.applyRamped(ramped, from = 0.5f, to = 0.5f, channels = 2, rampFrames = 441)
        ExclusivePcmGain.apply(constant, 0.5f)

        assertThat(ramped.toList()).containsExactlyElementsIn(constant.toList()).inOrder()
    }

    @Test
    fun triangularDitherStaysWithinOneLsbAndCentersNearZero() {
        val dither = TriangularDither(seed = 12345)
        var sum = 0.0
        val count = 10_000
        repeat(count) {
            val v = dither.nextLsb()
            assertThat(v).isGreaterThan(-1.0)
            assertThat(v).isLessThan(1.0)
            sum += v
        }
        assertThat(kotlin.math.abs(sum / count)).isLessThan(0.03)
    }

    @Test
    fun attenuatedPcm16AppliesDitherWithoutTouchingUnity() {
        val samples = ShortArray(200) { 1001 }
        val bytes = ByteArray(samples.size * 2) { i ->
            val s = samples[i / 2].toInt()
            if (i % 2 == 0) (s and 0xFF).toByte() else ((s shr 8) and 0xFF).toByte()
        }
        val unityCopy = bytes.copyOf()
        ExclusiveUsbOutput.scalePcmRamped(
            bytes = unityCopy,
            rawEncoding = ExclusiveUsbOutput.RAW_PCM16,
            fromGain = 1f,
            toGain = 1f,
            channels = 2,
            rampFrames = 0,
            dither = TriangularDither(1),
        )
        assertThat(unityCopy).isEqualTo(bytes)

        ExclusiveUsbOutput.scalePcmRamped(
            bytes = bytes,
            rawEncoding = ExclusiveUsbOutput.RAW_PCM16,
            fromGain = 0.5f,
            toGain = 0.5f,
            channels = 2,
            rampFrames = 0,
            dither = TriangularDither(1),
        )
        val decoded = ShortArray(samples.size) { i ->
            ((bytes[i * 2].toInt() and 0xFF) or (bytes[i * 2 + 1].toInt() shl 8)).toShort()
        }
        // 1001 * 0.5 = 500.5 -> dithered samples land on 499..502 with both 500 and 501 appearing.
        assertThat(decoded.all { it in 499..502 }).isTrue()
        assertThat(decoded.toSet()).containsAtLeast(500.toShort(), 501.toShort())
    }
}

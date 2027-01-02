package com.lastwave.app.playback

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * Bug: "volume boosts to 100 after removing and re-attaching the IEM".
 *
 * Android pins STREAM_MUSIC at max the moment a USB DAC attaches, while the
 * user's real level is the last non-max volume-key press. The exclusive
 * output must fall back to the remembered level instead of applying the
 * pinned 100% at full scale.
 */
class ExclusiveUsbAttachVolumeTest {

    @Test
    fun attachPinAtMaxFallsBackToRememberedLevel() {
        assertThat(attachMaxPinFallbackGain(streamGain = 1f, rememberedGain = 0.6f)).isEqualTo(0.6f)
    }

    @Test
    fun attachPinWithoutRememberedLevelUsesSafeDefaultInsteadOfMax() {
        assertThat(attachMaxPinFallbackGain(streamGain = 1f, rememberedGain = Float.NaN))
            .isEqualTo(DEFAULT_SAFE_ATTACH_GAIN)
    }

    @Test
    fun volumeDownFromPinnedMaxStepsSafelyWithoutJumpingToNearFull() {
        val down1 = resolvePinnedMaxTransition(
            streamGain = 0.96f,
            currentListening = DEFAULT_SAFE_ATTACH_GAIN,
            pinReference = 1f,
        )
        assertThat(down1.gain).isWithin(1e-4f).of(0.36f)
        assertThat(down1.keepIgnoringMax).isTrue()
        assertThat(down1.nextPinReference).isEqualTo(0.96f)

        val down2 = resolvePinnedMaxTransition(
            streamGain = 0.92f,
            currentListening = down1.gain,
            pinReference = down1.nextPinReference,
        )
        assertThat(down2.gain).isWithin(1e-4f).of(0.32f)
        assertThat(down2.keepIgnoringMax).isTrue()

        val up1 = resolvePinnedMaxTransition(
            streamGain = 0.96f,
            currentListening = down2.gain,
            pinReference = down2.nextPinReference,
        )
        assertThat(up1.gain).isWithin(1e-4f).of(0.36f)
        assertThat(up1.keepIgnoringMax).isTrue()

        val backToMax = resolvePinnedMaxTransition(
            streamGain = 1f,
            currentListening = up1.gain,
            pinReference = up1.nextPinReference,
        )
        assertThat(backToMax.gain).isWithin(1e-4f).of(0.40f)
        assertThat(backToMax.keepIgnoringMax).isTrue()

        val exited = resolvePinnedMaxTransition(
            streamGain = 0.35f,
            currentListening = backToMax.gain,
            pinReference = backToMax.nextPinReference,
        )
        assertThat(exited.gain).isWithin(1e-4f).of(0.35f)
        assertThat(exited.keepIgnoringMax).isFalse()
        assertThat(exited.nextPinReference.isNaN()).isTrue()
    }

    @Test
    fun steppingAllTheWayDownToZeroNeverRestoresSound() {
        var gain = DEFAULT_SAFE_ATTACH_GAIN
        var ref = 1f
        var holding = true
        for (step in 24 downTo 0) {
            val stream = step / 25f
            val previousGain = gain
            val next = resolvePinnedMaxTransition(stream, gain, ref)
            assertThat(next.gain).isAtMost(previousGain)
            gain = next.gain
            ref = next.nextPinReference
            holding = next.keepIgnoringMax
            if (!holding) {
                assertThat(step).isEqualTo(0)
                assertThat(gain).isEqualTo(0f)
                break
            }
        }
        assertThat(holding).isFalse()
        assertThat(gain).isEqualTo(0f)
    }

    @Test
    fun realVolumeKeyLevelsBelowMaxAreNeverOverridden() {
        assertThat(attachMaxPinFallbackGain(streamGain = 14f / 15f, rememberedGain = 0.6f)).isNull()
        assertThat(attachMaxPinFallbackGain(streamGain = 0.53f, rememberedGain = 0.6f)).isNull()
    }

    @Test
    fun silentReadingIsNotAPin() {
        assertThat(attachMaxPinFallbackGain(streamGain = 0f, rememberedGain = 0.6f)).isNull()
    }

    @Test
    fun invalidRememberedLevelFallsBackToSafeDefaultWhenPinned() {
        assertThat(attachMaxPinFallbackGain(streamGain = 1f, rememberedGain = 1f))
            .isEqualTo(DEFAULT_SAFE_ATTACH_GAIN)
        assertThat(attachMaxPinFallbackGain(streamGain = 1f, rememberedGain = 0.001f))
            .isEqualTo(DEFAULT_SAFE_ATTACH_GAIN)
    }
}

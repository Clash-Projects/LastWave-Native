package com.lastwave.app.playback

import com.decent.usbaudio.UsbAudioDevice
import com.decent.usbaudio.UsbPacketStats
import com.decent.usbaudio.orderClockSourceCandidates
import com.decent.usbaudio.parseUac3AsGeneralFormat
import com.decent.usbaudio.parseUacVersionFromDescriptors
import com.decent.usbaudio.supportedStandardRatesInRange
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class UsbSupportedSampleRatesTest {
    @Test
    fun uac1ContinuousFormatRangeIncludes44100And48000() {
        val rates = supportedStandardRatesInRange(8_000, 192_000, 0)

        assertThat(rates).containsAtLeast(44_100, 48_000)
    }

    @Test
    fun uac2ContinuousClockRangeIncludes44100And48000() {
        val rates = supportedStandardRatesInRange(8_000, 384_000, 0)

        assertThat(rates).containsAtLeast(44_100, 48_000)
    }

    @Test
    fun uac2DiscreteResolutionIncludesOnlyAlignedRatesWithinRange() {
        val rates = supportedStandardRatesInRange(8_000, 96_000, 100)

        assertThat(rates).containsAtLeast(44_100, 48_000, 88_200, 96_000)
        assertThat(rates).doesNotContain(176_400)
    }

    @Test
    fun malformedRangeDoesNotAdvertiseRates() {
        assertThat(supportedStandardRatesInRange(96_000, 8_000, 0)).isEmpty()
    }

    @Test
    fun clockOrderSkipsClocksWhoseRangeExcludesRequestedRate() {
        val candidates = orderClockSourceCandidates(
            sampleRateHz = 176_400,
            playbackClocks = listOf(1, 2),
            parsedClocks = listOf(1, 2, 9),
            detectedId = 1,
            clockSourceRates = mapOf(
                1 to setOf(48_000, 96_000, 192_000),
                2 to setOf(44_100, 88_200, 176_400),
                9 to setOf(44_100, 88_200, 176_400),
            ),
        )
        assertThat(candidates).containsExactly(2)
    }

    @Test
    fun clockOrderReturnsEmptyWhenEveryPlaybackClockExcludesRate() {
        val candidates = orderClockSourceCandidates(
            sampleRateHz = 384_000,
            playbackClocks = listOf(1, 2),
            parsedClocks = listOf(1, 2),
            detectedId = 1,
            clockSourceRates = mapOf(
                1 to setOf(48_000, 96_000),
                2 to setOf(44_100, 88_200),
            ),
        )
        assertThat(candidates).isEmpty()
    }

    @Test
    fun clockOrderFallsBackToClocksWithoutRangeDataAndPrefersWiderMatch() {
        val withUnknown = orderClockSourceCandidates(
            sampleRateHz = 96_000,
            playbackClocks = listOf(1, 2),
            parsedClocks = listOf(1, 2),
            detectedId = 1,
            clockSourceRates = mapOf(1 to setOf(44_100)),
        )
        assertThat(withUnknown).containsExactly(2)

        val widestFirst = orderClockSourceCandidates(
            sampleRateHz = 48_000,
            playbackClocks = emptyList(),
            parsedClocks = listOf(3, 6),
            detectedId = 3,
            clockSourceRates = mapOf(
                3 to setOf(48_000),
                6 to setOf(44_100, 48_000, 96_000, 192_000),
            ),
        )
        assertThat(widestFirst).containsExactly(6, 3).inOrder()
    }

    @Test
    fun packetStatsHandlesMissingOrShortNativeArrays() {
        assertThat(UsbPacketStats.fromArray(null)).isEqualTo(UsbPacketStats.EMPTY)
        assertThat(UsbPacketStats.fromArray(longArrayOf(1, 2))).isEqualTo(UsbPacketStats.EMPTY)
        val legacy = UsbPacketStats.fromArray(longArrayOf(3, 1, 2, 0))
        assertThat(legacy.summary()).isEqualTo("short=3 failedUrbs=1 reapTimeouts=2 oversized=0 starved=0")
        val parsed = UsbPacketStats.fromArray(longArrayOf(3, 1, 2, 0, 4))
        assertThat(parsed.summary()).isEqualTo("short=3 failedUrbs=1 reapTimeouts=2 oversized=0 starved=4")
    }

    @Test
    fun explicitFeedbackMatchesAsyncFeedbackEndpointsOnly() {
        // Async ISO OUT (0x05) + explicit feedback IN (0x11) with 4-byte packet
        assertThat(UsbAudioDevice.isExplicitFeedbackPair(outAttributes = 0x05, fbAttributes = 0x11, fbMaxPacketSize = 4)).isTrue()
        // Async ISO OUT (0x05) + 3-byte FS feedback endpoint omitting usage bits (0x01)
        assertThat(UsbAudioDevice.isExplicitFeedbackPair(outAttributes = 0x05, fbAttributes = 0x01, fbMaxPacketSize = 3)).isTrue()
        // Adaptive OUT (0x09) or large capture audio IN (64 bytes) or implicit usage (0x21) -> false
        assertThat(UsbAudioDevice.isExplicitFeedbackPair(outAttributes = 0x09, fbAttributes = 0x11, fbMaxPacketSize = 4)).isFalse()
        assertThat(UsbAudioDevice.isExplicitFeedbackPair(outAttributes = 0x05, fbAttributes = 0x11, fbMaxPacketSize = 64)).isFalse()
        assertThat(UsbAudioDevice.isExplicitFeedbackPair(outAttributes = 0x05, fbAttributes = 0x21, fbMaxPacketSize = 4)).isFalse()
    }

    @Test
    fun uac3VersionAndAsGeneralFormatParseCleanly() {
        val uac3Ac = byteArrayOf(
            // Interface descriptor: class=1, subclass=1 (AC), protocol=0x30 (UAC3)
            9, 0x04, 0, 0, 0, 1, 1, 0x30, 0,
            // UAC3 AC Header (no bcdADC at bytes 3..4)
            10, 0x24, 0x01, 0x01, 0x40, 0x00, 0, 0, 0, 0,
        )
        assertThat(parseUacVersionFromDescriptors(uac3Ac)).isEqualTo(300)

        val uac2Ac = byteArrayOf(
            9, 0x04, 0, 0, 0, 1, 1, 0x20, 0,
            9, 0x24, 0x01, 0x00, 0x02, 0x01, 0x20, 0x00, 0,
        )
        assertThat(parseUacVersionFromDescriptors(uac2Ac)).isEqualTo(200)

        val pcmAsGeneral = byteArrayOf(
            16, 0x24, 0x01, 1,
            0, 0, 0, 0,
            1, 0,
            0x01, 0, 0, 0, // PCM format bit 0
            3, 24, // subslot=3 bytes, bitResolution=24
        )
        assertThat(parseUac3AsGeneralFormat(pcmAsGeneral, 0, pcmAsGeneral.size)).isEqualTo(3 to 24)

        val nonPcmAsGeneral = pcmAsGeneral.copyOf().also { it[10] = 0x02 }
        assertThat(parseUac3AsGeneralFormat(nonPcmAsGeneral, 0, nonPcmAsGeneral.size)).isNull()
    }

    @Test
    fun implicitFeedbackEngagesOnlyForAsyncOutWithoutExplicitFeedback() {
        assertThat(UsbAudioDevice.shouldUseImplicitFeedback(outAttributes = 0x05, hasExplicitFeedback = false)).isTrue()
        assertThat(UsbAudioDevice.shouldUseImplicitFeedback(outAttributes = 0x05, hasExplicitFeedback = true)).isFalse()
        assertThat(UsbAudioDevice.shouldUseImplicitFeedback(outAttributes = 0x09, hasExplicitFeedback = false)).isFalse()
        assertThat(UsbAudioDevice.shouldUseImplicitFeedback(outAttributes = 0x0D, hasExplicitFeedback = false)).isFalse()

        // Fixed single-rate UAC1 capture endpoint without rate control is accepted.
        assertThat(UsbAudioDevice.acceptsUac1CaptureRate(false, true, false, -1, 48_000)).isTrue()
        // Rate-controlled endpoint with wrong readback is rejected.
        assertThat(UsbAudioDevice.acceptsUac1CaptureRate(true, true, true, 44_100, 48_000)).isFalse()
        // Multi-rate endpoint whose rate control failed is rejected.
        assertThat(UsbAudioDevice.acceptsUac1CaptureRate(false, false, false, -1, 48_000)).isFalse()
        // Verified matching rate is accepted.
        assertThat(UsbAudioDevice.acceptsUac1CaptureRate(true, false, true, 48_000, 48_000)).isTrue()
    }
}

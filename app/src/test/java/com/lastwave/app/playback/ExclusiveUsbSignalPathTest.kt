package com.lastwave.app.playback

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ExclusiveUsbSignalPathTest {

    private val dac = UsbDacInfo(
        name = "NICEHCK NK1 MAX",
        vendorId = 1,
        productId = 2,
        sampleRatesHz = listOf(44100, 48000, 96000),
        usbPermissionGranted = true,
        hasUsbPeripheral = true,
        deviceId = 7,
    )

    @Test
    fun goldRequiresVerifiedExclusiveUsbClock() {
        val report = evaluateSignalPath(exclusiveInput())
        assertThat(report.bitPerfect).isTrue()
        assertThat(report.checks).isNotEmpty()
        assertThat(report.checks.all { it.passed }).isTrue()
    }

    @Test
    fun verifiedPlatformBitPerfectGrantIsGold() {
        val report = evaluateSignalPath(platformBitPerfectInput())
        assertThat(report.bitPerfect).isTrue()
        assertThat(report.platformBitPerfectActive).isTrue()
        assertThat(report.outputEngineName).isEqualTo("Android Bit-Perfect Output")
        assertThat(report.outputRateHz).isEqualTo(96000)
        assertThat(report.outputFlags).containsAtLeast("PERFECTBITPERFECT", "EXCLUSIVE")
        assertThat(report.checks.all { it.passed }).isTrue()
        val mixerCheck = report.checks.first { it.labelRes == com.lastwave.app.R.string.signal_label_mixer }
        assertThat(mixerCheck.detailRes).isEqualTo(com.lastwave.app.R.string.signal_detail_bit_perfect_configured)
        val verifyCheck = report.checks.last { it.labelRes == com.lastwave.app.R.string.signal_label_output }
        assertThat(verifyCheck.detailRes).isEqualTo(com.lastwave.app.R.string.signal_detail_platform_bitperfect_verified)
        assertThat(verifyCheck.detailArgs).containsExactly(96000)
        assertThat(signalMode(report)).isEqualTo(SignalMode.BIT_PERFECT)
    }

    @Test
    fun unverifiedPlatformBitPerfectGrantIsNeverGold() {
        val report = evaluateSignalPath(
            platformBitPerfectInput().copy(routeVerified = false),
        )
        assertThat(report.bitPerfect).isFalse()
        assertThat(report.platformBitPerfectActive).isFalse()
        assertThat(report.checks.any { !it.passed }).isTrue()
        assertThat(signalMode(report)).isEqualTo(SignalMode.MIXER)
    }

    @Test
    fun platformBitPerfectPassesWithHardwareVolumeBelowMax() {
        val report = evaluateSignalPath(
            platformBitPerfectInput().copy(
                exclusiveHardwareVolume = true,
                appVolume = 1f,
                systemVolume = 4,
                systemVolumeMax = 15,
            ),
        )
        assertThat(report.bitPerfect).isTrue()
        assertThat(report.platformBitPerfectActive).isTrue()
        assertThat(report.volumeMode).isEqualTo("Hardware Volume")
    }

    @Test
    fun platformBitPerfectFailsWhenHardwareVolumeRouteIsDucked() {
        val report = evaluateSignalPath(
            platformBitPerfectInput().copy(
                exclusiveHardwareVolume = true,
                appVolume = 0.4f,
                systemVolume = 4,
                systemVolumeMax = 15,
            ),
        )
        assertThat(report.bitPerfect).isFalse()
        assertThat(report.platformBitPerfectActive).isTrue()
        assertThat(signalMode(report)).isEqualTo(SignalMode.DIRECT)
    }

    @Test
    fun platformBitPerfectFailsWhenFormatConversionLosesPrecision() {
        val report = evaluateSignalPath(
            platformBitPerfectInput().copy(platformFormatExact = false),
        )
        assertThat(report.bitPerfect).isFalse()
        assertThat(report.platformBitPerfectActive).isTrue()
        assertThat(signalMode(report)).isEqualTo(SignalMode.DIRECT)
        val precisionCheck = report.checks.last { it.labelRes == com.lastwave.app.R.string.signal_label_output }
        assertThat(precisionCheck.passed).isFalse()
        assertThat(precisionCheck.detailRes).isEqualTo(com.lastwave.app.R.string.signal_detail_platform_format_lossy)
    }

    @Test
    fun directDepthLosslessRulesAndActiveRouteMatchingAreStrict() {
        val i16 = androidx.media3.common.C.ENCODING_PCM_16BIT
        val i24 = androidx.media3.common.C.ENCODING_PCM_24BIT
        val i32 = androidx.media3.common.C.ENCODING_PCM_32BIT
        val f32 = androidx.media3.common.C.ENCODING_PCM_FLOAT
        assertThat(NativeProcessingAudioSink.isDirectDepthLossless(i16, i16)).isTrue()
        assertThat(NativeProcessingAudioSink.isDirectDepthLossless(i16, i24)).isTrue()
        assertThat(NativeProcessingAudioSink.isDirectDepthLossless(i16, i32)).isTrue()
        assertThat(NativeProcessingAudioSink.isDirectDepthLossless(i16, f32)).isTrue()
        assertThat(NativeProcessingAudioSink.isDirectDepthLossless(i24, i32)).isTrue()
        assertThat(NativeProcessingAudioSink.isDirectDepthLossless(i24, f32)).isTrue()
        assertThat(NativeProcessingAudioSink.isDirectDepthLossless(i32, i32)).isTrue()
        assertThat(NativeProcessingAudioSink.isDirectDepthLossless(f32, f32)).isTrue()
        assertThat(NativeProcessingAudioSink.isDirectDepthLossless(i32, f32)).isFalse()
        assertThat(NativeProcessingAudioSink.isDirectDepthLossless(i32, i24)).isFalse()
        assertThat(NativeProcessingAudioSink.isDirectDepthLossless(i24, i16)).isFalse()
        assertThat(NativeProcessingAudioSink.isDirectDepthLossless(f32, i24)).isFalse()
        assertThat(NativeProcessingAudioSink.isDirectDepthLossless(0, i16)).isFalse()

        val targetId = 7
        val usage = android.media.AudioAttributes.USAGE_MEDIA
        val contentType = android.media.AudioAttributes.CONTENT_TYPE_MUSIC
        assertThat(
            UsbBitPerfectOutput.matchesActivePlaybackTarget(
                targetId,
                usage,
                contentType,
                listOf(UsbBitPerfectOutput.ActivePlaybackRoute(usage, contentType, targetId)),
            ),
        ).isTrue()
        assertThat(
            UsbBitPerfectOutput.matchesActivePlaybackTarget(
                targetId,
                usage,
                contentType,
                listOf(UsbBitPerfectOutput.ActivePlaybackRoute(usage, contentType, 99)),
            ),
        ).isFalse()
        assertThat(
            UsbBitPerfectOutput.matchesActivePlaybackTarget(targetId, usage, contentType, emptyList()),
        ).isFalse()
    }

    @Test
    fun platformBitPerfectPassesWithFixedVolumeBelowMax() {
        val report = evaluateSignalPath(
            platformBitPerfectInput().copy(
                exclusiveHardwareVolume = false,
                systemVolumeFixed = true,
                appVolume = 1f,
                systemVolume = 4,
                systemVolumeMax = 15,
            ),
        )
        assertThat(report.bitPerfect).isTrue()
        assertThat(report.platformBitPerfectActive).isTrue()
        assertThat(report.volumeMode).isEqualTo("Hardware Volume")
    }

    @Test
    fun platformBitPerfectFailsGoldWhenSoftwareAttenuated() {
        val sysScaled = evaluateSignalPath(
            platformBitPerfectInput().copy(
                systemVolume = 8,
                systemVolumeMax = 15,
                appVolume = 0.5f,
            ),
        )
        assertThat(sysScaled.bitPerfect).isFalse()
        assertThat(sysScaled.platformBitPerfectActive).isTrue()
        assertThat(signalMode(sysScaled)).isEqualTo(SignalMode.DIRECT)

        val appScaled = evaluateSignalPath(
            platformBitPerfectInput().copy(
                systemVolume = 15,
                systemVolumeMax = 15,
                appVolume = 0.5f,
            ),
        )
        assertThat(appScaled.bitPerfect).isFalse()
        assertThat(appScaled.platformBitPerfectActive).isTrue()
        assertThat(signalMode(appScaled)).isEqualTo(SignalMode.DIRECT)
    }

    @Test
    fun platformBitPerfectLossyTrackIsDirectNotBitPerfect() {
        val report = evaluateSignalPath(
            platformBitPerfectInput().copy(isLossless = false),
        )
        assertThat(report.bitPerfect).isFalse()
        assertThat(report.platformBitPerfectActive).isTrue()
        assertThat(signalMode(report)).isEqualTo(SignalMode.DIRECT)
    }

    @Test
    fun platformBitPerfectWithUndisclosedDacRatesStillVerifies() {
        val report = evaluateSignalPath(
            platformBitPerfectInput().copy(
                dac = dac.copy(sampleRatesHz = emptyList()),
            ),
        )
        assertThat(report.bitPerfect).isTrue()
        assertThat(report.outputRateHz).isEqualTo(96000)
        assertThat(report.checks.all { it.passed }).isTrue()
    }

    @Test
    fun platformBitPerfectWithResamplingEqOrFallbackIsNotBitPerfect() {
        val resampled = evaluateSignalPath(
            platformBitPerfectInput().copy(appOutputRateHz = 48000),
        )
        assertThat(resampled.bitPerfect).isFalse()

        val withEq = evaluateSignalPath(
            platformBitPerfectInput().copy(parametricEqActive = true),
        )
        assertThat(withEq.bitPerfect).isFalse()
        assertThat(withEq.platformBitPerfectActive).isTrue()
        assertThat(signalMode(withEq)).isEqualTo(SignalMode.DIRECT_EQ)

        val fallback = evaluateSignalPath(
            platformBitPerfectInput().copy(clockFallbackResampled = true),
        )
        assertThat(fallback.bitPerfect).isFalse()
        assertThat(fallback.platformBitPerfectActive).isFalse()
    }

    @Test
    fun platformBitPerfectReportsGrantedContainerBits() {
        val report = evaluateSignalPath(
            platformBitPerfectInput().copy(wireBits = 24),
        )
        assertThat(report.bitPerfect).isTrue()
        assertThat(report.outputBits).isEqualTo(24)
    }

    private fun platformBitPerfectInput() = exclusiveInput().copy(
        usbExclusiveActive = false,
        exclusiveClockMatched = false,
        exclusiveHardwareVolume = false,
        routeVerified = true,
        platformBitPerfectConfigured = true,
        systemVolume = 15,
        systemVolumeMax = 15,
        systemVolumeFixed = false,
        appVolume = 1f,
    )

    @Test
    fun exclusiveWithoutClockMatchIsNeverGold() {
        val report = evaluateSignalPath(
            exclusiveInput().copy(
                exclusiveClockMatched = false,
                routeVerified = false,
            ),
        )
        assertThat(report.bitPerfect).isFalse()
    }

    @Test
    fun exclusiveHardwareVolumePassesBelowMaxSystemVolumeAtUnityAppGain() {
        val report = evaluateSignalPath(
            exclusiveInput().copy(
                appVolume = 1f,
                exclusiveHardwareVolume = true,
                systemVolume = 3,
                systemVolumeMax = 15,
            ),
        )
        assertThat(report.bitPerfect).isTrue()
    }

    @Test
    fun exclusiveSoftwareVolumeReportsDirectNotBitPerfect() {
        val report = evaluateSignalPath(
            exclusiveInput().copy(
                exclusiveHardwareVolume = false,
                systemVolume = 8,
                systemVolumeMax = 15,
                systemVolumeFixed = false,
                appVolume = 8f / 15f,
            ),
        )
        assertThat(report.bitPerfect).isFalse()
        assertThat(report.usbExclusiveActive).isTrue()
        assertThat(signalMode(report)).isEqualTo(SignalMode.DIRECT)
    }

    @Test
    fun exclusiveLossyTrackIsDirectNotBitPerfect() {
        val report = evaluateSignalPath(
            exclusiveInput().copy(isLossless = false),
        )
        assertThat(report.bitPerfect).isFalse()
        assertThat(report.usbExclusiveActive).isTrue()
        assertThat(signalMode(report)).isEqualTo(SignalMode.DIRECT)
    }

    @Test
    fun exclusiveSoftwareVolumeIsGoldAtUnityGain() {
        val report = evaluateSignalPath(
            exclusiveInput().copy(
                exclusiveHardwareVolume = false,
                systemVolume = 15,
                systemVolumeMax = 15,
                systemVolumeFixed = false,
                appVolume = 1f,
            ),
        )
        assertThat(report.bitPerfect).isTrue()
    }

    @Test
    fun exclusiveUsesDecodedOutputRateWhenSourceMetadataMissing() {
        val report = evaluateSignalPath(
            exclusiveInput().copy(
                sourceRateHz = null,
                sourceBitDepth = null,
                appOutputRateHz = 44100,
            ),
        )
        assertThat(report.bitPerfect).isTrue()
        assertThat(report.sourceRateHz).isEqualTo(44100)
        assertThat(report.appRateHz).isEqualTo(44100)
        assertThat(report.usbExclusiveActive).isTrue()
        assertThat(report.checks.all { it.passed }).isTrue()
    }

    @Test
    fun clockFallbackResampledFailsGoldWithDacUnsupportedDetail() {
        val report = evaluateSignalPath(
            exclusiveInput().copy(
                sourceRateHz = 88200,
                appOutputRateHz = 96000,
                clockFallbackResampled = true,
                exclusiveClockMatched = false,
            ),
        )
        assertThat(report.bitPerfect).isFalse()
        assertThat(report.clockFallbackResampled).isTrue()
        val resamplerCheck = report.checks.first { it.labelRes == com.lastwave.app.R.string.signal_label_resampler }
        assertThat(resamplerCheck.passed).isFalse()
        assertThat(resamplerCheck.detailRes).isEqualTo(com.lastwave.app.R.string.signal_detail_resample_dac_unsupported)
        val outputCheck = report.checks.last { it.labelRes == com.lastwave.app.R.string.signal_label_output }
        assertThat(outputCheck.passed).isFalse()
        assertThat(outputCheck.detailRes).isEqualTo(com.lastwave.app.R.string.signal_detail_usb_clock_fallback)
    }

    @Test
    fun sourceBitDepthMatchesLabelAndNeverForcedTo32Bit() {
        val report = evaluateSignalPath(
            exclusiveInput().copy(
                sourceLabel = "16/48kHz",
                sourceRateHz = 48000,
                sourceBitDepth = 32, // Even if an upstream component erroneously reported 32
                appOutputRateHz = 48000,
            ),
        )
        assertThat(report.bitPerfect).isTrue()
        val srcCheck = report.checks.first { it.labelRes == com.lastwave.app.R.string.signal_label_source }
        assertThat(srcCheck.passed).isTrue()
        assertThat(srcCheck.detailArgs).containsExactly("16/48kHz", 16, 48000).inOrder()
    }

    @Test
    fun highSampleRateDoesNotForceBitDepthInSignalPathOrUsbRequest() {
        val report16x96 = evaluateSignalPath(
            exclusiveInput().copy(
                sourceLabel = "16/96kHz",
                sourceRateHz = 96_000,
                sourceBitDepth = 16,
                appOutputRateHz = 96_000,
            ),
        )
        val src16 = report16x96.checks.first { it.labelRes == com.lastwave.app.R.string.signal_label_source }
        assertThat(src16.detailArgs).containsExactly("16/96kHz", 16, 96_000).inOrder()

        val report24x352 = evaluateSignalPath(
            exclusiveInput().copy(
                sourceLabel = "24/352.8kHz",
                sourceRateHz = 352_800,
                sourceBitDepth = 24,
                appOutputRateHz = 352_800,
            ),
        )
        val src24 = report24x352.checks.first { it.labelRes == com.lastwave.app.R.string.signal_label_source }
        assertThat(src24.detailArgs).containsExactly("24/352.8kHz", 24, 352_800).inOrder()

        assertThat(ExclusiveUsbOutput.resolveWireBits(sourceBits = 16, bitDepthHint = null, hasRateOverride = false))
            .isEqualTo(16)
        assertThat(ExclusiveUsbOutput.resolveWireBits(sourceBits = 24, bitDepthHint = 24, hasRateOverride = false))
            .isEqualTo(24)
        assertThat(ExclusiveUsbOutput.resolveWireBits(sourceBits = 0, bitDepthHint = null, hasRateOverride = true))
            .isEqualTo(24)
        assertThat(ExclusiveUsbOutput.resolveWireBits(sourceBits = 0, bitDepthHint = null, hasRateOverride = false))
            .isEqualTo(16)
    }

    @Test
    fun handbackHoldWaitsUntilUsbOutputReturnsOrWindowExpires() {
        assertThat(
            ExclusiveUsbOutput.shouldHoldHandback(releasedAtMs = 1_000L, nowMs = 1_500L, usbOutputPresent = false),
        ).isTrue()
        assertThat(
            ExclusiveUsbOutput.shouldHoldHandback(releasedAtMs = 1_000L, nowMs = 1_500L, usbOutputPresent = true),
        ).isFalse()
        assertThat(
            ExclusiveUsbOutput.shouldHoldHandback(releasedAtMs = 1_000L, nowMs = 3_500L, usbOutputPresent = false),
        ).isFalse()
        assertThat(
            ExclusiveUsbOutput.shouldHoldHandback(releasedAtMs = 0L, nowMs = 1_500L, usbOutputPresent = false),
        ).isFalse()
    }

    @Test
    fun thirtyTwoBitIntNeverFallsBackToFloat32OnPlatformBitPerfect() {
        val enc24 = 21
        val enc32 = 22
        assertThat(UsbBitPerfectOutput.rankedAndroidEncodingsFor(enc32, enc24, enc32))
            .asList()
            .containsExactly(enc32)
        assertThat(UsbBitPerfectOutput.rankedAndroidEncodingsFor(0, enc24, enc32))
            .isEmpty()
        assertThat(
            UsbBitPerfectOutput.rankedAndroidEncodingsFor(android.media.AudioFormat.ENCODING_PCM_16BIT, enc24, enc32)
                .toList(),
        ).containsAtLeast(android.media.AudioFormat.ENCODING_PCM_16BIT, enc24, enc32)
    }

    @Test
    fun exclusiveClockDriftUsesFrameClockNotExoPosition() {
        val tracker = StreamHealthTracker()
        val rate = 176_400
        assertThat(tracker.sampleExclusive(0L, rate, 1_000L, true)).isNull()
        val first = tracker.sampleExclusive(rate.toLong(), rate, 2_000L, true)
        assertThat(first).isNotNull()
        assertThat(kotlin.math.abs(first!!)).isLessThan(5_000.0)
    }

    @Test
    fun exclusiveClockDriftSurvivesBlockingUsbWriteCatchUp() {
        val tracker = StreamHealthTracker()
        val rate = 96_000
        assertThat(tracker.sampleExclusive(0L, rate, 0L, true)).isNull()
        // 1 s wall, no new frames: write() still blocked. Stay on measuring,
        // do not treat it as a stall that wipes the estimate forever.
        assertThat(tracker.sampleExclusive(0L, rate, 1_000L, true)).isNull()
        // 3 s of frames land in one tick after the JNI write returns.
        val caught = tracker.sampleExclusive(rate * 3L, rate, 3_000L, true)
        assertThat(caught).isNotNull()
        assertThat(kotlin.math.abs(caught!!)).isLessThan(5_000.0)
        val next = tracker.sampleExclusive(rate * 4L, rate, 4_000L, true)
        assertThat(next).isNotNull()
        assertThat(kotlin.math.abs(next!!)).isLessThan(5_000.0)
    }

    @Test
    fun exclusiveFallbackRateSelectionOnlyAppliesToUnsupportedRates() {
        val dacRates = listOf(44100, 48000, 96000, 192000)
        // 176.4 kHz unsupported by DAC -> falls back to 192 kHz
        assertThat(MusicPlayer.selectExclusiveRateFallback(176400, dacRates)).isEqualTo(192000)
        // 44.1 kHz supported -> no fallback (null)
        assertThat(MusicPlayer.selectExclusiveRateFallback(44100, dacRates)).isNull()
        // 96 kHz supported -> no fallback (null)
        assertThat(MusicPlayer.selectExclusiveRateFallback(96000, dacRates)).isNull()
        // 192 kHz supported -> no fallback (null)
        assertThat(MusicPlayer.selectExclusiveRateFallback(192000, dacRates)).isNull()
    }

    @Test
    fun ninetySixMaxDacFallsBackFromAllHigherRatesTo96k() {
        val dac96Max = listOf(44100, 48000, 96000)
        val dac96Only = listOf(96000)
        for (highRate in listOf(176400, 192000, 352800, 384000)) {
            assertThat(MusicPlayer.selectExclusiveRateFallback(highRate, dac96Max)).isEqualTo(96000)
            assertThat(MusicPlayer.selectExclusiveRateFallback(highRate, dac96Only)).isEqualTo(96000)
        }
        assertThat(MusicPlayer.selectExclusiveRateFallback(96000, dac96Only)).isNull()
    }

    @Test
    fun requiredIsoPacketBytesDetects96kEndpointOverflowAt192k() {
        // Full-Speed 96 kHz / 24-bit stereo: 96 frames * 6 bytes = 576 bytes/ms
        assertThat(ExclusiveUsbOutput.requiredIsoPacketBytes(96000, 2, 24, interval = 1, usbSpeed = 2))
            .isEqualTo(576)
        assertThat(ExclusiveUsbOutput.requiredIsoPacketBytes(192000, 2, 24, interval = 1, usbSpeed = 2))
            .isEqualTo(1152)
        // High-Speed 96 kHz / 24-bit stereo: 12 frames/uframe * 6 bytes = 72 bytes
        assertThat(ExclusiveUsbOutput.requiredIsoPacketBytes(96000, 2, 24, interval = 1, usbSpeed = 3))
            .isEqualTo(72)
        assertThat(ExclusiveUsbOutput.requiredIsoPacketBytes(192000, 2, 24, interval = 1, usbSpeed = 3))
            .isEqualTo(144)
    }

    @Test
    fun trackTransitionAfterFallbackRestoresTrueBitPerfectOnSupportedTrack() {
        val dacRates = listOf(44100, 48000, 96000, 192000)

        // Track 1: 176.4 kHz FLAC unsupported on this DAC -> falls back to 192 kHz
        val track1FallbackRate = MusicPlayer.selectExclusiveRateFallback(176400, dacRates)
        assertThat(track1FallbackRate).isEqualTo(192000)

        val track1Report = evaluateSignalPath(
            exclusiveInput().copy(
                sourceLabel = "24/176.4kHz",
                sourceRateHz = 176400,
                sourceBitDepth = 24,
                appOutputRateHz = track1FallbackRate ?: 176400,
                clockFallbackResampled = true,
                exclusiveClockMatched = false,
            ),
        )
        assertThat(track1Report.bitPerfect).isFalse()
        assertThat(track1Report.clockFallbackResampled).isTrue()

        // Track 2: Next song in playlist is 44.1 kHz FLAC -> natively supported!
        val track2FallbackRate = MusicPlayer.selectExclusiveRateFallback(44100, dacRates)
        assertThat(track2FallbackRate).isNull()

        val track2Report = evaluateSignalPath(
            exclusiveInput().copy(
                sourceLabel = "16/44.1kHz",
                sourceRateHz = 44100,
                sourceBitDepth = 16,
                appOutputRateHz = 44100,
                clockFallbackResampled = false,
                exclusiveClockMatched = true,
            ),
        )
        assertThat(track2Report.bitPerfect).isTrue()
        assertThat(track2Report.clockFallbackResampled).isFalse()
        assertThat(track2Report.appRateHz).isEqualTo(44100)
        assertThat(track2Report.sourceRateHz).isEqualTo(44100)
    }

    private fun exclusiveInput() = SignalPathInput(
        sourceLabel = "FLAC",
        sourceRateHz = 96000,
        sourceBitDepth = 24,
        isLossless = true,
        appOutputRateHz = 96000,
        platformMixerRateHz = 48000,
        dspBypassEnabled = true,
        crossfadeMixing = false,
        speed = 1f,
        appVolume = 1f,
        systemVolume = 8,
        systemVolumeMax = 15,
        systemVolumeFixed = false,
        dac = dac,
        routedToDac = true,
        routeVerified = true,
        driftPpm = null,
        glitchCount = 0,
        isPlaying = true,
        platformBitPerfectConfigured = false,
        usbExclusiveActive = true,
        exclusiveClockMatched = true,
        exclusiveHardwareVolume = true,
    )
}

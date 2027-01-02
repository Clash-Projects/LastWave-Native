/*
 * Copyright (C) 2026 LastWave Authors (https://github.com/Clash-Projects/LastWave-Native)
 *
 * SPDX-License-Identifier: GPL-3.0-only
 *
 * This file is part of LastWave.
 *
 * LastWave is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, version 3 of the License.
 *
 * LastWave is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with LastWave. If not, see <https://www.gnu.org/licenses/>.
 */

@file:OptIn(androidx.media3.common.util.UnstableApi::class)

package com.lastwave.app.playback

import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.os.Build
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.media3.common.AudioAttributes
import androidx.media3.common.AuxEffectInfo
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.Clock
import androidx.media3.exoplayer.audio.AudioOffloadSupport
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Media3 multiplies the AudioTrack buffer by 8 once AudioTrack playback params
 * are enabled, headroom for 8x speed: 2.6 s (6 s over Bluetooth). A normal
 * AudioTrack stays silent until its buffer is full, so every start and skip
 * waited that long. Sized for the speed in use, first audio comes ~0.6 s sooner.
 */
class OutputBufferSizing(private val speed: () -> Float) : DefaultAudioSink.AudioTrackBufferSizeProvider {
    override fun getBufferSizeInBytes(
        minBufferSizeInBytes: Int,
        encoding: Int,
        outputMode: Int,
        pcmFrameSize: Int,
        sampleRate: Int,
        bitrate: Int,
        maxAudioTrackPlaybackSpeed: Double,
    ): Int = DefaultAudioSink.AudioTrackBufferSizeProvider.DEFAULT.getBufferSizeInBytes(
        minBufferSizeInBytes, encoding, outputMode, pcmFrameSize, sampleRate, bitrate,
        speed().coerceAtLeast(1f).toDouble().coerceAtMost(maxAudioTrackPlaybackSpeed),
    )
}

/**
 * Runs the optional native Float32 DSP in front of Media3 while keeping an
 * independent, conservative [DefaultAudioSink] ready as the fail-open path.
 * Devices that reject Float32 AudioTrack still receive the native DSP result;
 * Media3 performs only the final Float32-to-PCM16 conversion. If native/JNI
 * processing itself fails, the untouched source buffer is retried through the
 * plain platform PCM path.
 *
 * Bit-Perfect clean path: when requested, decoded PCM of ANY depth
 * (16/24/32-bit integer or Float) is handed to the platform sink untouched —
 * no Float conversion, no libsoxr resampler, no DSP container, no AudioFX.
 * The source sample rate therefore drives the opened AudioTrack directly.
 */
class NativeProcessingAudioSink(
    private val enhancedDelegate: DefaultAudioSink,
    private val fallbackDelegate: DefaultAudioSink,
    private val processor: NativePcmAudioProcessor,
    private val onPlatformEffectsRequired: (Boolean) -> Unit = {},
    private val usbOutput: UsbBitPerfectOutput? = null,
    private val exclusiveUsb: ExclusiveUsbOutput? = null,
    /** Fork: AAudio exclusive (MMAP) output on the phone's own outputs. */
    private val internalDirect: InternalDirectOutput? = null,
    /** Loudness normalization; only touches the processed (non-bit-perfect) output. */
    private val loudness: LoudnessStage? = null,
    spatialisation: () -> Boolean = { false },
) : AudioSink {
    private val spatial = SpatialStage(spatialisation)
    private var activeDelegate: DefaultAudioSink = fallbackDelegate
    // Read on the main thread for the signal-path verdict, written on the
    // renderer thread — volatile so bypass/stale reads never go stale.
    @Volatile private var processingActive = false
    private var floatOutputDisabled = false
    private var nativePathDisabled = false
    private var playing = false
    @Volatile private var bitPerfectRequested = false
    // Generation tracking so the verdict can separate bitPerfectRequested
    // from bitPerfectActuallyActive: the flag only takes effect when the sink
    // next configures (next track). A mid-track toggle leaves stale config.
    @Volatile private var bitPerfectAtConfigure = false
    // Only a granted BIT_PERFECT mixer ignores AudioTrack volume. Elsewhere
    // software gain lands behind the whole AudioTrack buffer (4.6 s on a
    // shared mixer), so a fade or mute was heard seconds late.
    @Volatile private var mixerIgnoresVolume = false
    @Volatile private var directOutputEncoding = 0
    @Volatile private var lastMixerVerifyMs = 0L
    var onPlatformBitPerfectLost: (() -> Unit)? = null
    var onDsdFocusBlocked: (() -> Unit)? = null
    var onPlatformVolumeChanged: (() -> Unit)? = null

    init {
        usbOutput?.onAttributesLost = { onPlatformBitPerfectLost?.invoke() }
        usbOutput?.onVolumeStateChanged = { onPlatformVolumeChanged?.invoke() }
    }
    @Volatile private var hasConfigured = false
    @Volatile private var exclusiveWanted = false
    @Volatile private var usbExclusive = false
    @Volatile private var exclusiveStartFailed = false
    @Volatile private var exclusiveEnded = false
    @Volatile private var playbackLooper: Looper? = null
    @Volatile private var pendingAndroidReconfigure = false
    /**
     * True while an Android AudioTrack delegate (enhanced or fallback) has been
     * configured and not yet flushed/reset. Used to avoid unnecessary release-settle
     * sleeps when claiming Exclusive USB from a paused/idle sink, while still waiting
     * for Media3's asynchronous AudioTrackReleaseThread when detaching a live track.
     */
    private var androidDelegateActive = false
    /**
     * Same-family fallback target for exclusive USB (e.g. 44.1 kHz for an
     * 88.2 kHz source whose rate the DAC descriptor lacks), pushed per
     * track from routing. Null = native source rate (today's behavior).
     * Renderer thread only, like the rest of the exclusive state.
     */
    private var exclusiveFallbackRateHz: Int? = null
    /** Source sample rate for which [exclusiveFallbackRateHz] was intended. */
    private var exclusiveFallbackSourceRateHz: Int? = null
    /** Source rate the exclusive converter is currently built for (0 = none). */
    private var exclusiveConvertSourceHz = 0
    /** Converted Float32 output awaiting USB queue space across calls. */
    private var pendingUsbFloat: ByteBuffer? = null
    private var pendingUsbPtsUs = 0L
    /** Last output-rate override pushed for the AudioTrack path, restored
     *  after the exclusive converter borrows the processor. */
    private var requestedOutputOverrideHz: Int? = null

    private var configuredFormat: Format? = null
    private var configuredBufferSize = 0
    private var configuredOutputChannels: IntArray? = null
    private var processedFormat: Format? = null
    private var outputChannelCount = 2

    private var pendingInputLimit = 0
    private var pendingOutput: ByteBuffer? = null
    @Volatile
    private var lastVolume = 1f
    @Volatile private var requestedVolume = 1f
    @Volatile private var focusGain = 1f
    private var dsdFocusPauseRequested = false
    // Buffer already gain-scaled for the current direct-passthrough buffer
    // (see handleDirectPassthrough). Renderer thread only.
    private var lastGainBuffer: ByteBuffer? = null
    @Volatile private var lastDirectGain = 1f
    private val directGainDither = TriangularDither()
    private var depthCopySource: ByteBuffer? = null
    private var depthCopy: ByteBuffer? = null
    private var pendingPresentationTimeUs = 0L
    private var pendingAccessUnitCount = 0
    private var pendingOutputFrameCount = 0
    private var nextOutputPresentationTimeUs = 0L
    private val pendingSkipUs = java.util.concurrent.atomic.AtomicLong()
    private var skipCheckedBuffer: ByteBuffer? = null

    /** When the renderer last offered audio. It does so on every pass until its source has no more. */
    @Volatile var lastInputAtMs = 0L
        private set

    private var endOfStreamQueued = false
    private var endOfStreamOutput: ByteBuffer? = null

    // Internal direct (no USB DAC) state. Mutually exclusive with usbExclusive:
    // USB exclusive is tried first and the internal route refuses USB devices.
    @Volatile private var internalWanted = false
    @Volatile private var internalActive = false
    @Volatile private var internalStartFailed = false
    @Volatile private var internalEnded = false
    @Volatile private var platformTrack: DirectTrackStream? = null
    @Volatile private var platformTrackActive = false
    @Volatile private var platformTrackEnded = false
    @Volatile private var platformTrackStartUs = 0L
    @Volatile private var platformTrackStartNeedsInit = true
    @Volatile private var platformTrackBaseFrames = 0L
    @Volatile private var platformTrackSourceEncoding = 0
    @Volatile private var pendingPlatformReconfigure = false
    @Volatile private var platformDrainDeadlineMs = 0L
    private var platformGainSource: ByteBuffer? = null
    private var platformGainCopy: ByteBuffer? = null
    @Volatile private var preferredPlatformDevice: AudioDeviceInfo? = null
    @Volatile private var platformAudioAttributes: android.media.AudioAttributes? = null
    private val internalStall = OutputStallWatch(INTERNAL_STALL_MS)
    /** soxr output waiting for room in the exclusive ring (resampled mode). */
    private var pendingInternalFloat: ByteBuffer? = null
    private var pendingInternalPtsUs = 0L
    /** Channel count the shared converter emits while it serves internal direct. */
    private var converterChannels = 2

    /**
     * AutoEQ on routes where PCM never enters the native Float32 DSP (USB
     * exclusive, internal direct, Bit-Perfect AudioTrack, platform fallback).
     * The converter / processed paths get the same EQ inside the native DSP.
     */
    private val directEq = com.lastwave.app.playback.eq.DirectPcmEq()
    /** Buffer already equalised: Media3 retries the same object until consumed. */
    private var directEqBuffer: ByteBuffer? = null
    /**
     * Decoder output buffers are read-only, and on some devices the memory is
     * write-protected too: equalising one in place crashed with SIGSEGV. Such a
     * buffer is copied into [eqCopy] (owned here, reused) and the copy is what
     * gets equalised and routed; [eqCopySource] is the decoder buffer it mirrors.
     */
    private var eqCopySource: ByteBuffer? = null
    private var eqCopy: ByteBuffer? = null
    @Volatile private var downmixToStereo = false
    private var downmixCopySource: ByteBuffer? = null
    private var downmixCopy: ByteBuffer? = null
    @Volatile private var rateFallbackTargetHz = 0
    @Volatile private var preferredDeviceSupportedRates: List<Int> = emptyList()

    /**
     * Music-haptics analyser. Fed here, before any routing, because this is the
     * one place every decoded buffer passes through with its presentation time
     * (DefaultAudioSink skips custom AudioProcessors on the float path).
     */
    var hapticsAnalyzer: com.lastwave.app.playback.haptics.MusicHapticsAnalyzer? = null
    /** AutoMix EQ, kick timing and level on the processed float output; idle outside a mix. */
    val autoMixTaps = com.lastwave.app.playback.automix.engine.DeckTaps()
    /** Renderer timestamps minus this are media time, the clock AutoMix schedules in. */
    private var streamOffsetUs = 0L
    /** Buffer already analysed: Media3 retries the same object until consumed. */
    private var hapticsBuffer: ByteBuffer? = null
    // Same onset detector as haptics, driving the beat-synced fluid background.
    private val rhythmAnalyzer = com.lastwave.app.playback.haptics.MusicHapticsAnalyzer(
        com.lastwave.app.playback.rhythm.FluidRhythmEngine,
    )

    var onConfiguredFormat: ((sampleRateHz: Int, pcmEncoding: Int, channelCount: Int) -> Unit)? = null
    var bitDepthHintProvider: (() -> Int?)? = null

    override fun setListener(listener: AudioSink.Listener) {
        enhancedDelegate.setListener(listener)
        fallbackDelegate.setListener(listener)
    }

    override fun setClock(clock: Clock) {
        enhancedDelegate.setClock(clock)
        fallbackDelegate.setClock(clock)
    }

    override fun supportsFormat(format: Format): Boolean =
        getFormatSupport(format) != AudioSink.SINK_FORMAT_UNSUPPORTED

    override fun getFormatSupport(format: Format): Int {
        val fallbackSupport = fallbackDelegate.getFormatSupport(format)
        if (nativePathDisabled || !processor.isAvailable || !canProcess(format)) {
            return fallbackSupport
        }
        val floatSupport = enhancedDelegate.getFormatSupport(asFloatProbeFormat(format))
        if (!floatOutputDisabled && floatSupport != AudioSink.SINK_FORMAT_UNSUPPORTED) {
            return floatSupport
        }
        val processedPcm16Support = fallbackDelegate.getFormatSupport(asFloatProbeFormat(format))
        return if (processedPcm16Support != AudioSink.SINK_FORMAT_UNSUPPORTED) {
            processedPcm16Support
        } else fallbackSupport
    }

    override fun getFormatOffloadSupport(format: Format): AudioOffloadSupport =
        AudioOffloadSupport.DEFAULT_UNSUPPORTED

    override fun getCurrentPositionUs(sourceEnded: Boolean): Long =
        if (usbExclusive) {
            exclusiveUsb?.getCurrentPositionUs() ?: AudioSink.CURRENT_POSITION_NOT_SET
        } else if (internalActive) {
            internalDirect?.getCurrentPositionUs() ?: AudioSink.CURRENT_POSITION_NOT_SET
        } else if (platformTrackActive) {
            getPlatformTrackPositionUs()
        } else {
            activeDelegate.getCurrentPositionUs(sourceEnded)
        }

    override fun getAudioTrackBufferSizeUs(): Long =
        if (usbExclusive || internalActive || platformTrackActive) C.TIME_UNSET else activeDelegate.audioTrackBufferSizeUs

    private fun canReuseNativeProcessing(format: Format, outputChannels: IntArray?): Boolean {
        if (downmixToStereo || !processingActive || platformTrackActive || nativePathDisabled || !processor.isAvailable || bitPerfectRequested || exclusiveWanted || internalWanted) {
            return false
        }
        val current = configuredFormat ?: return false
        val currentChannels = configuredOutputChannels
        val channelsMatch = if (outputChannels == null && currentChannels == null) {
            true
        } else if (outputChannels != null && currentChannels != null) {
            outputChannels.contentEquals(currentChannels)
        } else {
            false
        }
        return channelsMatch &&
            format.sampleRate == current.sampleRate &&
            format.channelCount == current.channelCount &&
            format.pcmEncoding == current.pcmEncoding &&
            format.sampleMimeType == current.sampleMimeType
    }

    override fun configure(format: Format, specifiedBufferSize: Int, outputChannels: IntArray?) {
        playbackLooper = Looper.myLooper()
        dsdFocusPauseRequested = false
        pendingAndroidReconfigure = false
        loudness?.beginTrack(format)
        if (canReuseNativeProcessing(format, outputChannels)) {
            configuredFormat = format
            configuredBufferSize = specifiedBufferSize
            configuredOutputChannels = outputChannels?.clone()
            clearEndOfStream()
            hasConfigured = true
            exclusiveStartFailed = false
            exclusiveEnded = false
            internalEnded = false
            internalStartFailed = false
            if (format.sampleRate > 0) {
                onConfiguredFormat?.invoke(format.sampleRate, format.pcmEncoding, format.channelCount)
            }
            processor.beginStream(format.encoderDelay, format.encoderPadding)
            PlaybackDiagnostics.gaplessReuses.incrementAndGet()
            val floatFormat = processedFormat ?: asFloatFormat(
                format,
                AudioProcessor.AudioFormat(
                    processor.nativeOutputSampleRate,
                    format.channelCount,
                    C.ENCODING_PCM_FLOAT,
                ),
            )
            activeDelegate.configure(floatFormat, 0, outputChannels)
            androidDelegateActive = true
            return
        }

        pendingOutput?.let { pending ->
            if (pending.hasRemaining()) {
                runCatching {
                    activeDelegate.handleBuffer(pending, pendingPresentationTimeUs, pendingAccessUnitCount)
                }
            }
        }
        configuredFormat = format
        configuredBufferSize = specifiedBufferSize
        configuredOutputChannels = outputChannels?.clone()
        clearPending()
        clearEndOfStream()
        downmixToStereo = false
        downmixCopySource = null
        if (rateFallbackTargetHz != 0) {
            rateFallbackTargetHz = 0
            runCatching { processor.setOutputSampleRateOverride(requestedOutputOverrideHz) }
        }
        processingActive = false
        processedFormat = null
        hasConfigured = true
        exclusiveStartFailed = false
        exclusiveEnded = false
        internalEnded = false
        internalStartFailed = false
        pendingInternalFloat = null
        // A fallback target calculated for a previous track (e.g. 176.4 -> 192 kHz)
        // must never leak into a subsequent track with a different native rate (e.g. 44.1 kHz).
        if (exclusiveFallbackSourceRateHz != null && exclusiveFallbackSourceRateHz != format.sampleRate) {
            clearExclusiveConverter()
        }

        if (format.sampleRate > 0) {
            onConfiguredFormat?.invoke(format.sampleRate, format.pcmEncoding, format.channelCount)
        }
        directEqBuffer = null
        eqCopySource = null
        if (format.sampleMimeType == MimeTypes.AUDIO_RAW && format.sampleRate > 0) {
            directEq.configure(format.sampleRate, format.channelCount, format.pcmEncoding)
        }

        if (exclusiveWanted && internalWanted && internalDirect?.hasOpenStream() == true) {
            // A direct AudioTrack left open on the DAC by the previous item
            // keeps snd-usb-audio busy and would make the usbdevfs claim fail.
            internalActive = false
            runCatching { internalDirect?.reset() }
        }
        if (tryConfigureExclusiveUsb(format)) {
            internalActive = false
            bitPerfectAtConfigure = true
            return
        }
        // If USB Exclusive is currently tearing down (draining URBs / re-attaching
        // snd-usb-audio), defer opening any Android AudioTrack / InternalDirect until
        // handleBuffer() observes teardown completion.
        if (!exclusiveWanted && exclusiveUsb?.isAwaitingTeardown(2_500L) == true) {
            if (platformTrackActive) releasePlatformTrack(clearUsbFormat = true)
            internalActive = false
            pendingAndroidReconfigure = true
            bitPerfectAtConfigure = false
            return
        }
        // When Bit-Perfect uses Android 14+ platform mixer on a USB DAC, prefer it
        // over InternalDirect so both features coexist cleanly without InternalDirect
        // hijacking the USB DAC route.
        if (bitPerfectRequested && !exclusiveWanted && usbOutput?.isUsbTargetAttached() == true) {
            if (internalDirect?.hasOpenStream() == true) {
                internalActive = false
                runCatching { internalDirect?.reset() }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
                tryConfigurePlatformBitPerfectTrack(format, outputChannels)
            ) {
                internalActive = false
                bitPerfectAtConfigure = true
                return
            }
            if (deferPlatformTrackDrainIfBusy()) {
                return
            }
            if (tryConfigureBitPerfectDirect(format, specifiedBufferSize, outputChannels)) {
                if (usbOutput.isConfigured()) {
                    internalActive = false
                    bitPerfectAtConfigure = true
                    return
                }
                directOutputEncoding = 0
                depthCopySource = null
                mixerIgnoresVolume = false
                usbOutput.setFormat(null)
            }
        } else if (!exclusiveWanted && deferPlatformTrackDrainIfBusy()) {
            return
        }
        // A previous item may have run direct; this one renegotiates below.
        internalActive = false
        if (tryConfigureInternalDirect(format)) {
            bitPerfectAtConfigure = bitPerfectRequested
            return
        }
        // Not engaging this time: never keep the exclusive endpoint reserved.
        if (internalWanted && internalDirect?.hasOpenStream() == true) runCatching { internalDirect?.reset() }

        if (bitPerfectRequested) {
            Log.i(
                TAG,
                "BIT-PERFECT REQUEST srcRate=${format.sampleRate} " +
                    "srcEnc=${format.pcmEncoding} srcCh=${format.channelCount}",
            )
            if (tryConfigureBitPerfectDirect(format, specifiedBufferSize, outputChannels)) {
                bitPerfectAtConfigure = true
                return
            }
            bitPerfectAtConfigure = false
            Log.w(
                TAG,
                "BIT-PERFECT compat path: direct ${format.pcmEncoding}/${format.sampleRate} Hz " +
                    "unavailable; DSP-bypassed conversion follows (verdict must fail)",
            )
        } else {
            bitPerfectAtConfigure = false
        }

        if (!nativePathDisabled && processor.isAvailable && canProcess(format) &&
            tryConfigureNativePath(format, outputChannels)
        ) {
            return
        }
        configureFallback(format, specifiedBufferSize, outputChannels)
    }

    /**
     * Dedicated Bit-Perfect clean path for every PCM depth: the decoder's
     * buffer reaches AudioTrack with no Float conversion, no SRC and no DSP.
     * Returns false when the device cannot open the source format directly —
     * the caller then falls through to the DSP-bypassed compatibility path,
     * which the signal-path verdict must NOT report as bit-perfect.
     */
    private fun tryConfigurePlatformBitPerfectTrack(
        format: Format,
        outputChannels: IntArray?,
    ): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return false
        val output = usbOutput ?: return false
        val target = preferredPlatformDevice ?: return false
        if (target.type != AudioDeviceInfo.TYPE_USB_DEVICE && target.type != AudioDeviceInfo.TYPE_USB_HEADSET) {
            return false
        }
        if (format.sampleMimeType != MimeTypes.AUDIO_RAW ||
            format.sampleRate <= 0 ||
            format.channelCount !in 1..2 ||
            format.pcmEncoding !in SUPPORTED_ENCODINGS
        ) {
            return false
        }
        // DefaultAudioSink trims encoder delay/padding; keep trimmed streams there for gapless playback.
        if (format.encoderDelay != 0 || format.encoderPadding != 0) {
            return false
        }
        if (outputChannels != null &&
            (outputChannels.size != format.channelCount || outputChannels.withIndex().any { (i, ch) -> i != ch })
        ) {
            return false
        }
        val routedRates = preferredDeviceSupportedRates
        if (routedRates.isNotEmpty() && format.sampleRate !in routedRates) {
            return false
        }
        // Tempo/pitch lives inside DefaultAudioSink's Sonic stage, which DirectTrackStream bypasses.
        if (runCatching { activeDelegate.getPlaybackParameters() }.getOrNull()
                ?.let { it.speed != 1f || it.pitch != 1f } == true
        ) {
            return false
        }
        // Reuse the live track on same-format transitions so queued frames at the end of the previous song finish playing.
        val existing = platformTrack
        if (platformTrackActive && existing != null && existing.isAlive() &&
            existing.isBitPerfectMixerActive &&
            platformTrackSourceEncoding == format.pcmEncoding &&
            existing.sampleRateHz == format.sampleRate &&
            existing.channelCount == format.channelCount &&
            output.isConfigured() &&
            output.isActualRouteMatched(target.id) &&
            existing.routedDeviceId().let { it == null || it == target.id }
        ) {
            platformTrackEnded = false
            pendingPlatformReconfigure = false
            platformDrainDeadlineMs = 0L
            platformGainSource = null
            lastMixerVerifyMs = 0L
            lastGainBuffer = null
            mixerIgnoresVolume = true
            processingActive = false
            processedFormat = null
            syncDelegateVolume()
            notifyPlatformEffectsRequired(false)
            if (playing) existing.play()
            return true
        }
        // Leave a draining track alone on format changes; caller defers switching until queued frames finish.
        if (platformTrackActive && playing && isPlatformTrackAlive() && hasPlatformTrackPendingData()) {
            return false
        }
        if (platformTrackActive) {
            releasePlatformTrack(clearUsbFormat = false)
        }
        directOutputEncoding = 0
        depthCopySource = null
        return try {
            safeResetProcessor()
            configureUsbOutput(format, format.pcmEncoding, outputChannels)
            if (!output.isConfigured()) {
                return false
            }
            val targetEncoding = media3EncodingFor(output.activeAndroidEncoding)
                .takeIf { it in SUPPORTED_ENCODINGS }
                ?: format.pcmEncoding
            val wireEncoding = wireEncodingForMedia3(targetEncoding)
            if (wireEncoding == null) {
                output.setFormat(null)
                return false
            }
            val attrs = platformAudioAttributes ?: android.media.AudioAttributes.Builder()
                .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                .setContentType(android.media.AudioAttributes.CONTENT_TYPE_MUSIC)
                .build()
            val candidate = DirectTrackStream(attrs, output)
            val opened = candidate.open(
                rateHz = format.sampleRate,
                channels = format.channelCount,
                wireEncoding = wireEncoding,
                preferredUsbDevice = target,
                requestBitPerfectMixer = true,
            )
            if (!opened || !candidate.isBitPerfectMixerActive) {
                candidate.release(clearUsbFormat = true)
                output.setFormat(null)
                return false
            }
            releaseMixerTracks()
            platformTrack = candidate
            platformTrackActive = true
            platformTrackEnded = false
            platformTrackStartUs = 0L
            platformTrackStartNeedsInit = true
            platformTrackBaseFrames = candidate.playedFrames()
            platformTrackSourceEncoding = format.pcmEncoding
            pendingPlatformReconfigure = false
            platformDrainDeadlineMs = 0L
            platformGainSource = null
            mixerIgnoresVolume = true
            directOutputEncoding = targetEncoding
            lastMixerVerifyMs = 0L
            processingActive = false
            processedFormat = null
            lastGainBuffer = null
            lastDirectGain = 1f
            syncDelegateVolume()
            notifyPlatformEffectsRequired(false)
            if (playing) candidate.play()
            Log.i(
                TAG,
                "BIT-PERFECT PLATFORM TRACK rate=${format.sampleRate} srcEnc=${format.pcmEncoding} " +
                    "wireEnc=$targetEncoding ch=${format.channelCount} target=${target.id}",
            )
            true
        } catch (error: Exception) {
            releasePlatformTrack(clearUsbFormat = true)
            directOutputEncoding = 0
            depthCopySource = null
            mixerIgnoresVolume = false
            Log.w(TAG, "Bit-Perfect platform AudioTrack configure failed", error)
            false
        } catch (error: LinkageError) {
            releasePlatformTrack(clearUsbFormat = true)
            directOutputEncoding = 0
            depthCopySource = null
            mixerIgnoresVolume = false
            Log.w(TAG, "Bit-Perfect platform AudioTrack linkage failed", error)
            false
        }
    }

    private fun tryConfigureBitPerfectDirect(
        format: Format,
        specifiedBufferSize: Int,
        outputChannels: IntArray?,
    ): Boolean {
        if (format.sampleMimeType != MimeTypes.AUDIO_RAW ||
            format.sampleRate <= 0 ||
            format.channelCount !in 1..2 ||
            format.pcmEncoding !in SUPPORTED_ENCODINGS
        ) {
            return false
        }
        val routedRates = preferredDeviceSupportedRates
        if (!usbExclusive && routedRates.isNotEmpty() && format.sampleRate !in routedRates) {
            return false
        }
        if (platformTrackActive) {
            releasePlatformTrack(clearUsbFormat = false)
        }
        directOutputEncoding = 0
        depthCopySource = null
        return try {
            safeResetProcessor()
            // Negotiate BIT_PERFECT mixer format before opening AudioTrack so we can
            // widen container depth (e.g. 16 -> 24/32-bit) losslessly when required.
            configureUsbOutput(format, format.pcmEncoding, outputChannels)
            val usbConfigured = usbOutput?.isConfigured() == true
            val targetEncoding = if (usbConfigured) {
                media3EncodingFor(usbOutput?.activeAndroidEncoding ?: 0)
                    .takeIf { it in SUPPORTED_ENCODINGS }
                    ?: format.pcmEncoding
            } else {
                format.pcmEncoding
            }
            val delegateFormat = if (targetEncoding == format.pcmEncoding) {
                format
            } else {
                format.buildUpon().setPcmEncoding(targetEncoding).build()
            }
            if (targetEncoding == C.ENCODING_PCM_FLOAT) {
                // Float sources need a Float AudioTrack to stay bit-exact;
                // the PCM16-only fallback would quantize them.
                if (floatOutputDisabled ||
                    enhancedDelegate.getFormatSupport(delegateFormat) == AudioSink.SINK_FORMAT_UNSUPPORTED
                ) {
                    usbOutput?.setFormat(null)
                    return false
                }
                mixerIgnoresVolume = usbConfigured
                directOutputEncoding = targetEncoding
                lastMixerVerifyMs = 0L
                enhancedDelegate.configure(delegateFormat, specifiedBufferSize, outputChannels)
                if (activeDelegate !== enhancedDelegate) safeFlush(fallbackDelegate)
                activeDelegate = enhancedDelegate
                androidDelegateActive = true
                processingActive = false
                processedFormat = null
                lastGainBuffer = null
                lastDirectGain = 1f
                syncDelegateVolume()
                notifyPlatformEffectsRequired(false)
                if (playing) enhancedDelegate.play()
            } else {
                // Integer PCM container (exact or losslessly widened to match DAC
                // BIT_PERFECT preference): source rate drives AudioTrack directly.
                mixerIgnoresVolume = usbConfigured
                directOutputEncoding = targetEncoding
                lastMixerVerifyMs = 0L
                fallbackDelegate.configure(delegateFormat, specifiedBufferSize, outputChannels)
                if (activeDelegate !== fallbackDelegate) safeFlush(enhancedDelegate)
                activeDelegate = fallbackDelegate
                androidDelegateActive = true
                processingActive = false
                processedFormat = null
                lastGainBuffer = null
                lastDirectGain = 1f
                syncDelegateVolume()
                notifyPlatformEffectsRequired(false)
                if (playing) fallbackDelegate.play()
            }
            Log.i(
                TAG,
                "BIT-PERFECT OUTPUT ACTUAL rate=${format.sampleRate} srcEnc=${format.pcmEncoding} " +
                    "wireEnc=$targetEncoding ch=${format.channelCount} DSP=false SRC=false " +
                    "softwareGain=false active=true",
            )
            true
        } catch (error: Exception) {
            directOutputEncoding = 0
            depthCopySource = null
            mixerIgnoresVolume = false
            usbOutput?.setFormat(null)
            Log.w(TAG, "Bit-Perfect direct configure failed", error)
            PlaybackDiagnostics.event("AudioSink", "Bit-Perfect direct configure failed: ${error.javaClass.simpleName}: ${error.message}")
            false
        } catch (error: LinkageError) {
            directOutputEncoding = 0
            depthCopySource = null
            mixerIgnoresVolume = false
            usbOutput?.setFormat(null)
            Log.w(TAG, "Bit-Perfect direct configure linkage failed", error)
            false
        }
    }

    private fun tryConfigureNativePath(format: Format, outputChannels: IntArray?): Boolean {
        val outputFormat = try {
            if (platformTrackActive) releasePlatformTrack(clearUsbFormat = true)
            processor.reset()
            processor.setTrimFrameCount(format.encoderDelay, format.encoderPadding)
            processor.configure(AudioProcessor.AudioFormat(format))
        } catch (error: Exception) {
            disableNativePath("Native DSP configuration failed", error)
            return false
        } catch (error: LinkageError) {
            disableNativePath("Native DSP configuration linkage failed", error)
            return false
        }

        if (outputFormat == AudioProcessor.AudioFormat.NOT_SET ||
            outputFormat.sampleRate <= 0 ||
            outputFormat.channelCount !in 1..2 ||
            outputFormat.encoding != C.ENCODING_PCM_FLOAT
        ) {
            disableNativePath("Native DSP rejected decoded PCM", null)
            return false
        }

        val floatFormat = asFloatFormat(format, outputFormat)
        processedFormat = floatFormat
        outputChannelCount = outputFormat.channelCount
        directOutputEncoding = 0
        depthCopySource = null
        mixerIgnoresVolume = false
        try {
            processor.flush()
        } catch (error: Exception) {
            disableNativePath("Native DSP activation failed", error)
            return false
        } catch (error: LinkageError) {
            disableNativePath("Native DSP activation linkage failed", error)
            return false
        }

        if (!floatOutputDisabled &&
            enhancedDelegate.getFormatSupport(floatFormat) != AudioSink.SINK_FORMAT_UNSUPPORTED
        ) {
            try {
                enhancedDelegate.configure(floatFormat, 0, outputChannels)
                if (activeDelegate !== enhancedDelegate) safeFlush(fallbackDelegate)
                activeDelegate = enhancedDelegate
                androidDelegateActive = true
                processingActive = true
                configureUsbOutput(floatFormat, C.ENCODING_PCM_FLOAT, outputChannels)
                lastGainBuffer = null
                syncDelegateVolume()
                notifyPlatformEffectsRequired(false)
                if (playing) enhancedDelegate.play()
                return true
            } catch (error: Exception) {
                disableFloatOutput("Float32 AudioTrack configuration failed", error)
            } catch (error: LinkageError) {
                disableFloatOutput("Float32 AudioTrack configuration linkage failed", error)
            }
        }

        return try {
            // Float output is deliberately fed into a float-disabled sink.
            // Media3's ToInt16PcmAudioProcessor performs the final conversion,
            // while all native DSP remains 32-bit floating point.
            fallbackDelegate.configure(floatFormat, 0, outputChannels)
            if (activeDelegate !== fallbackDelegate) safeFlush(enhancedDelegate)
            activeDelegate = fallbackDelegate
            androidDelegateActive = true
            processingActive = true
            configureUsbOutput(floatFormat, C.ENCODING_PCM_16BIT, outputChannels)
            lastGainBuffer = null
            syncDelegateVolume()
            notifyPlatformEffectsRequired(false)
            if (playing) fallbackDelegate.play()
            Log.i(TAG, "Using native Float32 DSP with PCM16 AudioTrack compatibility output")
            true
        } catch (error: Exception) {
            disableNativePath("Processed PCM16 compatibility configuration failed", error)
            false
        } catch (error: LinkageError) {
            disableNativePath("Processed PCM16 compatibility linkage failed", error)
            false
        }
    }

    private fun configureFallback(
        format: Format,
        specifiedBufferSize: Int,
        outputChannels: IntArray?,
    ) {
        if (platformTrackActive) releasePlatformTrack(clearUsbFormat = true)
        processingActive = false
        directOutputEncoding = 0
        depthCopySource = null
        mixerIgnoresVolume = false
        clearPending()
        clearEndOfStream()
        downmixToStereo = false
        downmixCopySource = null
        downmixCopy = null
        directOutputEncoding = 0
        depthCopySource = null
        depthCopy = null
        lastMixerVerifyMs = 0L
        mixerIgnoresVolume = false
        if (rateFallbackTargetHz != 0) {
            rateFallbackTargetHz = 0
            runCatching { processor.setOutputSampleRateOverride(requestedOutputOverrideHz) }
        }
        processedFormat = null
        safeResetProcessor()
        val canFoldMultichannel = format.sampleMimeType == MimeTypes.AUDIO_RAW &&
            format.channelCount > 2 &&
            format.pcmEncoding in SUPPORTED_ENCODINGS
        if (canFoldMultichannel && format.channelCount > 8) {
            // Android AudioTrack supports at most 8 channels; fold to stereo before configuring.
            if (activateStereoDownmix(format)) return
        }
        try {
            fallbackDelegate.configure(format, specifiedBufferSize, outputChannels)
        } catch (error: Exception) {
            if (canFoldMultichannel && activateStereoDownmix(format)) return
            if (recoverUnsupportedSampleRate(error)) return
            throw error
        }
        if (activeDelegate !== fallbackDelegate) safeFlush(enhancedDelegate)
        activeDelegate = fallbackDelegate
        androidDelegateActive = true
        // Request the mixer format actually sent to AudioTrack (the source
        // encoding here), not a hardcoded PCM16 that can never match a
        // 24-bit direct stream on read-back.
        configureUsbOutput(format, format.pcmEncoding, outputChannels)
        lastGainBuffer = null
        syncDelegateVolume()
        notifyPlatformEffectsRequired(true)
        if (playing) fallbackDelegate.play()
    }

    private fun activateStereoDownmix(sourceFormat: Format): Boolean {
        if (sourceFormat.sampleMimeType != MimeTypes.AUDIO_RAW ||
            sourceFormat.sampleRate <= 0 ||
            sourceFormat.channelCount <= 2 ||
            sourceFormat.pcmEncoding !in SUPPORTED_ENCODINGS
        ) {
            return false
        }
        val stereoFormat = sourceFormat.buildUpon().setChannelCount(2).build()
        downmixToStereo = true
        downmixCopySource = null
        directEqBuffer = null
        eqCopySource = null
        lastGainBuffer = null
        directEq.configure(stereoFormat.sampleRate, 2, stereoFormat.pcmEncoding)
        if (!bitPerfectRequested && !nativePathDisabled && processor.isAvailable && canProcess(stereoFormat) &&
            tryConfigureNativePath(stereoFormat, null)
        ) {
            bitPerfectAtConfigure = false
            Log.w(TAG, "Folded ${sourceFormat.channelCount}ch PCM to stereo for native DSP")
            return true
        }
        return try {
            fallbackDelegate.flush()
            fallbackDelegate.configure(stereoFormat, 0, null)
            if (activeDelegate !== fallbackDelegate) safeFlush(enhancedDelegate)
            activeDelegate = fallbackDelegate
            androidDelegateActive = true
            processingActive = false
            processedFormat = null
            configureUsbOutput(stereoFormat, stereoFormat.pcmEncoding, null)
            syncDelegateVolume()
            notifyPlatformEffectsRequired(true)
            if (playing) fallbackDelegate.play()
            Log.w(TAG, "Folded ${sourceFormat.channelCount}ch PCM to stereo for AudioTrack compatibility")
            true
        } catch (error: Exception) {
            downmixToStereo = false
            Log.e(TAG, "Stereo downmix configuration failed", error)
            false
        }
    }

    override fun play() {
        playing = true
        dsdFocusPauseRequested = false
        // The clock stood still during the pause: measure the stall from now.
        internalStall.reset()
        if (usbExclusive) {
            exclusiveUsb?.setPaused(false)
            return
        }
        // Resume an already-active Internal Direct output first: maybeAdoptExclusiveUsb()
        // intentionally defers taking over from a running Internal Direct track until the
        // next configure(), so pausing/resuming after toggling USB Exclusive on must still
        // resume Internal Direct instead of returning early.
        if (internalActive) {
            if (internalDirect?.play() == true) return
            Log.w(TAG, "Internal direct start failed; falling back to the mixer path")
            internalStartFailed = true
            leaveInternalDirect(configureAndroid = hasConfigured && configuredFormat != null)
        }
        if (platformTrackActive) {
            playPlatformTrack()
            return
        }
        // When USB Exclusive is wanted (e.g. resuming after a pause-release), do NOT
        // start an Android AudioTrack on the USB ALSA HAL before USB Exclusive is
        // re-claimed: detaching snd-usb-audio while AudioTrack is starting/releasing
        // deadlocks the kernel USB audio driver on Qualcomm/Android devices.
        if (exclusiveWanted && !exclusiveStartFailed) {
            if (hasConfigured) {
                maybeAdoptExclusiveUsb()
                if (usbExclusive) {
                    exclusiveUsb?.setPaused(false)
                    return
                }
            } else {
                // configure() / handleBuffer() will adopt Exclusive USB next.
                return
            }
        }
        // If Android reconfiguration was deferred while paused (e.g. USB Exclusive was
        // toggled off while paused, or exclusive re-open just failed above), wait until
        // teardown finishes before opening AudioTrack.
        if (pendingAndroidReconfigure) {
            if (exclusiveUsb?.isAwaitingTeardown(2_500L) == true) return
            maybeReconfigureAndroidOutput()
            return
        }
        if (!androidDelegateActive && hasConfigured && configuredFormat != null) {
            // Exclusive open was skipped (e.g. canOpen() == false) without an active
            // Android delegate; configure Android now if teardown is complete.
            if (exclusiveUsb?.isAwaitingTeardown(2_500L) == true) {
                pendingAndroidReconfigure = true
                return
            }
            reconfigureAndroidOutput()
            return
        }
        if (!processingActive) {
            activeDelegate.play()
            return
        }
        try {
            activeDelegate.play()
        } catch (error: Exception) {
            if (!recoverProcessingPath("Processed output play failed", error)) throw error
            activeDelegate.play()
        } catch (error: LinkageError) {
            if (!recoverProcessingPath("Processed output play linkage failed", error)) throw error
            activeDelegate.play()
        }
    }

    override fun handleDiscontinuity() {
        if (usbExclusive) {
            exclusiveUsb?.handleDiscontinuity()
            return
        }
        if (internalActive) {
            // Segment boundary, not a seek: the exclusive clock keeps running.
            return
        }
        if (platformTrackActive) {
            return
        }
        try {
            activeDelegate.handleDiscontinuity()
        } catch (error: Exception) {
            if (!recoverProcessingPath("Processed discontinuity handling failed", error)) throw error
            activeDelegate.handleDiscontinuity()
        } catch (error: LinkageError) {
            if (!recoverProcessingPath("Processed discontinuity linkage failed", error)) throw error
            activeDelegate.handleDiscontinuity()
        }
    }

    /**
     * Drops the next [durationUs] of decoded PCM, so a muted deck jumps ahead
     * by exactly that much. A speed change goes through the system
     * time-stretcher, which landed up to 30 ms off. Zero cancels.
     */
    fun skipAhead(durationUs: Long) = pendingSkipUs.set(durationUs.coerceAtLeast(0L))

    /** Trims the front of a fresh [buffer] by the pending skip; returns the time dropped. */
    private fun dropPendingSkip(buffer: ByteBuffer): Long {
        val skipUs = pendingSkipUs.get()
        val format = configuredFormat
        if (skipUs <= 0L || format == null || format.sampleMimeType != MimeTypes.AUDIO_RAW || format.sampleRate <= 0) {
            return 0L
        }
        val frameBytes = androidx.media3.common.util.Util.getPcmFrameSize(format.pcmEncoding, format.channelCount)
        val wanted = skipUs * format.sampleRate / MICROS_PER_SECOND
        val frames = minOf(wanted, (buffer.remaining() / frameBytes).toLong()).toInt()
        val droppedUs = frames * MICROS_PER_SECOND / format.sampleRate
        pendingSkipUs.set(if (frames.toLong() == wanted) 0L else skipUs - droppedUs)
        if (frames <= 0) return 0L
        buffer.position(buffer.position() + frames * frameBytes)
        // Lets the output re-anchor its clock, so the position reports the jump.
        handleDiscontinuity()
        return droppedUs
    }

    override fun handleBuffer(
        buffer: ByteBuffer,
        bufferPresentationTimeUs: Long,
        encodedAccessUnitCount: Int,
    ): Boolean {
        lastInputAtMs = SystemClock.elapsedRealtime()
        playbackLooper = Looper.myLooper()
        maybeAdoptExclusiveUsb()
        // A queue can enter DoP after CAN_DUCK; its carrier must never play or be PCM-scaled.
        if (usbExclusive && exclusiveUsb?.isDsdActive() == true && focusGain < 1f) {
            if (!dsdFocusPauseRequested) {
                dsdFocusPauseRequested = true
                onDsdFocusBlocked?.invoke()
            }
            return false
        }
        dsdFocusPauseRequested = false
        // Never open InternalDirect or Android AudioTrack while USB Exclusive is still
        // tearing down (draining ISO URBs / re-attaching snd-usb-audio) or while the
        // player is paused after leaving USB Exclusive. Opening an AudioTrack on the USB
        // HAL while paused or mid-teardown races with USBDEVFS_CONNECT / DISCONNECT.
        if (!usbExclusive && !internalActive) {
            if (exclusiveUsb?.isAwaitingTeardown(2_500L) == true) {
                return false
            }
            if (pendingAndroidReconfigure && !playing) {
                return false
            }
        }
        if (pendingPlatformReconfigure && !maybeCompletePendingPlatformReconfigure()) {
            return false
        }
        maybeAdoptInternalDirect()
        maybeReconfigureAndroidOutput()
        var presentationTimeUs = bufferPresentationTimeUs
        if (skipCheckedBuffer !== buffer) {
            skipCheckedBuffer = buffer
            presentationTimeUs += dropPendingSkip(buffer)
            if (!buffer.hasRemaining()) {
                skipCheckedBuffer = null
                return true
            }
        }
        if (hapticsBuffer !== buffer) {
            hapticsBuffer = buffer
            rhythmAnalyzer.isAnalysisActive = com.lastwave.app.playback.rhythm.FluidRhythmEngine.let {
                it.isEnabled && it.liveSink === this
            }
            // Read-only (works on a duplicate) and before the EQ so it sees the source signal.
            for (analyzer in arrayOf(hapticsAnalyzer, rhythmAnalyzer)) {
                runCatching {
                    analyzer?.analyze(
                        buffer = buffer,
                        format = configuredFormat,
                        presentationTimeUs = presentationTimeUs,
                        positionUs = { getCurrentPositionUs(false) },
                        playbackSpeed = { getPlaybackParameters().speed },
                        bufferDepthUs = { getAudioTrackBufferSizeUs() },
                    )
                }
            }
        }
        // A copy in flight stays the routed buffer until consumed, even if the
        // route or the EQ changes meanwhile: the delegate requires the same
        // object on every retry.
        var activeRouted = prepareRoutedBuffer(buffer)
        var consumed = false
        var rateRetries = 0
        while (true) {
            try {
                consumed = handleRoutedBuffer(activeRouted, presentationTimeUs, encodedAccessUnitCount)
                break
            } catch (error: Exception) {
                val fmt = configuredFormat
                if (fmt != null && !downmixToStereo && activateStereoDownmix(fmt)) {
                    activeRouted = prepareRoutedBuffer(buffer)
                } else if (!processingActive && activeDelegate === enhancedDelegate && switchDirectEnhancedToPcm16(error)) {
                    activeRouted = prepareRoutedBuffer(buffer)
                } else if (fmt != null && rateRetries++ < 2 && recoverUnsupportedSampleRate(error)) {
                    activeRouted = prepareRoutedBuffer(buffer)
                } else {
                    throw error
                }
            } catch (error: LinkageError) {
                if (!processingActive && activeDelegate === enhancedDelegate && switchDirectEnhancedToPcm16(error)) {
                    activeRouted = prepareRoutedBuffer(buffer)
                } else {
                    throw error
                }
            }
        }
        mirrorConsumedPosition(buffer, activeRouted)
        // Decoder buffers are recycled objects: once consumed, the next
        // payload in the same object must be equalised again.
        if (consumed) {
            directEqBuffer = null
            eqCopySource = null
            downmixCopySource = null
            depthCopySource = null
            lastGainBuffer = null
            platformGainSource = null
            hapticsBuffer = null
            skipCheckedBuffer = null
        }
        return consumed
    }

    private fun prepareRoutedBuffer(buffer: ByteBuffer): ByteBuffer {
        val working = if (downmixToStereo) prepareStereoDownmixBuffer(buffer) else buffer
        val eqReady = when {
            eqCopySource === working -> eqCopy ?: working
            !isDirectEqRoute() -> working
            working.isReadOnly -> if (com.lastwave.app.playback.eq.ParametricEqNative.isEngaged()) {
                copyForEq(working).also {
                    directEq.process(it)
                    eqCopySource = working
                }
            } else {
                working
            }
            else -> {
                if (directEqBuffer !== working) {
                    directEq.process(working)
                    directEqBuffer = working
                }
                working
            }
        }
        val srcEncoding = configuredFormat?.pcmEncoding ?: 0
        val dstEncoding = directOutputEncoding
        if (processingActive || dstEncoding == 0 || dstEncoding == srcEncoding || srcEncoding == 0) {
            return eqReady
        }
        return prepareDirectDepthBuffer(eqReady, srcEncoding, dstEncoding)
    }

    private fun mirrorConsumedPosition(source: ByteBuffer, routed: ByteBuffer) {
        if (routed === source) return
        // A mid-call fallback clears depthCopySource; keep source position untouched so Media3 retries cleanly.
        if (routed === depthCopy && depthCopySource == null) return
        val fmt = configuredFormat
        val dstEncoding = if (directOutputEncoding != 0 && !processingActive) directOutputEncoding else (fmt?.pcmEncoding ?: 0)
        val channelsChanged = downmixToStereo && fmt != null && fmt.channelCount > 2
        val encodingChanged = fmt != null && dstEncoding != 0 && dstEncoding != fmt.pcmEncoding
        if (fmt != null && (channelsChanged || encodingChanged)) {
            val srcSampleBytes = pcmSampleBytes(fmt.pcmEncoding)
            val dstSampleBytes = pcmSampleBytes(dstEncoding)
            val dstChannels = if (channelsChanged) 2 else fmt.channelCount
            if (srcSampleBytes > 0 && dstSampleBytes > 0 && fmt.channelCount > 0) {
                val remainingFrames = routed.remaining() / (dstChannels * dstSampleBytes)
                val targetPos = (source.limit() - remainingFrames * fmt.channelCount * srcSampleBytes)
                    .coerceIn(source.position(), source.limit())
                source.position(targetPos)
                return
            }
        }
        source.position((source.limit() - routed.remaining()).coerceIn(source.position(), source.limit()))
    }

    private fun prepareStereoDownmixBuffer(source: ByteBuffer): ByteBuffer {
        if (downmixCopySource === source) {
            return downmixCopy ?: source
        }
        val fmt = configuredFormat ?: return source
        val sampleBytes = pcmSampleBytes(fmt.pcmEncoding)
        val channels = fmt.channelCount
        if (sampleBytes <= 0 || channels <= 2) return source
        val inFrameBytes = channels * sampleBytes
        val frameCount = source.remaining() / inFrameBytes
        val outBytes = frameCount * 2 * sampleBytes
        val target = downmixCopy?.takeIf { it.capacity() >= outBytes }
            ?: ByteBuffer.allocateDirect(outBytes).order(ByteOrder.LITTLE_ENDIAN).also { downmixCopy = it }
        target.clear()
        target.order(ByteOrder.LITTLE_ENDIAN)
        val src = source.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        downmixFramesToStereo(src, target, frameCount, channels, fmt.pcmEncoding, sampleBytes)
        target.flip()
        downmixCopySource = source
        return target
    }

    private fun copyForEq(source: ByteBuffer): ByteBuffer {
        val needed = source.remaining()
        val target = eqCopy?.takeIf { it.capacity() >= needed }
            ?: ByteBuffer.allocateDirect(needed).also { eqCopy = it }
        target.clear()
        target.order(source.order())
        target.put(source.duplicate())
        target.flip()
        return target
    }

    /** True when this buffer bypasses the native DSP (where the EQ otherwise runs). */
    private fun isDirectEqRoute(): Boolean = when {
        usbExclusive -> !isExclusiveConverting()
        internalActive -> internalDirect?.requiresResampling() != true
        platformTrackActive -> true
        else -> !processingActive
    }

    private fun handleRoutedBuffer(
        buffer: ByteBuffer,
        presentationTimeUs: Long,
        encodedAccessUnitCount: Int,
    ): Boolean {
        if (usbExclusive) {
            if (exclusiveUsb?.isPaused() == true) {
                return false
            }
            if (isExclusiveConverting()) {
                return handleExclusiveConvertedBuffer(buffer, presentationTimeUs)
            }
            val fmt = configuredFormat
            lastGainBuffer = null
            val ok = exclusiveUsb?.write(
                buffer,
                presentationTimeUs,
                isFloatBuffer = fmt?.pcmEncoding == C.ENCODING_PCM_FLOAT,
            ) == true
            if (ok) {
                exclusiveEnded = false
                return true
            }
            // Queue full: the DAC is still running. Return false so ExoPlayer
            // retries and keeps loading the network. Tearing the session down
            // here is what left the bar moving with the pause control spinning.
            if (exclusiveUsb?.isStreamAlive() == true) {
                return false
            }
            // A seek discards in-flight URBs. The first write after that can
            // fail once; tearing the USB session down here is what left the
            // DAC silent while the seek bar kept moving.
            if (exclusiveUsb?.restartIfStopped() == true) {
                return false
            }
            exclusiveStartFailed = true
            leaveExclusiveUsb(configureAndroid = true)
        }
        if (internalActive) {
            if (handleInternalDirectBuffer(buffer, presentationTimeUs)) {
                internalStall.reset()
                return true
            }
            val output = internalDirect
            if (!playing || output == null) {
                internalStall.reset()
            } else if (internalActive &&
                internalStall.stalled(output.getCurrentPositionUs(), android.os.SystemClock.elapsedRealtime())
            ) {
                Log.w(TAG, "Internal direct output stopped consuming; back to the mixer path")
                internalStall.reset()
                internalStartFailed = true
                leaveInternalDirect(configureAndroid = true)
            }
            // Ring full: the endpoint is still playing, Media3 retries later.
            if (internalActive) return false
            // The stream died (route change): the rest of this buffer goes
            // to the Android path that leaveInternalDirect() just configured.
        }
        if (platformTrackActive) {
            return handlePlatformBitPerfectBuffer(buffer, presentationTimeUs)
        }
        if (!processingActive) {
            return handleDirectPassthrough(buffer, presentationTimeUs, encodedAccessUnitCount)
        }
        try {
            return handleProcessedBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
        } catch (error: Exception) {
            if (!recoverProcessingPath("Native/processed buffer failed", error)) throw error
        } catch (error: LinkageError) {
            if (!recoverProcessingPath("Native/processed buffer linkage failed", error)) throw error
        }
        if (!processingActive) {
            return fallbackDelegate.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
        }
        return try {
            handleProcessedBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
        } catch (error: Exception) {
            if (recoverUnsupportedSampleRate(error)) {
                return handleProcessedBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
            }
            if (!switchToPlatformFallback("Processed PCM16 retry failed", error)) throw error
            fallbackDelegate.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
        } catch (error: LinkageError) {
            if (!switchToPlatformFallback("Processed PCM16 retry linkage failed", error)) throw error
            fallbackDelegate.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
        }
    }

    /**
     * Bit-perfect direct path with workable volume. At unity gain the buffer
     * passes untouched (bit-exact). Below unity — app volume, ducking, fades —
     * samples are scaled in software first, because a granted BIT_PERFECT
     * mixer bypass ignores AudioTrack volume: without this the volume keys
     * would go dead the moment raw output engages. Any scaling is observed
     * via [currentVolume], so the signal-path verdict honestly fails while
     * attenuated and passes again at unity.
     */
    private fun handleDirectPassthrough(
        buffer: ByteBuffer,
        presentationTimeUs: Long,
        encodedAccessUnitCount: Int,
    ): Boolean {
        val fmt = configuredFormat
        if (bitPerfectRequested && bitPerfectAtConfigure && mixerIgnoresVolume) {
            val nowMs = SystemClock.elapsedRealtime()
            if (nowMs - lastMixerVerifyMs >= MIXER_VERIFY_INTERVAL_MS) {
                lastMixerVerifyMs = nowMs
                if (usbOutput?.verifyActive() == false) {
                    mixerIgnoresVolume = false
                    bitPerfectAtConfigure = false
                    syncDelegateVolume()
                    onPlatformBitPerfectLost?.invoke()
                }
            }
        }
        val usbBitPerfect = bitPerfectRequested && bitPerfectAtConfigure && mixerIgnoresVolume
        val gain = if (usbBitPerfect) (usbOutput?.softwareGain(requestedVolume) ?: requestedVolume) * focusGain else lastVolume
        val effectiveEncoding = if (directOutputEncoding != 0 && !processingActive) {
            directOutputEncoding
        } else {
            fmt?.pcmEncoding ?: 0
        }
        val fromGain = lastDirectGain
        val needsGain = usbBitPerfect && hasConfigured && buffer.hasRemaining() &&
            gain >= 0f && (gain < 1f - 1e-6f || fromGain < 1f - 1e-6f)
        if (needsGain && lastGainBuffer !== buffer && fmt?.sampleMimeType == MimeTypes.AUDIO_RAW) {
            scaleDirectPcmWithRamp(
                buffer = buffer,
                startPos = buffer.position(),
                endPos = buffer.limit(),
                media3Encoding = effectiveEncoding,
                channels = fmt.channelCount.coerceAtLeast(1),
                fromGain = fromGain,
                toGain = gain,
            )
            lastDirectGain = gain
            lastGainBuffer = buffer
        } else if (!needsGain && lastGainBuffer !== buffer) {
            lastDirectGain = 1f
        }
        return activeDelegate.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
    }

    private fun switchDirectEnhancedToPcm16(error: Throwable): Boolean {
        val format = effectiveFallbackFormat() ?: return false
        disableFloatOutput("Direct Float32 AudioTrack failed", error)
        safeFlush(enhancedDelegate)
        directOutputEncoding = 0
        depthCopySource = null
        lastGainBuffer = null
        lastDirectGain = 1f
        return try {
            fallbackDelegate.flush()
            fallbackDelegate.configure(format, 0, if (downmixToStereo) null else configuredOutputChannels)
            activeDelegate = fallbackDelegate
            androidDelegateActive = true
            bitPerfectAtConfigure = false
            configureUsbOutput(format, format.pcmEncoding, if (downmixToStereo) null else configuredOutputChannels)
            val usbConfigured = usbOutput?.isConfigured() == true &&
                media3EncodingFor(usbOutput.activeAndroidEncoding) == format.pcmEncoding
            if (!usbConfigured && usbOutput?.isConfigured() == true) {
                usbOutput.setFormat(null)
            }
            mixerIgnoresVolume = usbConfigured
            syncDelegateVolume()
            notifyPlatformEffectsRequired(true)
            if (playing) fallbackDelegate.play()
            true
        } catch (fallbackError: Exception) {
            Log.e(TAG, "Direct PCM16 fallback configuration failed", fallbackError)
            PlaybackDiagnostics.event("AudioSink", "Direct PCM16 fallback failed: ${fallbackError.javaClass.simpleName}: ${fallbackError.message}")
            false
        } catch (fallbackError: LinkageError) {
            Log.e(TAG, "Direct PCM16 fallback linkage failed", fallbackError)
            false
        }
    }

    private fun scaleDirectPcmWithRamp(
        buffer: ByteBuffer,
        startPos: Int,
        endPos: Int,
        media3Encoding: Int,
        channels: Int,
        fromGain: Float,
        toGain: Float,
    ) {
        if (kotlin.math.abs(toGain - fromGain) < 1e-4f) {
            if (toGain < 1f - 1e-6f) {
                scalePcmInPlace(buffer, startPos, endPos, media3Encoding, toGain)
            }
            return
        }
        val sampleBytes = pcmSampleBytes(media3Encoding)
        val frameBytes = sampleBytes * channels.coerceAtLeast(1)
        if (frameBytes <= 0 || endPos - startPos < frameBytes) {
            if (toGain < 1f - 1e-6f) {
                scalePcmInPlace(buffer, startPos, endPos, media3Encoding, toGain)
            }
            return
        }
        val totalFrames = (endPos - startPos) / frameBytes
        val rampFrames = minOf(totalFrames, DIRECT_RAMP_FRAMES)
        var frame = 0
        while (frame < rampFrames) {
            val n = minOf(DIRECT_RAMP_BLOCK_FRAMES, rampFrames - frame)
            val g = fromGain + (toGain - fromGain) * ((frame + n / 2f) / rampFrames)
            if (g < 1f - 1e-6f) {
                val sliceStart = startPos + frame * frameBytes
                val sliceEnd = sliceStart + n * frameBytes
                scalePcmInPlace(buffer, sliceStart, sliceEnd, media3Encoding, g)
            }
            frame += n
        }
        val rampEndByte = startPos + rampFrames * frameBytes
        if (rampEndByte < endPos && toGain < 1f - 1e-6f) {
            scalePcmInPlace(buffer, rampEndByte, endPos, media3Encoding, toGain)
        }
    }

    private fun scalePcmInPlace(
        buffer: ByteBuffer,
        startPos: Int,
        endPos: Int,
        media3Encoding: Int,
        gain: Float,
    ) {
        if (buffer.isReadOnly) return
        val originalOrder = buffer.order()
        try {
            buffer.order(ByteOrder.LITTLE_ENDIAN)
            if (gain <= 0f) {
                var pos = startPos
                while (pos < endPos) {
                    buffer.put(pos, 0.toByte())
                    pos++
                }
                return
            }

            when (media3Encoding) {
                C.ENCODING_PCM_16BIT -> {
                    var pos = startPos
                    while (pos + 1 < endPos) {
                        val scaled = kotlin.math.round(
                            buffer.getShort(pos) * gain.toDouble() + directGainDither.nextLsb(),
                        ).toInt()
                        buffer.putShort(pos, scaled.coerceIn(-32768, 32767).toShort())
                        pos += 2
                    }
                }
                C.ENCODING_PCM_24BIT -> {
                    var pos = startPos
                    while (pos + 2 < endPos) {
                        val b1 = buffer.get(pos).toInt() and 0xFF
                        val b2 = buffer.get(pos + 1).toInt() and 0xFF
                        val b3 = buffer.get(pos + 2).toInt()
                        val sample = (b1 or (b2 shl 8) or (b3 shl 16))
                        val scaled = kotlin.math.round(
                            sample * gain.toDouble() + directGainDither.nextLsb(),
                        ).toLong().coerceIn(-8388608L, 8388607L).toInt()
                        buffer.put(pos, scaled.toByte())
                        buffer.put(pos + 1, (scaled shr 8).toByte())
                        buffer.put(pos + 2, (scaled shr 16).toByte())
                        pos += 3
                    }
                }
                C.ENCODING_PCM_32BIT -> {
                    var pos = startPos
                    while (pos + 3 < endPos) {
                        val sample = buffer.getInt(pos)
                        val scaled = kotlin.math.round(
                            sample * gain.toDouble() + directGainDither.nextLsb(),
                        ).toLong().coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong())
                        buffer.putInt(pos, scaled.toInt())
                        pos += 4
                    }
                }
                C.ENCODING_PCM_FLOAT -> {
                    var pos = startPos
                    while (pos + 3 < endPos) {
                        buffer.putFloat(pos, (buffer.getFloat(pos) * gain).coerceIn(-1f, 1f))
                        pos += 4
                    }
                }
                else -> Unit
            }
        } finally {
            buffer.order(originalOrder)
        }
    }

    private fun handleProcessedBuffer(
        buffer: ByteBuffer,
        presentationTimeUs: Long,
        encodedAccessUnitCount: Int,
    ): Boolean {
        if (pendingOutput == null) {
            if (!buffer.hasRemaining()) return true
            processor.queueInput(buffer.duplicate())
            pendingInputLimit = buffer.limit()
            val output = processor.getOutput()
            applyLoudness(output, presentationTimeUs)
            pendingOutput = output
            pendingPresentationTimeUs = presentationTimeUs
            pendingAccessUnitCount = encodedAccessUnitCount
            pendingOutputFrameCount = output.remaining() /
                (Float.SIZE_BYTES * outputChannelCount)
        }

        val output = pendingOutput ?: return true
        if (output.hasRemaining()) {
            activeDelegate.handleBuffer(output, pendingPresentationTimeUs, pendingAccessUnitCount)
        }
        if (output.hasRemaining()) return false

        nextOutputPresentationTimeUs = pendingPresentationTimeUs +
            pendingOutputFrameCount * MICROS_PER_SECOND / processor.nativeOutputSampleRate
        if (buffer.position() < pendingInputLimit) {
            buffer.position(pendingInputLimit)
        }
        clearPending()
        return true
    }

    private fun applyLoudness(output: ByteBuffer, presentationTimeUs: Long) {
        // Bit-Perfect promises an untouched signal even on its compat path.
        if (bitPerfectRequested) return
        loudness?.process(output, outputChannelCount, processor.nativeOutputSampleRate)
        val mediaUs = presentationTimeUs - streamOffsetUs
        // Before the EQ: a deck coming in with its bass cut still shows its kicks.
        autoMixTaps.kicks.process(output, outputChannelCount, processor.nativeOutputSampleRate, mediaUs)
        autoMixTaps.eq.process(output, outputChannelCount, processor.nativeOutputSampleRate, mediaUs)
        autoMixTaps.level.process(output, outputChannelCount, processor.nativeOutputSampleRate)
        spatial.process(output, outputChannelCount, processor.nativeOutputSampleRate)
    }

    override fun playToEndOfStream() {
        if (usbExclusive) {
            if (exclusiveConvertSourceHz > 0) drainExclusiveConverterTail()
            exclusiveUsb?.drainEndOfStream()
            exclusiveEnded = true
            return
        }
        if (internalActive) {
            if (exclusiveConvertSourceHz > 0) drainInternalConverterTail()
            internalEnded = true
            return
        }
        if (platformTrackActive) {
            platformTrackEnded = true
            return
        }
        if (!processingActive) {
            activeDelegate.playToEndOfStream()
            return
        }
        try {
            if (!endOfStreamQueued) {
                processor.queueEndOfStream()
                endOfStreamOutput = processor.getOutput().also { applyLoudness(it, nextOutputPresentationTimeUs) }
                endOfStreamQueued = true
            }
            val tail = endOfStreamOutput
            if (tail?.hasRemaining() == true) {
                activeDelegate.handleBuffer(tail, nextOutputPresentationTimeUs, 1)
                if (tail.hasRemaining()) return
            }
            activeDelegate.playToEndOfStream()
        } catch (error: Exception) {
            if (!recoverProcessingPath("Processed end-of-stream failed", error)) throw error
            activeDelegate.playToEndOfStream()
        } catch (error: LinkageError) {
            if (!recoverProcessingPath("Processed end-of-stream linkage failed", error)) throw error
            activeDelegate.playToEndOfStream()
        }
    }

    override fun isEnded(): Boolean =
        if (usbExclusive) {
            exclusiveEnded && pendingUsbFloat?.hasRemaining() != true &&
                exclusiveUsb?.hasQueuedAudio() != true
        } else if (internalActive) {
            internalEnded && pendingInternalFloat?.hasRemaining() != true &&
                internalDirect?.hasPendingData() != true
        } else if (platformTrackActive) {
            platformTrackEnded && !hasPlatformTrackPendingData()
        } else {
            activeDelegate.isEnded() &&
                pendingOutput?.hasRemaining() != true &&
                endOfStreamOutput?.hasRemaining() != true
        }

    override fun hasPendingData(): Boolean =
        if (usbExclusive) {
            exclusiveUsb?.hasQueuedAudio() == true ||
                pendingUsbFloat?.hasRemaining() == true ||
                (!exclusiveEnded && exclusiveUsb?.hasPendingData() == true)
        } else if (internalActive) {
            pendingInternalFloat?.hasRemaining() == true || internalDirect?.hasPendingData() == true
        } else if (platformTrackActive) {
            hasPlatformTrackPendingData()
        } else {
            pendingOutput?.hasRemaining() == true ||
                endOfStreamOutput?.hasRemaining() == true ||
                activeDelegate.hasPendingData()
        }

    override fun setPlaybackParameters(playbackParameters: PlaybackParameters) {
        enhancedDelegate.setPlaybackParameters(playbackParameters)
        fallbackDelegate.setPlaybackParameters(playbackParameters)
    }

    override fun getPlaybackParameters(): PlaybackParameters =
        activeDelegate.getPlaybackParameters()

    override fun setSkipSilenceEnabled(skipSilenceEnabled: Boolean) {
        // Silence-skipping deletes samples — invisible to the signal-path
        // verdict, so it must be enforced here rather than merely observed.
        val effective = if (bitPerfectRequested && skipSilenceEnabled) {
            Log.w(TAG, "BIT-PERFECT: skip-silence ignored (would remove samples)")
            false
        } else {
            skipSilenceEnabled
        }
        enhancedDelegate.setSkipSilenceEnabled(effective)
        fallbackDelegate.setSkipSilenceEnabled(effective)
    }

    override fun getSkipSilenceEnabled(): Boolean =
        activeDelegate.getSkipSilenceEnabled()

    override fun setAudioAttributes(audioAttributes: AudioAttributes) {
        val platformAttrs = audioAttributes.audioAttributesV21.audioAttributes
        platformAudioAttributes = platformAttrs
        usbOutput?.setAttributes(platformAttrs)
        enhancedDelegate.setAudioAttributes(audioAttributes)
        fallbackDelegate.setAudioAttributes(audioAttributes)
    }

    override fun getAudioAttributes(): AudioAttributes? =
        activeDelegate.getAudioAttributes()

    override fun setAudioSessionId(audioSessionId: Int) {
        enhancedDelegate.setAudioSessionId(audioSessionId)
        fallbackDelegate.setAudioSessionId(audioSessionId)
    }

    override fun setAuxEffectInfo(auxEffectInfo: AuxEffectInfo) {
        // Aux sends (reverb etc.) recolor PCM and are invisible to the
        // verdict — never attach them while Bit-Perfect is requested. The app
        // never sets an aux effect, so dropping the call keeps the chain none.
        if (bitPerfectRequested) return
        enhancedDelegate.setAuxEffectInfo(auxEffectInfo)
        fallbackDelegate.setAuxEffectInfo(auxEffectInfo)
    }

    override fun setPreferredDevice(audioDeviceInfo: AudioDeviceInfo?) {
        preferredPlatformDevice = audioDeviceInfo
        usbOutput?.setDevice(audioDeviceInfo)
        enhancedDelegate.setPreferredDevice(audioDeviceInfo)
        fallbackDelegate.setPreferredDevice(audioDeviceInfo)
    }

    /** Supported rates advertised by the routed USB DAC (`AudioDeviceInfo.sampleRates`). */
    fun setPreferredDeviceSupportedRates(rates: List<Int>) {
        preferredDeviceSupportedRates = rates.filter { it > 0 }.distinct()
    }

    /**
     * USB-DAC mode: request the track's native rate so the sink opens its
     * AudioTrack without app-side resampling. Null restores default
     * behavior. Takes effect when the sink next configures (next track).
     */
    fun setOutputSampleRateOverride(sampleRateHz: Int?) {
        requestedOutputOverrideHz = sampleRateHz
        runCatching { processor.setOutputSampleRateOverride(sampleRateHz) }
    }

    /**
     * Same-family fallback target the exclusive stream should open at when
     * the DAC lacks the source rate (null = native). Takes effect on the
     * next exclusive configure; cleared automatically when routing pushes
     * null (DAC removed, exclusive off, or rate natively supported).
     */
    fun setExclusiveFallbackRateHz(sampleRateHz: Int?, forSourceHz: Int? = null) {
        exclusiveFallbackRateHz = sampleRateHz?.takeIf { it > 0 }
        exclusiveFallbackSourceRateHz = forSourceHz?.takeIf { it > 0 }
    }

    /** Actual rate the sink configured, 0 when unresolved. */
    fun currentOutputSampleRateHz(): Int =
        if (usbExclusive) {
            exclusiveUsb?.currentRateHz() ?: 0
        } else if (internalActive) {
            internalDirect?.deviceRateHz() ?: 0
        } else if (platformTrackActive) {
            platformTrackRateHz()
        } else if (processingActive) {
            processedFormat?.sampleRate ?: 0
        } else {
            configuredFormat?.sampleRate ?: 0
        }

    fun syncExclusiveUsb(wanted: Boolean) {
        val wasWanted = exclusiveWanted
        exclusiveWanted = wanted
        if (wanted && !wasWanted) {
            exclusiveStartFailed = false
        } else if (!wanted && usbExclusive) {
            leaveExclusiveUsb(configureAndroid = hasConfigured && configuredFormat != null)
        }
    }

    fun notifyExclusiveUsbMayStart() {
        exclusiveWanted = true
        exclusiveStartFailed = false
    }

    fun setBitPerfectRequested(enabled: Boolean) {
        if (bitPerfectRequested == enabled) return
        bitPerfectRequested = enabled
        usbOutput?.setEnabled(enabled)
        if (enabled) {
            // Push the verdict-invisible modifiers to their neutral state
            // immediately: a mid-track toggle must not leave a previously
            // enabled skip/aux attached until the next configure. (Aux sends
            // are additionally dropped in setAuxEffectInfo while requested.)
            setSkipSilenceEnabled(false)
        }
        Log.i(TAG, "BIT-PERFECT requested=$enabled (takes effect on next configure)")
    }

    fun isPlatformBitPerfectConfigured(): Boolean =
        !usbExclusive && !internalActive && hasConfigured && bitPerfectAtConfigure &&
            mixerIgnoresVolume && !processingActive && usbOutput?.isConfigured() == true

    /** True when the playing AudioTrack reports routing directly to the USB DAC holding BIT_PERFECT attributes. */
    fun isPlatformBitPerfectRouted(): Boolean {
        if (!platformTrackActive || !isPlatformBitPerfectConfigured()) return false
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return false
        val track = platformTrack ?: return false
        return track.isAlive() && usbOutput?.isActualRouteMatched(track.routedDeviceId()) == true
    }

    /** True when converting source PCM into the granted BIT_PERFECT container preserves every sample bit. */
    fun isPlatformFormatLossless(): Boolean {
        if (!isPlatformBitPerfectConfigured()) return false
        val srcEncoding = configuredFormat?.pcmEncoding ?: 0
        val dstEncoding = if (directOutputEncoding != 0) directOutputEncoding else srcEncoding
        return isDirectDepthLossless(srcEncoding, dstEncoding)
    }

    /** Container bit depth granted by Android 14+ BIT_PERFECT mixer attributes (0 when inactive). */
    fun platformBitPerfectBits(): Int {
        if (!isPlatformBitPerfectConfigured()) return 0
        val encoding = usbOutput?.activeAndroidEncoding ?: 0
        if (encoding == 0) return 0
        val enc24 = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) AudioFormat.ENCODING_PCM_24BIT_PACKED else 0
        val enc32 = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) AudioFormat.ENCODING_PCM_32BIT else 0
        return when (encoding) {
            AudioFormat.ENCODING_PCM_16BIT -> 16
            enc24 -> 24
            enc32, AudioFormat.ENCODING_PCM_FLOAT -> 32
            else -> 0
        }
    }

    fun setUsbVolumeMode(forceSoftware: Boolean, fixed: Boolean) {
        usbOutput?.setForceSoftwareVolume(forceSoftware)
        usbOutput?.setFixedBitPerfectVolume(fixed)
    }

    fun syncPlatformListeningGain() {
        usbOutput?.syncListeningGain()
    }

    fun usesPlatformHardwareVolume(): Boolean = usbOutput?.usesHardwareVolume() == true

    fun isPlatformFixedVolume(): Boolean =
        usbOutput?.isConfigured() == true && usbOutput.isFixedBitPerfectVolume()

    fun platformBitPerfectUnsupportedReason(): String? =
        if (!usbExclusive && bitPerfectRequested && usbOutput?.isConfigured() != true) {
            usbOutput?.lastUnsupportedReason
        } else {
            null
        }

    /**
     * True only when the ACTIVE AudioTrack configuration is the untouched
     * direct path — requested AND configured direct AND still direct (no
     * runtime recovery rerouted through conversion since).
     */
    fun isBitPerfectBypassActive(): Boolean =
        usbExclusive || internalActive ||
            (bitPerfectRequested && hasConfigured && bitPerfectAtConfigure && !processingActive)

    fun isExclusiveUsbActive(): Boolean = usbExclusive

    fun isInternalDirectActive(): Boolean = internalActive

    /**
     * The audio route changed (Bluetooth, jack…): a previous refusal or a lost
     * stream may not apply to the new output, so allow one fresh attempt at
     * the next buffer boundary.
     */
    fun retryInternalDirect() {
        internalStartFailed = false
    }

    /** MusicPlayer pushes "toggle on + route eligible + Bit-Perfect on" here. */
    fun syncInternalDirect(wanted: Boolean) {
        val wasWanted = internalWanted
        internalWanted = wanted
        if (wanted && !wasWanted) {
            internalStartFailed = false
        } else if (!wanted && internalActive) {
            leaveInternalDirect(configureAndroid = hasConfigured && configuredFormat != null)
        } else if (!wanted && wasWanted && internalDirect?.hasOpenStream() == true) {
            // Kept open between items for reuse; the deck that now plays may need it.
            runCatching { internalDirect?.reset() }
        }
    }

    private fun tryConfigureInternalDirect(format: Format): Boolean {
        val output = internalDirect ?: return false
        if (!internalWanted || internalStartFailed || usbExclusive) return false
        if (format.sampleMimeType != MimeTypes.AUDIO_RAW ||
            format.sampleRate <= 0 ||
            format.channelCount !in 1..2 ||
            format.pcmEncoding !in SUPPORTED_ENCODINGS
        ) {
            return false
        }
        val routedRates = preferredDeviceSupportedRates
        if (!usbExclusive && routedRates.isNotEmpty() && format.sampleRate !in routedRates) {
            return false
        }
        // Tempo/pitch lives in Media3's Sonic stage inside DefaultAudioSink,
        // which this path skips: never engage unless playback is at 1x.
        if (runCatching { activeDelegate.getPlaybackParameters() }.getOrNull()
                ?.let { it.speed != 1f || it.pitch != 1f } == true
        ) {
            return false
        }
        val opened = runCatching {
            output.configure(format, bitDepthHintProvider?.invoke(), ::releaseMixerTracks)
        }.getOrDefault(false)
        if (!opened) {
            internalStartFailed = true
            runCatching { output.reset() }
            if (playing) runCatching { activeDelegate.play() }
            return false
        }
        // The regular AudioTrack must not keep playing next to the endpoint.
        releaseMixerTracks()
        clearExclusiveConverter()
        if (output.requiresResampling()) {
            val target = output.deviceRateHz()
            if (target <= 0 || !setupExclusiveConverter(format, target)) {
                Log.w(TAG, "Internal direct: resampler unavailable; staying on the mixer path")
                runCatching { output.reset() }
                internalStartFailed = true
                if (playing) runCatching { activeDelegate.play() }
                return false
            }
        }
        if (playing && !output.play()) {
            Log.w(TAG, "Internal direct start failed on configure; keeping mixer path")
            runCatching { output.reset() }
            internalStartFailed = true
            if (playing) runCatching { activeDelegate.play() }
            return false
        }
        internalActive = true
        internalEnded = false
        pendingAndroidReconfigure = false
        pendingInternalFloat = null
        processingActive = false
        processedFormat = null
        lastGainBuffer = null
        usbOutput?.setFormat(null)
        activeDelegate = fallbackDelegate
        syncDelegateVolume()
        notifyPlatformEffectsRequired(false)
        Log.i(
            TAG,
            "INTERNAL DIRECT OUTPUT src=${format.sampleRate}Hz enc=${format.pcmEncoding} " +
                "ch=${format.channelCount} device=${output.deviceRateHz()}Hz " +
                "resampled=${output.requiresResampling()} AudioTrack=idle",
        )
        return true
    }

    /** Flushing is what makes DefaultAudioSink release its AudioTrack; the next buffer reopens it. */
    private fun releaseMixerTracks() {
        if (platformTrackActive) {
            releasePlatformTrack(clearUsbFormat = true)
        }
        runCatching { enhancedDelegate.pause() }
        runCatching { fallbackDelegate.pause() }
        runCatching { enhancedDelegate.flush() }
        runCatching { fallbackDelegate.flush() }
        androidDelegateActive = false
    }

    /**
     * Mid-track engage (toggle switched on, or back from Bluetooth to the
     * speaker/jack). Only at a clean buffer boundary: never while processed
     * output or an end-of-stream tail is still pending on the Android path.
     * What the AudioTrack had queued is dropped — a short skip, once.
     */
    private fun maybeAdoptInternalDirect() {
        if (!internalWanted || internalActive || platformTrackActive || internalStartFailed || usbExclusive || !hasConfigured) return
        if (exclusiveUsb?.isAwaitingTeardown(2_500L) == true) return
        if (pendingAndroidReconfigure && !playing) return
        if (bitPerfectRequested && !exclusiveWanted && usbOutput?.isConfigured() == true) return
        if (pendingOutput != null || endOfStreamQueued) return
        val format = configuredFormat ?: return
        if (tryConfigureInternalDirect(format)) {
            bitPerfectAtConfigure = bitPerfectRequested
        }
    }

    /** Back to the Android mixer path (toggle off, route change, dead stream). */
    private fun leaveInternalDirect(configureAndroid: Boolean) {
        internalActive = false
        internalEnded = false
        pendingInternalFloat = null
        clearExclusiveConverter()
        runCatching { internalDirect?.reset() }
        if (!configureAndroid) return
        val expectedLooper = playbackLooper
        if (expectedLooper != null && Looper.myLooper() != expectedLooper) {
            pendingAndroidReconfigure = true
            return
        }
        reconfigureAndroidOutput()
    }

    private fun maybeReconfigureAndroidOutput() {
        if (!pendingAndroidReconfigure || usbExclusive || internalActive || platformTrackActive) return
        if (exclusiveUsb?.isAwaitingTeardown(2_500L) == true) return
        // Do not open an Android AudioTrack on a paused player just because USB Exclusive
        // handed the DAC back to Android during pause. Reconfigure only once playback resumes.
        if (!playing) return
        pendingAndroidReconfigure = false
        reconfigureAndroidOutput()
    }

    private fun reconfigureAndroidOutput() {
        val format = configuredFormat ?: return
        if (bitPerfectRequested && !exclusiveWanted && usbOutput?.isUsbTargetAttached() == true &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
            tryConfigurePlatformBitPerfectTrack(format, configuredOutputChannels)
        ) {
            bitPerfectAtConfigure = true
            return
        }
        if (bitPerfectRequested &&
            tryConfigureBitPerfectDirect(format, configuredBufferSize, configuredOutputChannels)
        ) {
            bitPerfectAtConfigure = true
            return
        }
        if (!nativePathDisabled && processor.isAvailable && canProcess(format) &&
            tryConfigureNativePath(format, configuredOutputChannels)
        ) {
            bitPerfectAtConfigure = false
            return
        }
        configureFallback(format, configuredBufferSize, configuredOutputChannels)
        bitPerfectAtConfigure = false
    }

    private fun handlePlatformBitPerfectBuffer(
        buffer: ByteBuffer,
        presentationTimeUs: Long,
    ): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return false
        val track = platformTrack
        if (track == null || !track.isAlive()) {
            Log.w(TAG, "Platform BIT-PERFECT AudioTrack lost; falling back")
            leavePlatformTrack(clearUsbFormat = true)
            return false
        }
        val params = runCatching { activeDelegate.getPlaybackParameters() }.getOrNull()
        if (params != null && (params.speed != 1f || params.pitch != 1f)) {
            Log.i(TAG, "Playback speed/pitch changed during BIT-PERFECT AudioTrack; falling back")
            leavePlatformTrack(clearUsbFormat = true)
            return false
        }
        val nowMs = SystemClock.elapsedRealtime()
        if (nowMs - lastMixerVerifyMs >= MIXER_VERIFY_INTERVAL_MS) {
            lastMixerVerifyMs = nowMs
            if (usbOutput?.verifyActive() == false) {
                Log.w(TAG, "Platform BIT-PERFECT mixer attributes lost; falling back")
                leavePlatformTrack(clearUsbFormat = false)
                return false
            }
        }
        val fmt = configuredFormat ?: return false
        val gain = (usbOutput?.softwareGain(requestedVolume) ?: requestedVolume) * focusGain
        val effectiveEncoding = if (directOutputEncoding != 0) directOutputEncoding else fmt.pcmEncoding
        val fromGain = lastDirectGain
        val needsGain = hasConfigured && buffer.hasRemaining() &&
            gain >= 0f && (gain < 1f - 1e-6f || fromGain < 1f - 1e-6f)
        val ownsBuffer = buffer === depthCopy && depthCopySource != null
        val useGainCopy = platformGainSource === buffer ||
            (needsGain && !ownsBuffer && fmt.sampleMimeType == MimeTypes.AUDIO_RAW)
        val targetBuffer = if (useGainCopy) {
            if (platformGainSource !== buffer) {
                val needed = buffer.remaining()
                val copy = platformGainCopy?.takeIf { it.capacity() >= needed }
                    ?: ByteBuffer.allocateDirect(needed).order(ByteOrder.LITTLE_ENDIAN).also { platformGainCopy = it }
                copy.clear()
                copy.order(buffer.order())
                copy.put(buffer.duplicate())
                copy.flip()
                if (needsGain) {
                    scaleDirectPcmWithRamp(
                        buffer = copy,
                        startPos = copy.position(),
                        endPos = copy.limit(),
                        media3Encoding = effectiveEncoding,
                        channels = fmt.channelCount.coerceAtLeast(1),
                        fromGain = fromGain,
                        toGain = gain,
                    )
                    lastDirectGain = gain
                }
                platformGainSource = buffer
                copy
            } else {
                platformGainCopy ?: buffer
            }
        } else {
            if (needsGain && lastGainBuffer !== buffer && fmt.sampleMimeType == MimeTypes.AUDIO_RAW) {
                scaleDirectPcmWithRamp(
                    buffer = buffer,
                    startPos = buffer.position(),
                    endPos = buffer.limit(),
                    media3Encoding = effectiveEncoding,
                    channels = fmt.channelCount.coerceAtLeast(1),
                    fromGain = fromGain,
                    toGain = gain,
                )
                lastDirectGain = gain
                lastGainBuffer = buffer
            } else if (!needsGain && lastGainBuffer !== buffer) {
                lastDirectGain = 1f
            }
            buffer
        }
        val wireEnc = wireEncodingForMedia3(effectiveEncoding) ?: return false
        if (platformTrackStartNeedsInit && targetBuffer.hasRemaining()) {
            platformTrackStartUs = presentationTimeUs
            platformTrackStartNeedsInit = false
        }
        val beforeRemaining = targetBuffer.remaining()
        val written = track.write(targetBuffer, wireEnc, fmt.channelCount)
        if (targetBuffer !== buffer) {
            val consumedBytes = beforeRemaining - targetBuffer.remaining()
            if (consumedBytes > 0) {
                buffer.position((buffer.position() + consumedBytes).coerceIn(buffer.position(), buffer.limit()))
            }
        }
        if (written) {
            platformTrackEnded = false
            platformGainSource = null
            return true
        }
        if (!track.isAlive()) {
            Log.w(TAG, "Platform BIT-PERFECT AudioTrack died during write; falling back")
            leavePlatformTrack(clearUsbFormat = true)
        }
        return false
    }

    private fun deferPlatformTrackDrainIfBusy(): Boolean {
        if (!platformTrackActive || !playing) return false
        if (!isPlatformTrackAlive() || !hasPlatformTrackPendingData()) return false
        pendingPlatformReconfigure = true
        platformTrackEnded = true
        platformDrainDeadlineMs = SystemClock.elapsedRealtime() + PLATFORM_DRAIN_TIMEOUT_MS
        return true
    }

    private fun maybeCompletePendingPlatformReconfigure(): Boolean {
        if (!pendingPlatformReconfigure) return true
        val nowMs = SystemClock.elapsedRealtime()
        val stillDraining = playing && isPlatformTrackAlive() &&
            hasPlatformTrackPendingData() && nowMs < platformDrainDeadlineMs
        if (stillDraining) return false
        pendingPlatformReconfigure = false
        platformDrainDeadlineMs = 0L
        val format = configuredFormat
        releasePlatformTrack(clearUsbFormat = true)
        directOutputEncoding = 0
        depthCopySource = null
        lastGainBuffer = null
        mixerIgnoresVolume = false
        if (format != null && !usbExclusive && !internalActive) {
            reconfigureAndroidOutput()
        }
        return true
    }

    private fun isPlatformTrackAlive(): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && platformTrack?.isAlive() == true

    private fun leavePlatformTrack(clearUsbFormat: Boolean) {
        releasePlatformTrack(clearUsbFormat = clearUsbFormat)
        directOutputEncoding = 0
        depthCopySource = null
        lastGainBuffer = null
        lastDirectGain = 1f
        mixerIgnoresVolume = false
        bitPerfectAtConfigure = false
        onPlatformBitPerfectLost?.invoke()
        val format = configuredFormat ?: return
        if (!nativePathDisabled && processor.isAvailable && canProcess(format) &&
            tryConfigureNativePath(format, configuredOutputChannels)
        ) {
            return
        }
        configureFallback(format, configuredBufferSize, configuredOutputChannels)
    }

    private fun releasePlatformTrack(clearUsbFormat: Boolean) {
        val track = platformTrack
        platformTrack = null
        platformTrackActive = false
        platformTrackEnded = false
        platformTrackStartUs = 0L
        platformTrackStartNeedsInit = true
        platformTrackBaseFrames = 0L
        platformTrackSourceEncoding = 0
        pendingPlatformReconfigure = false
        platformDrainDeadlineMs = 0L
        platformGainSource = null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && track != null) {
            runCatching { track.release(clearUsbFormat = clearUsbFormat) }
        } else if (clearUsbFormat) {
            usbOutput?.setFormat(null)
        }
    }

    private fun playPlatformTrack() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            platformTrack?.play()
        }
    }

    private fun pausePlatformTrack() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            platformTrack?.pause()
        }
    }

    private fun flushPlatformTrack() {
        platformTrackEnded = false
        platformTrackStartNeedsInit = true
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val track = platformTrack
            track?.flush()
            platformTrackBaseFrames = track?.playedFrames() ?: 0L
        } else {
            platformTrackBaseFrames = 0L
        }
    }

    private fun hasPlatformTrackPendingData(): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && platformTrack?.hasPendingData() == true

    private fun platformTrackRateHz(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) platformTrack?.sampleRateHz ?: 0 else 0

    private fun getPlatformTrackPositionUs(): Long {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return AudioSink.CURRENT_POSITION_NOT_SET
        val track = platformTrack ?: return AudioSink.CURRENT_POSITION_NOT_SET
        val rate = track.sampleRateHz
        if (platformTrackStartNeedsInit || rate <= 0) return AudioSink.CURRENT_POSITION_NOT_SET
        val played = (track.playedFrames() - platformTrackBaseFrames).coerceAtLeast(0L)
        return platformTrackStartUs + played * MICROS_PER_SECOND / rate
    }

    private fun handleInternalDirectBuffer(buffer: ByteBuffer, presentationTimeUs: Long): Boolean {
        val output = internalDirect
        if (output == null || !output.isAlive()) {
            Log.w(TAG, "Internal direct stream lost (route change?); back to the mixer path")
            internalStartFailed = true
            leaveInternalDirect(configureAndroid = true)
            return false
        }
        val fmt = configuredFormat ?: return false
        if (output.requiresResampling()) {
            return handleInternalConvertedBuffer(buffer, presentationTimeUs, output, fmt)
        }
        // App-side gain only (fades, focus ducking): the system volume is
        // still applied by Android on this route.
        val gain = lastVolume
        if (gain < 1f - 1e-6f && gain >= 0f && buffer.hasRemaining()) {
            if (lastGainBuffer !== buffer) {
                scalePcmInPlace(buffer, buffer.position(), buffer.limit(), fmt.pcmEncoding, gain)
                lastGainBuffer = buffer
            }
        }
        val done = output.write(buffer, presentationTimeUs, fmt.pcmEncoding, fmt.channelCount)
        if (done) {
            internalEnded = false
            // Decoder buffers are recycled objects: identity must not
            // suppress scaling of the next, different payload.
            lastGainBuffer = null
        }
        return done
    }

    private fun handleInternalConvertedBuffer(
        buffer: ByteBuffer,
        presentationTimeUs: Long,
        output: InternalDirectOutput,
        source: Format,
    ): Boolean {
        pendingInternalFloat?.let { pending ->
            if (pending.hasRemaining()) {
                if (!output.write(pending, pendingInternalPtsUs, C.ENCODING_PCM_FLOAT, converterChannels)) return false
            }
            pendingInternalFloat = null
        }
        if (!buffer.hasRemaining()) return true
        val target = output.deviceRateHz().takeIf { it > 0 } ?: return false
        if (exclusiveConvertSourceHz != source.sampleRate || processor.nativeOutputSampleRate != target) {
            if (!setupExclusiveConverter(source, target)) return false
        }
        val gain = lastVolume
        processor.queueInput(buffer.duplicate())
        buffer.position(buffer.limit())
        var guard = 0
        while (guard++ < 32) {
            val out = processor.getOutput()
            if (out === AudioProcessor.EMPTY_BUFFER || !out.hasRemaining()) break
            if (gain < 1f - 1e-6f && gain >= 0f) {
                scalePcmInPlace(out, out.position(), out.limit(), C.ENCODING_PCM_FLOAT, gain)
            }
            if (!output.write(out, presentationTimeUs, C.ENCODING_PCM_FLOAT, converterChannels)) {
                pendingInternalFloat = out
                pendingInternalPtsUs = presentationTimeUs
                return false
            }
        }
        internalEnded = false
        return true
    }

    private fun drainInternalConverterTail() {
        val output = internalDirect ?: return
        pendingInternalFloat?.let { pending ->
            if (pending.hasRemaining()) {
                runCatching { output.write(pending, pendingInternalPtsUs, C.ENCODING_PCM_FLOAT, converterChannels) }
            }
            pendingInternalFloat = null
        }
        runCatching {
            processor.queueEndOfStream()
            var guard = 0
            while (guard++ < 16) {
                val out = processor.getOutput()
                if (out === AudioProcessor.EMPTY_BUFFER || !out.hasRemaining()) break
                if (!output.write(out, pendingInternalPtsUs, C.ENCODING_PCM_FLOAT, converterChannels)) break
            }
        }
    }

    /**
     * True when the toggle changed after the active configuration was built
     * (mid-track toggle): the verdict must fail until the next track
     * reconfigures, instead of claiming bypass for pre-toggle audio.
     */
    fun isBitPerfectConfigStale(): Boolean =
        !usbExclusive && hasConfigured && (bitPerfectRequested != bitPerfectAtConfigure)

    private fun tryConfigureExclusiveUsb(format: Format): Boolean {
        if (!exclusiveWanted || exclusiveStartFailed) return false
        val session = exclusiveUsb ?: return false
        if (format.sampleMimeType != MimeTypes.AUDIO_RAW ||
            format.sampleRate <= 0 ||
            format.channelCount !in 1..8 ||
            format.pcmEncoding !in SUPPORTED_ENCODINGS
        ) {
            return false
        }
        if (!session.canOpen()) return false
        // Release AudioTrack before claiming the USB interface. While the
        // mixer still owns the DAC, libusb cannot detach snd-usb-audio and
        // Media3 DefaultAudioSink.flush() releases AudioTrack asynchronously on
        // ExoPlayer:AudioTrackReleaseThread. Detaching snd-usb-audio (USBDEVFS_DISCONNECT)
        // while AudioTrack/ALSA is still closing can deadlock the kernel USB audio driver.
        val hadActiveAndroidTrack = androidDelegateActive || platformTrackActive
        releaseMixerTracks()
        if (hadActiveAndroidTrack) {
            runCatching { Thread.sleep(AUDIO_TRACK_RELEASE_SETTLE_MS) }
        }
        // Fallback target: when the DAC descriptor lacks the source rate,
        // open the stream at the supported rate (e.g. 88.2 -> 44.1, 44.1 -> 48 kHz)
        // and convert through native soxr so the DAC receives a supported clock rate.
        val isDsd = format.codecs == "dsd" || format.label == "dsd"
        // DoP streams must lock to the exact DoP sample rate without fallback resampling.
        val fallbackTarget = if (isDsd) {
            null
        } else {
            exclusiveFallbackRateHz
                ?.takeIf { it > 0 && it != format.sampleRate && (exclusiveFallbackSourceRateHz == null || exclusiveFallbackSourceRateHz == format.sampleRate) }
        }
        val started = runCatching {
            session.configure(format, fallbackTarget, bitDepthHintProvider?.invoke(), isDsd = isDsd)
        }.getOrDefault(false)
        if (!started) {
            exclusiveStartFailed = true
            usbExclusive = false
            clearExclusiveConverter()
            if (hadActiveAndroidTrack) {
                androidDelegateActive = true
                if (playing) {
                    runCatching { activeDelegate.play() }
                }
            } else if (hasConfigured && configuredFormat != null) {
                pendingAndroidReconfigure = true
            }
            return false
        }
        val negotiatedRate = session.currentRateHz().takeIf { it > 0 && it != format.sampleRate }
            ?: fallbackTarget
        if (negotiatedRate != null) {
            exclusiveFallbackRateHz = negotiatedRate
            exclusiveFallbackSourceRateHz = format.sampleRate
            // Fail closed like a failed exclusive start below: an open
            // 44.1 kHz stream fed raw 88.2 kHz bytes is garbage, so tear the
            // half-opened session down and let the flow continue onto the
            // mixer path. Never stall here — the render watchdog would sit
            // on silence.
            if (!setupExclusiveConverter(format, negotiatedRate)) {
                Log.w(TAG, "Exclusive rate fallback conversion unavailable; leaving exclusive USB")
                runCatching { exclusiveUsb?.reset() }
                exclusiveStartFailed = true
                usbExclusive = false
                clearExclusiveConverter()
                if (hadActiveAndroidTrack) {
                    androidDelegateActive = true
                    if (playing) {
                        runCatching { activeDelegate.play() }
                    }
                } else if (hasConfigured && configuredFormat != null) {
                    pendingAndroidReconfigure = true
                }
                return false
            }
            Log.i(
                TAG,
                "EXCLUSIVE USB RATE FALLBACK ${format.sampleRate} -> $negotiatedRate Hz " +
                    "(DAC lacks source rate; native soxr conversion, no gold)",
            )
        } else {
            clearExclusiveConverter()
        }
        enterExclusiveUsb()
        processingActive = false
        processedFormat = null
        lastGainBuffer = null
        usbOutput?.setFormat(null)
        activeDelegate = fallbackDelegate
        syncDelegateVolume()
        notifyPlatformEffectsRequired(false)
        Log.i(
            TAG,
            "EXCLUSIVE USB OUTPUT rate=${format.sampleRate} enc=${format.pcmEncoding} " +
                "ch=${format.channelCount} AudioTrack=idle",
        )
        return true
    }

    private fun maybeAdoptExclusiveUsb() {
        if (!exclusiveWanted || usbExclusive || exclusiveStartFailed || !hasConfigured) return
        // Never mid-track over a running internal direct output: the next
        // item's configure() tries USB exclusive first anyway.
        if (internalActive) return
        val format = configuredFormat ?: return
        if (tryConfigureExclusiveUsb(format)) {
            bitPerfectAtConfigure = true
        }
    }

    private fun enterExclusiveUsb() {
        usbExclusive = true
        exclusiveWanted = true
        exclusiveStartFailed = false
        exclusiveEnded = false
        pendingAndroidReconfigure = false
    }

    private fun leaveExclusiveUsb(configureAndroid: Boolean) {
        usbExclusive = false
        exclusiveEnded = false
        clearExclusiveConverter()
        val expectedLooper = playbackLooper
        val onPlaybackThread = expectedLooper != null &&
            Looper.myLooper() == expectedLooper &&
            Looper.myLooper() != Looper.getMainLooper()
        if (onPlaybackThread) {
            runCatching { exclusiveUsb?.reset() }
        } else {
            runCatching { exclusiveUsb?.resetAsync() }
        }
        if (!configureAndroid) return
        // DefaultAudioSink.configure() throws if called off ExoPlayer's playback looper,
        // while paused we must not open an Android AudioTrack on the USB HAL at all, and
        // while an async USB teardown is still in flight we must wait for it to finish.
        if (!playing ||
            exclusiveUsb?.isAwaitingTeardown(2_500L) == true ||
            (expectedLooper != null && Looper.myLooper() != expectedLooper)
        ) {
            pendingAndroidReconfigure = true
            return
        }
        reconfigureAndroidOutput()
    }

    /**
     * Builds the native soxr conversion for exclusive rate fallback
     * (source -> target, e.g. 88.2 -> 44.1 kHz). Borrows the shared
     * processor the same way the AudioTrack native path does, then restores
     * that path's output override — the instance keeps the conversion until
     * its next reset/configure, and every path entry rebuilds it anyway.
     */
    private fun setupExclusiveConverter(source: Format, targetHz: Int): Boolean {
        clearExclusiveConverter()
        if (!processor.isAvailable) return false
        return try {
            processor.reset()
            processor.setTrimFrameCount(source.encoderDelay, source.encoderPadding)
            processor.setOutputSampleRateOverride(targetHz)
            val out = processor.configure(AudioProcessor.AudioFormat(source))
            processor.setOutputSampleRateOverride(requestedOutputOverrideHz)
            if (out == AudioProcessor.AudioFormat.NOT_SET || out.sampleRate != targetHz) {
                runCatching { processor.reset() }
                false
            } else {
                processor.flush()
                exclusiveConvertSourceHz = source.sampleRate
                converterChannels = out.channelCount.coerceIn(1, 2)
                true
            }
        } catch (error: Exception) {
            Log.w(TAG, "Exclusive converter setup failed", error)
            runCatching { processor.reset() }
            runCatching { processor.setOutputSampleRateOverride(requestedOutputOverrideHz) }
            false
        } catch (error: LinkageError) {
            Log.w(TAG, "Exclusive converter setup linkage failed", error)
            runCatching { processor.reset() }
            runCatching { processor.setOutputSampleRateOverride(requestedOutputOverrideHz) }
            false
        }
    }

    private fun clearExclusiveConverter() {
        exclusiveFallbackRateHz = null
        exclusiveFallbackSourceRateHz = null
        exclusiveConvertSourceHz = 0
        pendingUsbFloat = null
    }

    fun isExclusiveConverting(): Boolean {
        val source = configuredFormat ?: return false
        if (!usbExclusive) return false
        val activeUsbRate = exclusiveUsb?.currentRateHz() ?: 0
        if (activeUsbRate > 0 && activeUsbRate != source.sampleRate) return true
        val fallback = exclusiveFallbackRateHz ?: 0
        val fallbackSource = exclusiveFallbackSourceRateHz
        return fallback > 0 && fallback != source.sampleRate &&
            (fallbackSource == null || fallbackSource == source.sampleRate)
    }

    fun exclusiveSourceSampleRateHz(): Int = configuredFormat?.sampleRate ?: 0

    /**
     * Converted exclusive write: source PCM through native soxr at the
     * fallback rate, straight into the USB queue (Float32, same path float
     * decoder output already takes). Mirrors the pending discipline of
     * [handleProcessedBuffer]: leftovers drain first and new input is only
     * consumed once its output is fully written or stashed — never
     * double-fed on retry.
     */
    private fun handleExclusiveConvertedBuffer(buffer: ByteBuffer, presentationTimeUs: Long): Boolean {
        pendingUsbFloat?.let { pending ->
            if (pending.hasRemaining()) {
                if (!writeConvertedToUsb(pending, pendingUsbPtsUs)) return false
                pendingUsbFloat = null
            }
        }
        if (!buffer.hasRemaining()) return true
        val source = configuredFormat ?: return false
        val activeUsbRate = exclusiveUsb?.currentRateHz()?.takeIf { it > 0 && it != source.sampleRate }
        val target = activeUsbRate
            ?: exclusiveFallbackRateHz?.takeIf { hz ->
                hz > 0 && hz != source.sampleRate &&
                    (exclusiveFallbackSourceRateHz == null || exclusiveFallbackSourceRateHz == source.sampleRate)
            }
            ?: return false
        if (exclusiveConvertSourceHz != source.sampleRate || processor.nativeOutputSampleRate != target) {
            // Seek/flush raced the converter; rebuild cheaply inline.
            // Failing closed here returns false and the render watchdog
            // owns the worst case — never feed unconverted bytes.
            if (!setupExclusiveConverter(source, target)) return false
        }
        // The exclusive USB writer owns software gain for both raw and
        // resampled PCM. Applying it here too attenuates fallback PCM twice.
        processor.queueInput(buffer.duplicate())
        buffer.position(buffer.limit())
        var guard = 0
        while (guard++ < 32) {
            val out = processor.getOutput()
            if (out === AudioProcessor.EMPTY_BUFFER || !out.hasRemaining()) break
            if (!writeConvertedToUsb(out, presentationTimeUs)) {
                pendingUsbFloat = out
                pendingUsbPtsUs = presentationTimeUs
                return false
            }
        }
        return true
    }

    private fun writeConvertedToUsb(output: ByteBuffer, presentationTimeUs: Long): Boolean {
        val session = exclusiveUsb ?: return false
        return session.write(output, presentationTimeUs, isFloatBuffer = true)
    }

    /** Best-effort soxr tail at end-of-stream: dropping it would audibly cut
     *  reverb tails on every fallback track. Never blocks — leftovers drop
     *  like the raw path already does today. */
    private fun drainExclusiveConverterTail() {
        val session = exclusiveUsb ?: return
        pendingUsbFloat?.let { pending ->
            if (pending.hasRemaining()) runCatching { session.write(pending, pendingUsbPtsUs, isFloatBuffer = true) }
            pendingUsbFloat = null
        }
        if (exclusiveConvertSourceHz <= 0) return
        runCatching {
            processor.queueEndOfStream()
            var guard = 0
            while (guard++ < 16) {
                val out = processor.getOutput()
                if (out === AudioProcessor.EMPTY_BUFFER || !out.hasRemaining()) break
                if (!session.write(out, pendingUsbPtsUs, isFloatBuffer = true)) break
            }
        }
    }

    private fun configureUsbOutput(format: Format, media3Encoding: Int, channels: IntArray?) {
        if (format.sampleMimeType != MimeTypes.AUDIO_RAW || format.sampleRate <= 0) {
            usbOutput?.setFormat(null)
            return
        }
        val count = channels?.size ?: format.channelCount
        val mask = when (count) {
            1 -> AudioFormat.CHANNEL_OUT_MONO
            2 -> AudioFormat.CHANNEL_OUT_STEREO
            else -> { usbOutput?.setFormat(null); return }
        }
        // Media3 C.ENCODING_* ints are NOT android.media.AudioFormat ints
        // (e.g. Media3 24-bit != Android 24-bit-packed). Passing them through
        // raw builds a wrong mixer request (24-bit source asked as 8-bit),
        // so BIT_PERFECT never matches and the mixer hijacks to 48 kHz.
        val androidEncoding = androidEncodingFor(media3Encoding)
        if (androidEncoding == 0) {
            Log.w(TAG, "BIT-PERFECT mixer request skipped: no Android encoding for Media3 $media3Encoding")
            usbOutput?.setFormat(null)
            return
        }
        val pcm = runCatching {
            AudioFormat.Builder().setSampleRate(format.sampleRate)
                .setEncoding(androidEncoding).setChannelMask(mask).build()
        }.getOrNull()
        usbOutput?.setFormat(pcm)
    }

    /**
     * Maps Media3 PCM encoding to the platform AudioFormat encoding used by
     * AudioTrack and AudioMixerAttributes. Returns 0 when the device cannot
     * represent the source depth directly (caller fails closed).
     */
    private fun media3EncodingFor(androidEncoding: Int): Int {
        val enc24 = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) AudioFormat.ENCODING_PCM_24BIT_PACKED else 0
        val enc32 = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) AudioFormat.ENCODING_PCM_32BIT else 0
        return when (androidEncoding) {
            AudioFormat.ENCODING_PCM_16BIT -> C.ENCODING_PCM_16BIT
            enc24 -> C.ENCODING_PCM_24BIT
            enc32 -> C.ENCODING_PCM_32BIT
            AudioFormat.ENCODING_PCM_FLOAT -> C.ENCODING_PCM_FLOAT
            else -> 0
        }
    }

    private fun wireEncodingForMedia3(media3Encoding: Int): Int? = when (media3Encoding) {
        C.ENCODING_PCM_16BIT -> InternalDirectStream.ENC_I16
        C.ENCODING_PCM_24BIT -> InternalDirectStream.ENC_I24
        C.ENCODING_PCM_32BIT -> InternalDirectStream.ENC_I32
        C.ENCODING_PCM_FLOAT -> InternalDirectStream.ENC_FLOAT
        else -> null
    }

    private fun prepareDirectDepthBuffer(
        source: ByteBuffer,
        srcEncoding: Int,
        dstEncoding: Int,
    ): ByteBuffer {
        if (depthCopySource === source) return depthCopy ?: source
        val srcBytes = pcmSampleBytes(srcEncoding)
        val dstBytes = pcmSampleBytes(dstEncoding)
        if (srcBytes <= 0 || dstBytes <= 0 || !source.hasRemaining()) return source
        val sampleCount = source.remaining() / srcBytes
        if (sampleCount <= 0) return source
        val outBytes = sampleCount * dstBytes
        val target = depthCopy?.takeIf { it.capacity() >= outBytes }
            ?: ByteBuffer.allocateDirect(outBytes).order(ByteOrder.LITTLE_ENDIAN).also { depthCopy = it }
        target.clear()
        target.order(ByteOrder.LITTLE_ENDIAN)
        val src = source.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        convertSamplesForDirectDepth(src, target, sampleCount, srcEncoding, dstEncoding)
        target.flip()
        depthCopySource = source
        return target
    }

    private fun androidEncodingFor(media3Encoding: Int): Int = when (media3Encoding) {
        C.ENCODING_PCM_16BIT -> AudioFormat.ENCODING_PCM_16BIT
        C.ENCODING_PCM_24BIT -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            AudioFormat.ENCODING_PCM_24BIT_PACKED
        } else {
            0
        }
        C.ENCODING_PCM_32BIT -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            AudioFormat.ENCODING_PCM_32BIT
        } else {
            0
        }
        C.ENCODING_PCM_FLOAT -> AudioFormat.ENCODING_PCM_FLOAT
        else -> 0
    }

    override fun setOutputStreamOffsetUs(outputStreamOffsetUs: Long) {
        streamOffsetUs = outputStreamOffsetUs
        enhancedDelegate.setOutputStreamOffsetUs(outputStreamOffsetUs)
        fallbackDelegate.setOutputStreamOffsetUs(outputStreamOffsetUs)
    }

    override fun enableTunnelingV21() {
        enhancedDelegate.enableTunnelingV21()
        fallbackDelegate.enableTunnelingV21()
    }

    override fun disableTunneling() {
        enhancedDelegate.disableTunneling()
        fallbackDelegate.disableTunneling()
    }

    override fun setOffloadMode(offloadMode: Int) {
        enhancedDelegate.setOffloadMode(AudioSink.OFFLOAD_MODE_DISABLED)
        fallbackDelegate.setOffloadMode(AudioSink.OFFLOAD_MODE_DISABLED)
    }

    override fun setOffloadDelayPadding(delayInFrames: Int, paddingInFrames: Int) {
        enhancedDelegate.setOffloadDelayPadding(delayInFrames, paddingInFrames)
        fallbackDelegate.setOffloadDelayPadding(delayInFrames, paddingInFrames)
    }

    fun setFocusVolume(volume: Float, focus: Float) {
        focusGain = focus
        setVolume(volume)
    }

    override fun setVolume(volume: Float) {
        requestedVolume = volume
        lastVolume = volume * focusGain
        // Focus attenuation must survive Fixed 100% without changing the saved listening volume.
        exclusiveUsb?.setFocusGain(focusGain)
        exclusiveUsb?.setVolume(volume)
        usbOutput?.setVolume(volume)
        val forwarded = if (usbExclusive || internalActive ||
            (bitPerfectRequested && bitPerfectAtConfigure && mixerIgnoresVolume && !processingActive)
        ) 1f else lastVolume
        enhancedDelegate.setVolume(forwarded)
        fallbackDelegate.setVolume(forwarded)
    }

    /** Last gain reaching the output (1 = unity). */
    fun currentVolume(): Float = when {
        usbExclusive -> exclusiveUsb?.softwareGain() ?: lastVolume
        bitPerfectRequested && bitPerfectAtConfigure && mixerIgnoresVolume && !processingActive ->
            (usbOutput?.softwareGain(requestedVolume) ?: requestedVolume) * focusGain
        else -> lastVolume
    }

    /**
     * Reconciles platform gain after a (re)configure: unity on the direct
     * bypass (software gain in handleDirectPassthrough owns it), otherwise
     * the last requested volume.
     */
    private fun syncDelegateVolume() {
        val forwarded = if (usbExclusive || internalActive ||
            (bitPerfectRequested && bitPerfectAtConfigure && mixerIgnoresVolume && !processingActive)
        ) 1f else lastVolume
        runCatching { enhancedDelegate.setVolume(forwarded) }
        runCatching { fallbackDelegate.setVolume(forwarded) }
    }

    override fun pause() {
        playing = false
        if (usbExclusive) {
            // Media3 calls audioSink.pause() whenever the renderer stops for
            // STATE_BUFFERING (e.g. refilling SampleQueue right after a
            // forward seek). Setting exclusiveUsb.setPaused(true) here locks
            // out handleBuffer() pre-fill and cuts off queued post-seek audio.
            // User/focus pause state is driven by playWhenReady in MusicPlayer.
            return
        }
        if (internalActive) {
            internalDirect?.pause()
            return
        }
        if (platformTrackActive) {
            pausePlatformTrack()
            return
        }
        activeDelegate.pause()
    }

    override fun flush() {
        directEq.reset()
        directEqBuffer = null
        eqCopySource = null
        downmixCopySource = null
        depthCopySource = null
        lastGainBuffer = null
        lastDirectGain = 1f
        hapticsBuffer = null
        runCatching { hapticsAnalyzer?.flush() }
        runCatching { rhythmAnalyzer.flush() }
        autoMixTaps.eq.resetFilter()
        autoMixTaps.kicks.reset()
        spatial.flush()
        clearPending()
        clearEndOfStream()
        exclusiveEnded = false
        if (usbExclusive) {
            exclusiveUsb?.flush()
            // Drop converter state on seek: stale soxr delay would smear
            // pre-seek audio into the new position. Rebuilt lazily on the
            // next converted buffer.
            pendingUsbFloat = null
            if (exclusiveConvertSourceHz > 0) {
                runCatching { processor.flush() }
            }
            return
        }
        if (internalActive) {
            internalEnded = false
            internalDirect?.flush()
            pendingInternalFloat = null
            if (exclusiveConvertSourceHz > 0) {
                runCatching { processor.flush() }
            }
            return
        }
        if (platformTrackActive) {
            platformGainSource = null
            if (pendingPlatformReconfigure) {
                pendingPlatformReconfigure = false
                platformDrainDeadlineMs = 0L
                releasePlatformTrack(clearUsbFormat = true)
                pendingAndroidReconfigure = true
                return
            }
            flushPlatformTrack()
            return
        }
        if (processingActive) {
            try {
                processor.flush()
                activeDelegate.flush()
                return
            } catch (error: Exception) {
                if (!recoverProcessingPath("Processed flush failed", error)) throw error
            } catch (error: LinkageError) {
                if (!recoverProcessingPath("Processed flush linkage failed", error)) throw error
            }
        }
        activeDelegate.flush()
    }

    override fun reset() {
        directEq.reset()
        directEqBuffer = null
        eqCopySource = null
        eqCopy = null
        downmixToStereo = false
        downmixCopySource = null
        downmixCopy = null
        directOutputEncoding = 0
        depthCopySource = null
        lastGainBuffer = null
        lastDirectGain = 1f
        lastMixerVerifyMs = 0L
        mixerIgnoresVolume = false
        if (rateFallbackTargetHz != 0) {
            rateFallbackTargetHz = 0
            runCatching { processor.setOutputSampleRateOverride(requestedOutputOverrideHz) }
        }
        hapticsBuffer = null
        runCatching { hapticsAnalyzer?.reset() }
        runCatching { rhythmAnalyzer.reset() }
        releasePlatformTrack(clearUsbFormat = false)
        usbOutput?.setFormat(null)
        if (usbExclusive && exclusiveWanted) {
            exclusiveUsb?.prepareForNextItem()
            exclusiveEnded = false
        } else {
            exclusiveUsb?.reset()
            usbExclusive = false
            exclusiveEnded = false
            exclusiveStartFailed = false
        }
        if (internalActive) {
            // Keep the endpoint open: a same-format next item reuses it.
            if (internalWanted) internalDirect?.prepareForNextItem() else internalDirect?.reset()
        }
        internalActive = false
        internalEnded = false
        internalStartFailed = false
        pendingInternalFloat = null
        clearPending()
        clearEndOfStream()
        configuredFormat = null
        configuredBufferSize = 0
        configuredOutputChannels = null
        processedFormat = null
        processingActive = false
        playing = false
        hasConfigured = false
        bitPerfectAtConfigure = usbExclusive
        clearExclusiveConverter()
        notifyPlatformEffectsRequired(false)
        safeResetProcessor()
        safeReset(enhancedDelegate)
        fallbackDelegate.reset()
        activeDelegate = fallbackDelegate
        androidDelegateActive = false
        pendingAndroidReconfigure = false
    }

    override fun release() {
        releasePlatformTrack(clearUsbFormat = false)
        usbOutput?.release()
        if (usbExclusive) runCatching { exclusiveUsb?.reset() }
        usbExclusive = false
        exclusiveEnded = false
        exclusiveStartFailed = false
        if (internalActive) runCatching { internalDirect?.reset() }
        internalActive = false
        internalEnded = false
        pendingInternalFloat = null
        clearPending()
        clearEndOfStream()
        downmixToStereo = false
        downmixCopySource = null
        downmixCopy = null
        directOutputEncoding = 0
        depthCopySource = null
        depthCopy = null
        lastMixerVerifyMs = 0L
        mixerIgnoresVolume = false
        if (rateFallbackTargetHz != 0) {
            rateFallbackTargetHz = 0
            runCatching { processor.setOutputSampleRateOverride(requestedOutputOverrideHz) }
        }
        processedFormat = null
        processingActive = false
        playing = false
        hasConfigured = false
        bitPerfectAtConfigure = false
        notifyPlatformEffectsRequired(false)
        safeResetProcessor()
        try {
            enhancedDelegate.release()
        } catch (error: Exception) {
            Log.w(TAG, "Enhanced sink release failed", error)
        } catch (error: LinkageError) {
            Log.w(TAG, "Enhanced sink release linkage failed", error)
        }
        fallbackDelegate.release()
    }

    private fun recoverProcessingPath(reason: String, error: Throwable): Boolean =
        if (activeDelegate === enhancedDelegate && switchToProcessedPcm16(reason, error)) {
            true
        } else {
            switchToPlatformFallback(reason, error)
        }

    private fun switchToProcessedPcm16(reason: String, error: Throwable): Boolean {
        val format = effectiveFallbackFormat() ?: return false
        val floatFormat = processedFormat ?: return false
        val outChannels = if (downmixToStereo) null else configuredOutputChannels
        disableFloatOutput(reason, error)
        clearPending()
        clearEndOfStream()
        safeFlush(enhancedDelegate)
        return try {
            processor.flush()
            // A runtime output recovery retries the current untouched source
            // buffer, so encoder delay must not be removed a second time.
            processor.beginStream(0, format.encoderPadding)
            fallbackDelegate.flush()
            fallbackDelegate.configure(floatFormat, 0, outChannels)
            activeDelegate = fallbackDelegate
            androidDelegateActive = true
            processingActive = true
            configureUsbOutput(floatFormat, C.ENCODING_PCM_16BIT, outChannels)
            notifyPlatformEffectsRequired(false)
            if (playing) fallbackDelegate.play()
            Log.w(TAG, "Recovered with native Float32 DSP and PCM16 AudioTrack output")
            true
        } catch (fallbackError: Exception) {
            Log.w(TAG, "Processed PCM16 recovery failed", fallbackError)
            PlaybackDiagnostics.event("AudioSink", "Processed PCM16 recovery failed: ${fallbackError.javaClass.simpleName}: ${fallbackError.message}")
            false
        } catch (fallbackError: LinkageError) {
            Log.w(TAG, "Processed PCM16 recovery linkage failed", fallbackError)
            false
        }
    }

    private fun switchToPlatformFallback(reason: String, error: Throwable): Boolean {
        val format = effectiveFallbackFormat() ?: return false
        val outChannels = if (downmixToStereo) null else configuredOutputChannels
        disableNativePath(reason, error)
        processingActive = false
        clearPending()
        clearEndOfStream()
        processedFormat = null
        safeResetProcessor()
        safeFlush(enhancedDelegate)
        return try {
            fallbackDelegate.flush()
            fallbackDelegate.configure(
                format,
                if (downmixToStereo) 0 else configuredBufferSize,
                outChannels,
            )
            activeDelegate = fallbackDelegate
            androidDelegateActive = true
            notifyPlatformEffectsRequired(true)
            configureUsbOutput(format, format.pcmEncoding, outChannels)
            if (playing) fallbackDelegate.play()
            true
        } catch (fallbackError: Exception) {
            Log.e(TAG, "PCM16 fallback configuration failed", fallbackError)
            PlaybackDiagnostics.event("AudioSink", "PCM16 fallback failed: ${fallbackError.javaClass.simpleName}: ${fallbackError.message}")
            false
        } catch (fallbackError: LinkageError) {
            Log.e(TAG, "PCM16 fallback linkage failed", fallbackError)
            false
        }
    }

    private fun effectiveFallbackFormat(): Format? {
        val fmt = configuredFormat ?: return null
        return if (downmixToStereo && fmt.channelCount > 2) fmt.buildUpon().setChannelCount(2).build() else fmt
    }

    /**
     * Last-resort recovery when the active AudioTrack rejects the stream's
     * sample rate (e.g. 176.4/192/384 kHz on a 96 kHz-max DAC, or 96 kHz over
     * Bluetooth/speaker HAL): steps down to 96 kHz first (if above 96 kHz),
     * then 48 kHz through the native resampler for this item.
     */
    private fun recoverUnsupportedSampleRate(error: Throwable): Boolean {
        val isSinkReject = error is AudioSink.InitializationException ||
            error is AudioSink.ConfigurationException ||
            error is AudioSink.WriteException ||
            error is IllegalStateException ||
            error is IllegalArgumentException
        if (!isSinkReject || nativePathDisabled || !processor.isAvailable) {
            return false
        }
        val effective = effectiveFallbackFormat() ?: return false
        if (effective.sampleRate == SAFE_FALLBACK_SAMPLE_RATE_HZ || !canProcess(effective)) {
            return false
        }
        val nextRate = when {
            rateFallbackTargetHz == 0 && effective.sampleRate > HI_RES_96K_SAMPLE_RATE_HZ ->
                HI_RES_96K_SAMPLE_RATE_HZ
            rateFallbackTargetHz != SAFE_FALLBACK_SAMPLE_RATE_HZ ->
                SAFE_FALLBACK_SAMPLE_RATE_HZ
            else -> return false
        }
        rateFallbackTargetHz = nextRate
        floatOutputDisabled = true
        bitPerfectAtConfigure = false
        clearPending()
        clearEndOfStream()
        safeFlush(enhancedDelegate)
        safeFlush(fallbackDelegate)
        processor.setOutputSampleRateOverride(nextRate)
        val outChannels = if (downmixToStereo) null else configuredOutputChannels
        if (!tryConfigureNativePath(effective, outChannels)) {
            if (nextRate == HI_RES_96K_SAMPLE_RATE_HZ) {
                rateFallbackTargetHz = SAFE_FALLBACK_SAMPLE_RATE_HZ
                processor.setOutputSampleRateOverride(SAFE_FALLBACK_SAMPLE_RATE_HZ)
                if (tryConfigureNativePath(effective, outChannels)) {
                    Log.w(TAG, "AudioTrack rejected ${effective.sampleRate} Hz; resampled to $SAFE_FALLBACK_SAMPLE_RATE_HZ Hz PCM16", error)
                    return true
                }
            }
            rateFallbackTargetHz = 0
            runCatching { processor.setOutputSampleRateOverride(requestedOutputOverrideHz) }
            return false
        }
        Log.w(TAG, "AudioTrack rejected ${effective.sampleRate} Hz; resampled to $nextRate Hz PCM16", error)
        return true
    }

    private fun disableFloatOutput(reason: String, error: Throwable) {
        floatOutputDisabled = true
        Log.w(TAG, "$reason; keeping native DSP through PCM16 compatibility output", error)
        PlaybackDiagnostics.counter(PlaybackDiagnostics.nativeFallbacks, TAG, reason)
    }

    private fun disableNativePath(reason: String, error: Throwable?) {
        nativePathDisabled = true
        if (error != null) {
            Log.w(TAG, "$reason; locking this player to conservative platform PCM", error)
        } else {
            Log.w(TAG, "$reason; locking this player to conservative platform PCM")
        }
        PlaybackDiagnostics.counter(PlaybackDiagnostics.nativeFallbacks, TAG, reason)
        safeResetProcessor()
    }

    private fun notifyPlatformEffectsRequired(required: Boolean) {
        try {
            onPlatformEffectsRequired(required)
        } catch (error: Exception) {
            Log.w(TAG, "Platform effect routing notification failed", error)
        } catch (error: LinkageError) {
            Log.w(TAG, "Platform effect routing linkage failed", error)
        }
    }

    private fun safeResetProcessor() {
        try {
            processor.reset()
        } catch (error: Exception) {
            Log.w(TAG, "Native processor reset failed", error)
        } catch (error: LinkageError) {
            Log.w(TAG, "Native processor reset linkage failed", error)
        }
    }

    private fun safeFlush(delegate: DefaultAudioSink) {
        try {
            delegate.flush()
        } catch (error: Exception) {
            Log.w(TAG, "Inactive audio sink flush failed", error)
        } catch (error: LinkageError) {
            Log.w(TAG, "Inactive audio sink flush linkage failed", error)
        }
    }

    private fun safeReset(delegate: DefaultAudioSink) {
        try {
            delegate.reset()
        } catch (error: Exception) {
            Log.w(TAG, "Enhanced audio sink reset failed", error)
        } catch (error: LinkageError) {
            Log.w(TAG, "Enhanced audio sink reset linkage failed", error)
        }
    }

    private fun canProcess(format: Format): Boolean =
        format.sampleMimeType == MimeTypes.AUDIO_RAW &&
            format.sampleRate > 0 &&
            format.channelCount in 1..2 &&
            format.pcmEncoding in SUPPORTED_ENCODINGS

    private fun asFloatProbeFormat(format: Format): Format =
        format.buildUpon()
            .setSampleMimeType(MimeTypes.AUDIO_RAW)
            .setSampleRate(processor.outputSampleRateFor(format.sampleRate))
            .setPcmEncoding(C.ENCODING_PCM_FLOAT)
            .setEncoderDelay(0)
            .setEncoderPadding(0)
            .build()

    private fun asFloatFormat(
        format: Format,
        outputFormat: AudioProcessor.AudioFormat,
    ): Format = format.buildUpon()
        .setSampleMimeType(MimeTypes.AUDIO_RAW)
        .setSampleRate(outputFormat.sampleRate)
        .setChannelCount(outputFormat.channelCount)
        .setPcmEncoding(outputFormat.encoding)
        .setEncoderDelay(0)
        .setEncoderPadding(0)
        .build()

    private fun clearPending() {
        pendingInputLimit = 0
        pendingOutput = null
        lastGainBuffer = null
        pendingPresentationTimeUs = 0L
        pendingAccessUnitCount = 0
        pendingOutputFrameCount = 0
    }

    private fun clearEndOfStream() {
        endOfStreamQueued = false
        endOfStreamOutput = null
        nextOutputPresentationTimeUs = 0L
    }

    internal companion object {
        const val TAG = "NativeAudioSink"
        const val MICROS_PER_SECOND = 1_000_000L
        const val HI_RES_96K_SAMPLE_RATE_HZ = 96_000
        const val SAFE_FALLBACK_SAMPLE_RATE_HZ = 48_000
        /** Several times the ~500 ms output buffer: a live output always moves sooner. */
        const val INTERNAL_STALL_MS = 3_000L
        /** Media3 DefaultAudioSink.flush() releases AudioTrack asynchronously on
         *  ExoPlayer:AudioTrackReleaseThread (~20-50 ms). Wait before USBDEVFS_DISCONNECT
         *  only when a live Android AudioTrack was actually configured on this sink. */
        const val AUDIO_TRACK_RELEASE_SETTLE_MS = 120L
        const val MIXER_VERIFY_INTERVAL_MS = 500L
        const val PLATFORM_DRAIN_TIMEOUT_MS = 750L
        const val DIRECT_RAMP_FRAMES = 64
        const val DIRECT_RAMP_BLOCK_FRAMES = 32

        internal fun isDirectDepthLossless(srcEncoding: Int, dstEncoding: Int): Boolean {
            if (srcEncoding == 0 || dstEncoding == 0) return false
            if (srcEncoding == dstEncoding) return true
            return when (srcEncoding) {
                C.ENCODING_PCM_16BIT -> dstEncoding in setOf(
                    C.ENCODING_PCM_24BIT,
                    C.ENCODING_PCM_32BIT,
                    C.ENCODING_PCM_FLOAT,
                )
                C.ENCODING_PCM_24BIT -> dstEncoding in setOf(
                    C.ENCODING_PCM_32BIT,
                    C.ENCODING_PCM_FLOAT,
                )
                // 32-bit int -> Float32 loses low bits (float32 has a 24-bit mantissa),
                // and Float32 -> int is not proven lossless without a per-sample check.
                else -> false
            }
        }
        val SUPPORTED_ENCODINGS = setOf(
            C.ENCODING_PCM_16BIT,
            C.ENCODING_PCM_24BIT,
            C.ENCODING_PCM_32BIT,
            C.ENCODING_PCM_FLOAT,
        )

        fun pcmSampleBytes(encoding: Int): Int = when (encoding) {
            C.ENCODING_PCM_16BIT -> 2
            C.ENCODING_PCM_24BIT -> 3
            C.ENCODING_PCM_32BIT, C.ENCODING_PCM_FLOAT -> 4
            else -> 0
        }

        fun downmixFramesToStereo(
            src: ByteBuffer,
            dst: ByteBuffer,
            frameCount: Int,
            channels: Int,
            encoding: Int,
            sampleBytes: Int,
        ) {
            val ch = FloatArray(channels)
            val basePos = src.position()
            for (frame in 0 until frameCount) {
                var pos = basePos + frame * channels * sampleBytes
                for (c in 0 until channels) {
                    ch[c] = readNormalizedSample(src, pos, encoding)
                    pos += sampleBytes
                }
                val left: Float
                val right: Float
                when (channels) {
                    6 -> {
                        // ITU 5.1 (FL, FR, FC, LFE, Ls, Rs) scaled to prevent clipping.
                        left = ((ch[0] + 0.70710677f * (ch[2] + ch[4])) * 0.5f).coerceIn(-1f, 1f)
                        right = ((ch[1] + 0.70710677f * (ch[2] + ch[5])) * 0.5f).coerceIn(-1f, 1f)
                    }
                    8 -> {
                        // ITU 7.1 (FL, FR, FC, LFE, BL, BR, SL, SR)
                        left = ((ch[0] + 0.70710677f * (ch[2] + ch[4] + ch[6])) * 0.4f).coerceIn(-1f, 1f)
                        right = ((ch[1] + 0.70710677f * (ch[2] + ch[5] + ch[7])) * 0.4f).coerceIn(-1f, 1f)
                    }
                    else -> {
                        var sumL = 0f
                        var sumR = 0f
                        for (c in 0 until channels) {
                            if (c == 2 && (channels == 3 || channels == 5)) {
                                sumL += 0.70710677f * ch[c]
                                sumR += 0.70710677f * ch[c]
                            } else if ((c and 1) == 0) {
                                sumL += ch[c]
                            } else {
                                sumR += ch[c]
                            }
                        }
                        val norm = 1f / kotlin.math.sqrt(channels / 2f).coerceAtLeast(1f)
                        left = (sumL * norm).coerceIn(-1f, 1f)
                        right = (sumR * norm).coerceIn(-1f, 1f)
                    }
                }
                writeNormalizedSample(dst, encoding, left)
                writeNormalizedSample(dst, encoding, right)
            }
        }

        private fun readNormalizedSample(buf: ByteBuffer, pos: Int, encoding: Int): Float = when (encoding) {
            C.ENCODING_PCM_16BIT -> buf.getShort(pos) / 32768f
            C.ENCODING_PCM_24BIT -> {
                val b1 = buf.get(pos).toInt() and 0xFF
                val b2 = buf.get(pos + 1).toInt() and 0xFF
                val b3 = buf.get(pos + 2).toInt()
                (b1 or (b2 shl 8) or (b3 shl 16)) / 8388608f
            }
            C.ENCODING_PCM_32BIT -> (buf.getInt(pos).toDouble() / 2147483648.0).toFloat()
            C.ENCODING_PCM_FLOAT -> buf.getFloat(pos).let { if (it.isFinite()) it else 0f }
            else -> 0f
        }

        private fun writeNormalizedSample(dst: ByteBuffer, encoding: Int, value: Float) {
            val v = value.coerceIn(-1f, 1f)
            when (encoding) {
                C.ENCODING_PCM_16BIT -> {
                    val sample = kotlin.math.round(v * 32767f).toInt().coerceIn(-32768, 32767)
                    dst.putShort(sample.toShort())
                }
                C.ENCODING_PCM_24BIT -> {
                    val sample = kotlin.math.round(v * 8388607.0).toLong().coerceIn(-8388608L, 8388607L).toInt()
                    dst.put(sample.toByte())
                    dst.put((sample shr 8).toByte())
                    dst.put((sample shr 16).toByte())
                }
                C.ENCODING_PCM_32BIT -> {
                    val sample = kotlin.math.round(v * 2147483647.0).toLong()
                        .coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong()).toInt()
                    dst.putInt(sample)
                }
                C.ENCODING_PCM_FLOAT -> dst.putFloat(v)
            }
        }

        private fun convertSamplesForDirectDepth(
            src: ByteBuffer,
            dst: ByteBuffer,
            sampleCount: Int,
            srcEncoding: Int,
            dstEncoding: Int,
        ) {
            when {
                srcEncoding == C.ENCODING_PCM_16BIT && dstEncoding == C.ENCODING_PCM_24BIT -> {
                    for (i in 0 until sampleCount) {
                        val s = src.short.toInt()
                        dst.put(0)
                        dst.put((s and 0xFF).toByte())
                        dst.put(((s shr 8) and 0xFF).toByte())
                    }
                }
                srcEncoding == C.ENCODING_PCM_16BIT && dstEncoding == C.ENCODING_PCM_32BIT -> {
                    for (i in 0 until sampleCount) {
                        dst.putInt(src.short.toInt() shl 16)
                    }
                }
                srcEncoding == C.ENCODING_PCM_24BIT && dstEncoding == C.ENCODING_PCM_32BIT -> {
                    for (i in 0 until sampleCount) {
                        val b0 = src.get()
                        val b1 = src.get()
                        val b2 = src.get()
                        dst.put(0)
                        dst.put(b0)
                        dst.put(b1)
                        dst.put(b2)
                    }
                }
                srcEncoding == C.ENCODING_PCM_FLOAT && dstEncoding == C.ENCODING_PCM_32BIT -> {
                    for (i in 0 until sampleCount) {
                        val v = src.float.let { if (it.isFinite()) it.coerceIn(-1f, 1f) else 0f }
                        val scaled = kotlin.math.round(v.toDouble() * 2147483648.0).toLong()
                            .coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong()).toInt()
                        dst.putInt(scaled)
                    }
                }
                srcEncoding == C.ENCODING_PCM_FLOAT && dstEncoding == C.ENCODING_PCM_24BIT -> {
                    for (i in 0 until sampleCount) {
                        val v = src.float.let { if (it.isFinite()) it.coerceIn(-1f, 1f) else 0f }
                        val scaled = kotlin.math.round(v.toDouble() * 8388608.0).toLong()
                            .coerceIn(-8388608L, 8388607L).toInt()
                        dst.put((scaled and 0xFF).toByte())
                        dst.put(((scaled shr 8) and 0xFF).toByte())
                        dst.put(((scaled shr 16) and 0xFF).toByte())
                    }
                }
                else -> {
                    val srcBytes = pcmSampleBytes(srcEncoding)
                    var pos = src.position()
                    for (i in 0 until sampleCount) {
                        writeNormalizedSample(dst, dstEncoding, readNormalizedSample(src, pos, srcEncoding))
                        pos += srcBytes
                    }
                }
            }
        }
    }
}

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

package com.lastwave.app.playback

import android.util.Log
import com.lastwave.app.data.local.EQ_MAX_GAIN_DB
import com.lastwave.app.data.local.EqualizerPreferences
import com.lastwave.app.data.local.ReverbSettings
import com.lastwave.app.data.sound.ActiveSound
import com.lastwave.app.data.sound.SoundModules
import com.lastwave.app.data.local.SettingsPreferences
import java.io.Closeable
import java.nio.ByteBuffer
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

enum class NativePcmEncoding(internal val nativeValue: Int, internal val bytesPerSample: Int) {
    PCM_I16(0, 2),
    PCM_I24_PACKED(1, 3),
    PCM_I32(2, 4),
    PCM_FLOAT(3, 4),
}

/**
 * Process-wide owner of the C++17 DSP/Oboe engine. Normal app playback enters
 * through [NativeProcessingAudioSink] as decoded Float32 PCM. When Oboe cannot
 * open, the same native DSP feeds the platform AudioTrack compatibility path.
 */
@Singleton
class NativeAudioEngine @Inject constructor(
    settingsPreferences: SettingsPreferences,
    equalizerPreferences: EqualizerPreferences,
    soundModules: SoundModules,
    applicationScope: CoroutineScope,
) : Closeable {
    private val handleLock = Any()
    private val soundLock = Any()
    private var playingSound: FloatArray? = null
    @Volatile
    private var nativeHandle = if (libraryLoaded) {
        try {
            nativeCreate()
        } catch (error: LinkageError) {
            Log.e(TAG, "Native audio engine is unavailable; using Android audio", error)
            0L
        }
    } else {
        0L
    }

    val isAvailable: Boolean
        get() = nativeHandle != 0L

    /** System audio-effects mode: while true the engine holds a flat feed
     *  and ignores pref-driven DSP pushes (they resume on restore). Set by
     *  the player, which re-pushes user prefs when the mode ends. */
    @Volatile var systemFlattened = false

    init {
        if (isAvailable) {
            applicationScope.launch(Dispatchers.Default) {
                settingsPreferences.settings
                    .map { it.isStudioMasterClarityEnabled }
                    .distinctUntilChanged()
                    .collect { if (!systemFlattened) setStudioMasterClarity(it) }
            }
            applicationScope.launch(Dispatchers.Default) {
                settingsPreferences.settings
                    .map { it.clarityPreset }
                    .distinctUntilChanged()
                    .collect { if (!systemFlattened) setClarityPreset(ClarityPresets.fromIndex(it)) }
            }
            applicationScope.launch(Dispatchers.Default) {
                settingsPreferences.settings
                    .map { it.clarityAtmosBypass }
                    .distinctUntilChanged()
                    .collect { if (!systemFlattened) setClarityAtmosBypass(it) }
            }
            applicationScope.launch(Dispatchers.Default) {
                equalizerPreferences.reverb.collect(::setReverb)
            }
            applicationScope.launch(Dispatchers.Default) {
                soundModules.active.collect(::setSound)
            }
            applicationScope.launch(Dispatchers.Default) {
                equalizerPreferences.settings.collect { settings ->
                    if (!systemFlattened) setEqualizer(settings.enabled, settings.gainsDb.toFloatArray())
                }
            }
        }
    }

    /** Opens a stereo Float32 Oboe output stream. Zero asks Android for its native rate. */
    fun start(preferredOutputSampleRate: Int = 0): Boolean =
        withHandle(false) { nativeStart(it, preferredOutputSampleRate.coerceAtLeast(0)) }

    fun stop() {
        withHandle(Unit) { nativeStop(it) }
    }

    /** True while an Oboe stream is open; callers can reuse it without a reopen pop. */
    val isRunning: Boolean
        get() = withHandle(false, ::nativeIsRunning)

    /**
     * Drops queued output and resets fade/prebuffer state while keeping the
     * stream open. Seeks and track transitions reuse this instead of a full
     * stop/start cycle, which is audible as a click on several OEM stacks.
     */
    fun flushOutput() {
        withHandle(Unit) { nativeFlushOutput(it) }
    }

    internal fun setPlaying(playing: Boolean) {
        withHandle(Unit) { nativeSetPlaying(it, playing) }
    }

    internal fun setOutputVolume(volume: Float) {
        withHandle(Unit) { nativeSetOutputVolume(it, volume.coerceIn(0f, 1f)) }
    }

    /** Thread-safe; native DSP crossfades wet/dry over exactly 50 ms.
     *  Dropped while [systemFlattened] — external effects own the feed. */
    fun setStudioMasterClarity(enabled: Boolean) {
        if (systemFlattened) return
        withHandle(Unit) { nativeSetStudioMasterClarity(it, enabled) }
    }

    /** Thread-safe; completely bypasses all native DSP for bit-exact output. */
    fun setBitPerfect(enabled: Boolean) {
        withHandle(Unit) { nativeSetBitPerfect(it, enabled) }
    }

    /**
     * Read-back of the actual native bypass state (both DSP instances).
     * Lets callers separate bitPerfectRequested from bitPerfectActuallyActive:
     * false when the engine is unavailable or the flag never landed.
     */
    fun isBitPerfectActive(): Boolean =
        withHandle(false, ::nativeIsBitPerfect)

    /** Updates the native 15-band EQ; its gains are smoothed in C++.
     *  Dropped while [systemFlattened] — external effects own the feed. */
    fun setEqualizer(enabled: Boolean, gainsDb: FloatArray) {
        if (systemFlattened) return
        require(gainsDb.size == EQUALIZER_BAND_COUNT) { "Expected 15 equalizer bands" }
        val safeGains = FloatArray(gainsDb.size) { index ->
            val gain = gainsDb[index]
            if (gain.isFinite()) gain.coerceIn(-EQ_MAX_GAIN_DB, EQ_MAX_GAIN_DB) else 0f
        }
        withHandle(Unit) { nativeSetEqualizer(it, enabled, safeGains) }
    }

    /** Thread-safe; faded in and out in C++, and silent in Bit-Perfect.
     *  Dropped while [systemFlattened] — external effects own the feed. */
    fun setReverb(reverb: ReverbSettings) {
        if (systemFlattened) return
        withHandle(Unit) { nativeSetReverb(it, reverb.type.ordinal, if (reverb.enabled) reverb.amount else 0f) }
    }

    /**
     * Plays a sound module, or none for null; fades over in C++. When it is
     * the one already playing only its controls move, smoothed in C++.
     * Dropped while [systemFlattened] — external effects own the feed.
     */
    fun setSound(sound: ActiveSound?) {
        if (systemFlattened) return
        synchronized(soundLock) {
            val program = sound?.spec?.program
            if (program !== playingSound) {
                playingSound = program
                val problem = withHandle(null) { nativeSetSoundModule(it, sound?.program()) }
                if (problem != null) Log.w(TAG, "Sound module ${sound?.spec?.id} was refused: $problem")
            } else {
                sound?.positions()?.forEachIndexed { index, position ->
                    withHandle(Unit) { nativeSetSoundKnob(it, index, position) }
                }
            }
        }
    }

    /** Why the engine would refuse [program], or null. */
    fun soundProblem(program: FloatArray): String? = withHandle(null) { nativeSoundProblem(program) }

    /** Where this engine's song is in a blend: how far gone, and how far it still has to come in. Both 0 otherwise. */
    fun setSoundBlend(leaving: Float, arriving: Float) {
        withHandle(Unit) { nativeSetSoundBlend(it, leaving, arriving) }
    }

    /** 3D needs one sound per ear, so on the phone's speaker it becomes a simple pan. */
    fun setSoundSpeaker(speaker: Boolean) {
        withHandle(Unit) { nativeSetSoundSpeaker(it, speaker) }
    }

    /** The phone could not keep up and the module switched itself off; the music plays on without it. */
    val isSoundModuleOverloaded: Boolean
        get() = withHandle(false, ::nativeIsSoundModuleOverloaded)

    /**
     * Clarity wet/dry mix in 0..1. Defaults to 1.0, which reproduces the
     * shipping curve sample-exactly; lower values blend toward dry.
     * Thread-safe; smoothed on the native 50 ms ramp.
     */
    fun setClarityWet(wet: Float) {
        if (systemFlattened) return
        withHandle(Unit) { nativeSetClarityWet(it, wet.coerceIn(0f, 1f)) }
    }

    /** Per-stage clarity trims in dB ([ClarityPresets.TRIM_COUNT] stages, +-12 dB). */
    fun setClarityTrims(trimsDb: FloatArray) {
        if (systemFlattened) return
        require(trimsDb.size == ClarityPresets.TRIM_COUNT) { "Expected 8 clarity trims" }
        val safeTrims = FloatArray(trimsDb.size) { index ->
            val trim = trimsDb[index]
            if (trim.isFinite()) trim.coerceIn(-CLARITY_TRIM_MAX_DB, CLARITY_TRIM_MAX_DB) else 0f
        }
        withHandle(Unit) { nativeSetClarityTrims(it, safeTrims) }
    }

    /** Applies a [ClarityPreset] by index; see [ClarityPresets] for the trim data. */
    fun setClarityPreset(preset: ClarityPreset) {
        if (systemFlattened) return
        withHandle(Unit) { nativeSetClarityPreset(it, preset.index) }
    }

    /**
     * Atmos-aware bypass: while true the native clarity chain fully bypasses
     * (multichannel-safe), independent of the on/off toggle.
     */
    fun setClarityAtmosBypass(bypass: Boolean) {
        if (systemFlattened) return
        withHandle(Unit) { nativeSetClarityAtmosBypass(it, bypass) }
    }

    internal fun configureMediaProcessor(
        inputSampleRate: Int,
        outputSampleRate: Int,
        channelCount: Int,
    ): Boolean {
        require(inputSampleRate > 0 && outputSampleRate > 0)
        require(channelCount in 1..2)
        return withHandle(false) {
            nativeConfigureMediaProcessor(it, inputSampleRate, outputSampleRate, channelCount)
        }
    }

    /** Processes decoded Media3 PCM into an interleaved direct Float32 buffer. */
    internal fun processMediaPcm(
        input: ByteBuffer,
        inputByteOffset: Int,
        output: ByteBuffer,
        outputByteOffset: Int,
        frameCount: Int,
        encoding: NativePcmEncoding,
        channelCount: Int,
    ): Int {
        require(input.isDirect && output.isDirect) { "Native PCM buffers must be direct" }
        return withHandle(-1) { handle ->
            nativeProcessMediaPcm(
                handle,
                input,
                inputByteOffset,
                output,
                outputByteOffset,
                frameCount,
                encoding.nativeValue,
                channelCount,
            )
        }
    }

    internal fun flushMediaProcessor(output: ByteBuffer, channelCount: Int): Int {
        require(output.isDirect)
        return withHandle(-1) {
            nativeFlushMediaProcessor(it, output, output.position(), channelCount)
        }
    }

    internal fun resetMediaProcessor() {
        withHandle(Unit) { nativeResetMediaProcessor(it) }
    }

    /**
     * Enqueues little-endian mono/stereo PCM from a direct [ByteBuffer]. Returns
     * input frames accepted. A short return means the producer must retry the
     * unconsumed frames after Oboe frees ring-buffer space.
     */
    fun writePcm(
        buffer: ByteBuffer,
        frameCount: Int,
        encoding: NativePcmEncoding,
        inputSampleRate: Int,
        inputChannelCount: Int,
    ): Int {
        require(buffer.isDirect) { "NativeAudioEngine requires a direct ByteBuffer" }
        require(inputChannelCount == 1 || inputChannelCount == 2) {
            "Only mono or stereo PCM is supported"
        }
        require(inputSampleRate > 0) { "inputSampleRate must be positive" }
        require(frameCount >= 0) { "frameCount must not be negative" }
        val requiredBytes = frameCount.toLong() * inputChannelCount * encoding.bytesPerSample
        require(requiredBytes <= buffer.remaining().toLong()) { "PCM buffer is too small" }
        if (frameCount == 0) return 0

        val accepted = withHandle(0) { handle ->
            nativeWritePcm(
                handle,
                buffer,
                buffer.position(),
                frameCount,
                encoding.nativeValue,
                inputSampleRate,
                inputChannelCount,
            )
        }
        if (accepted > 0) {
            buffer.position(buffer.position() + accepted * inputChannelCount * encoding.bytesPerSample)
        }
        return accepted
    }

    /** Enqueues Float32 PCM already processed at the active Oboe sample rate. */
    internal fun writeProcessedPcm(
        buffer: ByteBuffer,
        frameCount: Int,
        inputSampleRate: Int,
        inputChannelCount: Int,
    ): Int {
        require(buffer.isDirect) { "Processed PCM must use a direct ByteBuffer" }
        require(inputChannelCount in 1..2)
        require(inputSampleRate > 0)
        require(frameCount >= 0)
        val requiredBytes = frameCount.toLong() * inputChannelCount * Float.SIZE_BYTES
        require(requiredBytes <= buffer.remaining().toLong()) { "Processed PCM buffer is too small" }
        if (frameCount == 0) return 0

        val accepted = withHandle(0) { handle ->
            nativeWriteProcessedPcm(
                handle,
                buffer,
                buffer.position(),
                frameCount,
                inputSampleRate,
                inputChannelCount,
            )
        }
        if (accepted > 0) {
            buffer.position(
                buffer.position() + accepted * inputChannelCount * Float.SIZE_BYTES,
            )
        }
        return accepted
    }

    /** Drains libsoxr's delayed sinc tail at end-of-stream. */
    fun flushResampler() {
        withHandle(Unit) { nativeFlushResampler(it) }
    }

    val outputSampleRate: Int
        get() = withHandle(0, ::nativeOutputSampleRate)

    /** The rate requested when opening the current stream (0 = let Android choose). */
    val requestedSampleRate: Int
        get() = withHandle(0, ::nativeRequestedSampleRate)

    val bufferedFrames: Long
        get() = withHandle(0L, ::nativeBufferedFrames)

    val renderedFrames: Long
        get() = withHandle(0L, ::nativeRenderedFrames)

    val underrunCount: Long
        get() = withHandle(0L, ::nativeUnderrunCount)

    /** Streams opened since process start — cumulative across stop/start cycles. */
    val streamOpenCount: Long
        get() = withHandle(0L, ::nativeStreamOpenCount)

    /** Fatal stream errors that triggered an automatic in-place rebuild. */
    val streamRestartCount: Long
        get() = withHandle(0L, ::nativeStreamRestartCount)

    /** Times the device substituted a different rate than requested. */
    val rateAdaptationCount: Long
        get() = withHandle(0L, ::nativeRateAdaptationCount)

    override fun close() {
        synchronized(handleLock) {
            val handle = nativeHandle
            nativeHandle = 0L
            if (handle != 0L) {
                try {
                    nativeDestroy(handle)
                } catch (error: LinkageError) {
                    Log.e(TAG, "Could not release native audio engine", error)
                }
            }
        }
    }

    private inline fun <T> withHandle(fallback: T, block: (Long) -> T): T {
        return synchronized(handleLock) {
            val handle = nativeHandle
            if (handle == 0L) {
                fallback
            } else {
                try {
                    block(handle)
                } catch (error: LinkageError) {
                    // A stale/split APK can load the library yet still miss an
                    // individual JNI symbol. Disable native processing for the
                    // rest of this process instead of crashing playback/UI.
                    nativeHandle = 0L
                    Log.e(TAG, "Native audio call failed; falling back to Android audio", error)
                    fallback
                }
            }
        }
    }

    private external fun nativeCreate(): Long
    private external fun nativeDestroy(handle: Long)
    private external fun nativeStart(handle: Long, preferredOutputSampleRate: Int): Boolean
    private external fun nativeStop(handle: Long)
    private external fun nativeIsRunning(handle: Long): Boolean
    private external fun nativeFlushOutput(handle: Long)
    private external fun nativeSetPlaying(handle: Long, playing: Boolean)
    private external fun nativeSetOutputVolume(handle: Long, volume: Float)
    private external fun nativeSetStudioMasterClarity(handle: Long, enabled: Boolean)
    private external fun nativeSetBitPerfect(handle: Long, enabled: Boolean)
    private external fun nativeIsBitPerfect(handle: Long): Boolean
    private external fun nativeSetEqualizer(handle: Long, enabled: Boolean, gainsDb: FloatArray)
    private external fun nativeSetReverb(handle: Long, type: Int, amount: Float)
    private external fun nativeSetSoundModule(handle: Long, program: FloatArray?): String?
    private external fun nativeSetSoundKnob(handle: Long, index: Int, position: Float)
    private external fun nativeSetSoundBlend(handle: Long, leaving: Float, arriving: Float)
    private external fun nativeSetSoundSpeaker(handle: Long, speaker: Boolean)
    private external fun nativeSoundProblem(program: FloatArray): String?
    private external fun nativeIsSoundModuleOverloaded(handle: Long): Boolean
    private external fun nativeSetClarityWet(handle: Long, wet: Float)
    private external fun nativeSetClarityTrims(handle: Long, trimsDb: FloatArray)
    private external fun nativeSetClarityPreset(handle: Long, preset: Int)
    private external fun nativeSetClarityAtmosBypass(handle: Long, bypass: Boolean)
    private external fun nativeConfigureMediaProcessor(
        handle: Long,
        inputSampleRate: Int,
        outputSampleRate: Int,
        channelCount: Int,
    ): Boolean
    private external fun nativeProcessMediaPcm(
        handle: Long,
        input: ByteBuffer,
        inputByteOffset: Int,
        output: ByteBuffer,
        outputByteOffset: Int,
        frameCount: Int,
        encoding: Int,
        channelCount: Int,
    ): Int
    private external fun nativeFlushMediaProcessor(
        handle: Long,
        output: ByteBuffer,
        outputByteOffset: Int,
        channelCount: Int,
    ): Int
    private external fun nativeResetMediaProcessor(handle: Long)
    private external fun nativeWritePcm(
        handle: Long,
        buffer: ByteBuffer,
        byteOffset: Int,
        frameCount: Int,
        encoding: Int,
        inputSampleRate: Int,
        inputChannelCount: Int,
    ): Int
    private external fun nativeWriteProcessedPcm(
        handle: Long,
        buffer: ByteBuffer,
        byteOffset: Int,
        frameCount: Int,
        inputSampleRate: Int,
        inputChannelCount: Int,
    ): Int
    private external fun nativeFlushResampler(handle: Long)
    private external fun nativeOutputSampleRate(handle: Long): Int
    private external fun nativeRequestedSampleRate(handle: Long): Int
    private external fun nativeBufferedFrames(handle: Long): Long
    private external fun nativeUnderrunCount(handle: Long): Long
    private external fun nativeRenderedFrames(handle: Long): Long
    private external fun nativeStreamOpenCount(handle: Long): Long
    private external fun nativeStreamRestartCount(handle: Long): Long
    private external fun nativeRateAdaptationCount(handle: Long): Long

    companion object {
        const val TAG = "NativeAudioEngine"
        const val EQUALIZER_BAND_COUNT = 15
        const val CLARITY_TRIM_MAX_DB = 12f

        val libraryLoaded = try {
            System.loadLibrary("lastwave_audio")
            true
        } catch (error: LinkageError) {
            Log.e(TAG, "Could not load native audio library", error)
            false
        } catch (error: SecurityException) {
            Log.e(TAG, "Native audio loading was blocked", error)
            false
        }
    }
}

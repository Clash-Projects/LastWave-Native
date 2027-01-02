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

import android.content.Context
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbManager
import android.media.AudioManager
import android.os.Process
import android.os.SystemClock
import android.util.Log
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import com.decent.usbaudio.UsbAudioDevice
import com.decent.usbaudio.UsbAudioStream
import com.lastwave.app.playback.usb.UsbExclusivePrefs
import dagger.hilt.android.qualifiers.ApplicationContext
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.inject.Inject
import javax.inject.Singleton

/**
 * LastWave session around the decent-player usbdevfs driver (MIT).
 *
 * PCM goes to isochronous URBs. AudioFlinger never sees the stream.
 *
 * Listening level comes from STREAM_MUSIC (volume keys). A Feature Unit that
 * changes GET_CUR keeps PCM untouched; otherwise PCM is software-scaled.
 * The gold clock check is the DAC GET_CUR rate, not a successful open.
 */
@Singleton
class ExclusiveUsbOutput @Inject constructor(
    @ApplicationContext context: Context,
) {
    private val appContext = context.applicationContext
    private val configLock = Any()
    private val lifecycleGen = java.util.concurrent.atomic.AtomicLong(0L)
    private val teardownPendingCount = java.util.concurrent.atomic.AtomicInteger(0)
    @Volatile private var teardownQueuedAtMs = 0L
    @Volatile private var lastReleasedAtMs = 0L
    private val lifecycleExecutor = java.util.concurrent.Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "ExclusiveUsbLifecycle").apply { isDaemon = true }
    }

    @Volatile private var wanted = false
    @Volatile private var active = false
    @Volatile private var clockMatched = false
    @Volatile private var configuredRateHz = 0
    @Volatile private var lastHardwareRate = 0
    @Volatile private var isDsdStream = false
    @Volatile private var focusGain = 1f

    // Lazy: Hilt builds this on the main thread during service onCreate.
    private val usbAudio by lazy { UsbAudioDevice.getInstance(appContext) }
    private var stream: UsbAudioStream? = null
    @Volatile private var bufferDurationMs = UsbExclusivePrefs.DEFAULT_BUFFER_MS
    private val pcmLock = Object()
    private val pcmQueue = ArrayDeque<QueuedPcm>()
    // Arrays the writer has finished with (guarded by pcmLock). Media3 hands over
    // equal-sized chunks, so steady playback reuses these instead of allocating
    // a new array per chunk. The native write copies and releases them in-call.
    private val spareFloats = ArrayDeque<FloatArray>()
    private val spareBytes = ArrayDeque<ByteArray>()
    @Volatile private var queuedBytes = 0
    @Volatile private var flushRequested = false
    @Volatile private var eosQueued = false
    @Volatile private var writerStop = false
    private var writer: Thread? = null
    private var connection: UsbDeviceConnection? = null
    private var sourceEncoding = 0
    private var activeWireBits = 0
    private var activeChannels = 2
    /** Gain applied to the previous chunk; volume changes ramp from it. */
    @Volatile private var lastPcmGain = 1f
    private val swDither = TriangularDither()
    private val signalMeter = PcmSignalMeter()
    private var useFloatWrite = false
    @Volatile private var startMediaTimeUs = 0L
    @Volatile private var startMediaTimeNeedsInit = true
    @Volatile private var mediaTimeBaseFrames = 0L
    @Volatile private var lastWriteElapsedMs = 0L
    @Volatile private var writingInProgress = false
    @Volatile private var paused = false
    private var clockRechecked = false
    /** Last exclusive open failure, for the signal-path dialog. Cleared on
     *  the next successful start so a stale reason never shows. */
    @Volatile var lastFailureReason: String? = null
        private set
    @Volatile private var lastFailureDefinitive = false
    @Volatile private var lastClockWatchdogMs = 0L
    private var clockMismatchTicks = 0

    private val sessionBlockedDevices = java.util.concurrent.ConcurrentHashMap<String, String>()
    @Volatile private var currentDeviceKey: String? = null
    @Volatile private var sessionSummary: String = ""

    private val volumePrefs by lazy {
        appContext.getSharedPreferences("lastwave_exclusive_usb", Context.MODE_PRIVATE)
    }
    private val volumeController = UsbVolumeController(
        appContext = appContext,
        executor = lifecycleExecutor,
        tag = TAG,
        isActiveProvider = { wanted && active },
    )
    private val stateLock get() = volumeController.stateLock

    init {
        lifecycleExecutor.execute { clearBlockedDevices() }
    }

    fun setWanted(enabled: Boolean, onClosed: (() -> Unit)? = null) {
        if (!enabled) {
            val wasWanted = wanted
            wanted = false
            if (!wasWanted && !active && onClosed == null) return
            scheduleTeardown(onClosed)
            return
        }
        val wasWanted = wanted
        lifecycleGen.incrementAndGet()
        wanted = true
        if (!wasWanted) clearBlockedDevices()
        lifecycleExecutor.execute {
            if (!wanted) return@execute
            synchronized(stateLock) {
                volumeController.ensureObserverLocked()
                volumeController.syncListeningGainLocked()
            }
        }
    }

    private fun scheduleTeardown(onClosed: (() -> Unit)? = null) {
        enqueueTeardown(shouldTeardown = { !wanted }, onComplete = { if (!wanted) onClosed?.invoke() })
    }

    private fun enqueueTeardown(
        shouldTeardown: () -> Boolean,
        onComplete: (() -> Unit)? = null,
    ) {
        teardownQueuedAtMs = SystemClock.elapsedRealtime()
        teardownPendingCount.incrementAndGet()
        lifecycleExecutor.execute {
            try {
                synchronized(configLock) {
                    if (shouldTeardown()) {
                        teardownLocked(closeDevice = true)
                    }
                }
            } finally {
                teardownPendingCount.decrementAndGet()
            }
            onComplete?.let { runCatching { it() } }
        }
    }

    /** True while an off-thread USB teardown is actively draining/closing within [maxWaitMs]. */
    fun isAwaitingTeardown(maxWaitMs: Long = 2_500L): Boolean {
        if (teardownPendingCount.get() <= 0) return false
        val elapsed = SystemClock.elapsedRealtime() - teardownQueuedAtMs
        return elapsed in 0L until maxWaitMs
    }

    /** True briefly after releasing USB until Android re-enumerates the DAC output device. */
    fun isAwaitingHandback(usbOutputPresent: Boolean): Boolean {
        val releasedAt = lastReleasedAtMs
        val hold = shouldHoldHandback(releasedAt, SystemClock.elapsedRealtime(), usbOutputPresent)
        if (!hold && releasedAt != 0L) lastReleasedAtMs = 0L
        return hold
    }

    fun setBufferDuration(durationMs: Int) {
        bufferDurationMs = durationMs
    }

    fun isWanted(): Boolean = wanted

    fun canOpen(): Boolean {
        val manager = appContext.getSystemService(Context.USB_SERVICE) as? UsbManager ?: return false
        val device = manager.deviceList.values.firstOrNull { dev ->
            (0 until dev.interfaceCount).any {
                dev.getInterface(it).interfaceClass == UsbConstants.USB_CLASS_AUDIO
            }
        } ?: return false
        if (!manager.hasPermission(device)) return false
        return blockReasonFor(device.vendorId, device.productId) == null
    }

    fun wasLastFailureDefinitive(): Boolean = lastFailureDefinitive

    /**
     * Software (PCM-scaled) volume instead of the DAC's hardware Feature Unit.
     * Switching to software parks the hardware level at 0 dB first so the two
     * attenuations never stack. Switching back takes effect at the next start.
     */
    fun setForceSoftwareVolume(value: Boolean) = volumeController.setForceSoftwareVolume(value)

    fun isForceSoftwareVolume(): Boolean = volumeController.forceSoftwareVolume

    /**
     * The DAC owns listening volume; temporary audio-focus attenuation still applies.
     * No saved user gain or DAC hardware volume is changed.
     */
    fun setFixedBitPerfectVolume(value: Boolean) = volumeController.setFixedBitPerfectVolume(value)

    fun isFixedBitPerfectVolume(): Boolean = volumeController.fixedBitPerfectVolume

    /** True when the attached DAC exposes a usable hardware volume (even if not used). */
    fun hasHardwareVolumeControl(): Boolean = isActive() && volumeController.hasFeatureVolume()

    fun isActive(): Boolean = wanted && active

    fun isClockMatched(): Boolean = isActive() && clockMatched

    fun isClockFallbackActive(): Boolean = isActive() && currentFallbackNegotiated

    fun usesHardwareVolume(): Boolean = isActive() && volumeController.hardwareVolume

    /**
     * PCM software gain for exclusive output: the Media3 volume, times the
     * curved STREAM_MUSIC level when no Feature Unit carries it.
     * Keyed on [active] (not [isActive]) so queued audio keeps its attenuation
     * until [stopStreamLocked] finishes halting the writer.
     */
    fun softwareGain(): Float = when {
        isDsdStream || !active -> 1f
        volumeController.fixedBitPerfectVolume -> focusGain
        else -> volumeController.softwareGainValue * focusGain
    }

    fun setFocusGain(gain: Float) { focusGain = gain }

    fun isDsdActive(): Boolean = isActive() && isDsdStream

    fun currentRateHz(): Int = if (isActive()) configuredRateHz else 0

    fun activeWireBits(): Int = if (isActive()) activeWireBits else 0

    fun lastHardwareRateHz(): Int = lastHardwareRate

    fun supportedHardwareRatesHz(): List<Int> = cachedHwRatesHz

    @Volatile private var platformRatesHz: List<Int> = emptyList()
    @Volatile private var cachedHwRatesHz: List<Int> = emptyList()

    /** Platform-reported USB DAC rates (`AudioDeviceInfo.sampleRates`), used when descriptor queries are empty. */
    fun setPlatformSupportedRatesHz(rates: List<Int>) {
        platformRatesHz = rates.filter { it > 0 }.distinct()
    }

    fun framesWritten(): Long = stream?.framesWritten ?: 0L

    fun isPaused(): Boolean = paused

    /**
     * Pause/resume ISO writes without tearing down the USB session or
     * discarding already-decoded PCM in [pcmQueue]. [flush] clears the queue
     * on explicit seek/stop.
     */
    fun setPaused(value: Boolean) {
        val wasPaused = paused
        paused = value
        stream?.setPaused(value)
        if (value) {
            lastWriteElapsedMs = 0L
        } else if (wasPaused && active) {
            verifyClockWatchdog(force = true)
        }
        synchronized(pcmLock) {
            pcmLock.notifyAll()
        }
    }

    /** True while the isochronous stream is still accepting PCM. */
    fun isStreamAlive(): Boolean = isActive() && stream?.isAlive == true

    /**
     * True while PCM is actively queued/writing to the DAC or a USB write
     * completed within the last 750 ms. Prevents the UI seekbar from advancing
     * on wall-clock time when the USB pipeline is starved.
     */
    fun isStreamingAudio(): Boolean {
        if (!isActive() || paused || stream?.isAlive != true) return false
        if (writingInProgress || queuedBytes > 0) return true
        val last = lastWriteElapsedMs
        return last > 0L && (SystemClock.elapsedRealtime() - last) in 0L..750L
    }

    /** Re-anchor the Media3 clock after an explicit seek. */
    fun noteSeek(positionUs: Long) {
        val timeUs = positionUs.coerceAtLeast(0L)
        val rate = configuredRateHz.coerceAtLeast(1)
        val targetFrames = timeUs * rate / C.MICROS_PER_SECOND
        Log.i(
            TAG,
            "seek timeUs=$timeUs targetFrames=$targetFrames rate=$rate " +
                "clock=${stream?.framesWritten} alive=${stream?.isAlive}",
        )
        synchronized(pcmLock) {
            mediaTimeBaseFrames = stream?.framesWritten ?: 0L
            startMediaTimeNeedsInit = true
            lastWriteElapsedMs = 0L
        }
    }

    fun syncListeningGain(explicitVol: Int? = null) = volumeController.syncListeningGain(explicitVol)

    /**
     * Opens the exclusive stream. [rateOverrideHz] carries a same-family
     * fallback rate (e.g. 44.1 kHz for an 88.2 kHz source) when the DAC
     * descriptor lacks the source rate: the stream opens at the supported
     * rate and the caller feeds already-converted PCM. Null keeps the
     * native source-rate behavior. The clock check below compares against
     * the actually-requested rate either way.
     */
    fun configure(
        format: Format,
        rateOverrideHz: Int? = null,
        bitDepthHint: Int? = null,
        isDsd: Boolean = false,
    ): Boolean {
        if (!wanted) return false
        if (format.sampleMimeType != MimeTypes.AUDIO_RAW ||
            format.sampleRate <= 0 ||
            format.channelCount !in 1..MAX_CHANNELS
        ) {
            lastFailureDefinitive = true
            return false
        }
        val targetRate = rateOverrideHz?.takeIf { it > 0 } ?: format.sampleRate
        val floatSource = format.pcmEncoding == C.ENCODING_PCM_FLOAT || rateOverrideHz != null
        val sourceBits = sourceBitDepth(format.pcmEncoding)
        if (!floatSource && sourceBits == 0) return false
        val resolvedBits = resolveWireBits(sourceBits, bitDepthHint, rateOverrideHz != null)
        synchronized(configLock) {
            if (!wanted) return false
            return runCatching {
                // Converted fallback PCM always arrives as Float32 from the
                // app resampler (same rule as float decoder output: 24-bit
                // alt). Native sources keep their own packing.
                configureLocked(
                    targetRate,
                    format.channelCount,
                    resolvedBits,
                    floatSource,
                    if (rateOverrideHz != null) C.ENCODING_PCM_FLOAT else format.pcmEncoding,
                    rateOverrideHz,
                    isDsd,
                )
            }.onFailure { error ->
                Log.w(TAG, "Exclusive USB configure failed", error)
                teardownLocked(closeDevice = true)
            }.getOrDefault(false)
        }
    }

    fun write(
        buffer: ByteBuffer,
        presentationTimeUs: Long,
        isFloatBuffer: Boolean = useFloatWrite,
    ): Boolean {
        if (!buffer.hasRemaining()) return true
        if (paused) return false
        val running = stream
        if (!wanted || !active || running == null || !running.isAlive) return false
        val size = buffer.remaining()
        // Full queue means "try again", like AudioTrack. Blocking here holds
        // ExoPlayer's playback thread, and that thread is what loads the next
        // network bytes. A forward seek then plays the buffered couple of
        // seconds and sticks on the loading spinner.
        synchronized(pcmLock) {
            if (queuedBytes > 0 && queuedBytes + size > MAX_QUEUED_BYTES) return false
        }
        if (startMediaTimeNeedsInit) {
            mediaTimeBaseFrames = running.framesWritten
            startMediaTimeUs = presentationTimeUs.coerceAtLeast(0L)
            startMediaTimeNeedsInit = false
        }
        recheckClockLocked()
        // Queued unscaled: gain is applied by the writer as each chunk leaves
        // the queue, so a volume change is heard now, not ~3 s of queue later.
        val chunk = if (isFloatBuffer) {
            val count = size / Float.SIZE_BYTES
            val floats = synchronized(pcmLock) { spareFloats.removeFirstOrNull() }
                ?.takeIf { it.size == count } ?: FloatArray(count)
            buffer.order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer().get(floats)
            buffer.position(buffer.limit())
            QueuedPcm(floats, null, 0, size)
        } else {
            val encoding = writeRawEncoding(sourceEncoding)
            if (encoding < 0) return false
            val bytes = synchronized(pcmLock) { spareBytes.removeFirstOrNull() }
                ?.takeIf { it.size == size } ?: ByteArray(size)
            buffer.get(bytes)
            QueuedPcm(null, bytes, encoding, size)
        }
        synchronized(pcmLock) {
            if (writerStop) return false
            pcmQueue.addLast(chunk)
            queuedBytes += size
            pcmLock.notifyAll()
        }
        return true
    }

    fun getCurrentPositionUs(): Long {
        val running = stream ?: return androidx.media3.exoplayer.audio.AudioSink.CURRENT_POSITION_NOT_SET
        if (!active || configuredRateHz <= 0 || startMediaTimeNeedsInit) {
            return androidx.media3.exoplayer.audio.AudioSink.CURRENT_POSITION_NOT_SET
        }
        val frames = (running.framesWritten - mediaTimeBaseFrames).coerceAtLeast(0L)
        return startMediaTimeUs + frames * C.MICROS_PER_SECOND / configuredRateHz
    }

    /**
     * Writes are blocking and consume the Media3 buffer. Reporting "pending"
     * while the ISO stream is merely alive makes ExoPlayer wait to drain an
     * AudioTrack that does not exist — next-track / seek stalls for seconds.
     */
    /**
     * ExoPlayer treats "no pending data" as "the sink is idle" and drops to
     * BUFFERING between DASH chunks. While exclusive USB is playing, the
     * isochronous pipeline is that pending audio.
     */
    fun hasPendingData(): Boolean =
        active && (queuedBytes > 0 || (!paused && stream?.isAlive == true))

    /** True while unplayed PCM still sits in the Kotlin queue, native FIFO, or in-flight URBs. */
    /** Queues an end-of-stream marker so the worker pads and drains the final partial URB. */
    fun drainEndOfStream() {
        if (!active || stream?.isAlive != true) return
        synchronized(pcmLock) {
            if (writerStop) return
            eosQueued = true
            pcmQueue.addLast(EOS_MARKER)
            pcmLock.notifyAll()
        }
    }

    fun hasQueuedAudio(): Boolean {
        if (!active) return false
        val running = stream ?: return false
        if (!running.isAlive) return false
        return queuedBytes > 0 || writingInProgress || eosQueued || running.hasQueuedData
    }

    fun flush() {
        synchronized(pcmLock) {
            pcmQueue.clear()
            queuedBytes = 0
            flushRequested = true
            eosQueued = false
            lastWriteElapsedMs = 0L
            mediaTimeBaseFrames = stream?.framesWritten ?: 0L
            startMediaTimeNeedsInit = true
            // Seek only flushes the sink. ExoPlayer does not call play()
            // again, so a pause flag left set here means every later buffer
            // is refused and the DAC stays silent while the bar moves on.
            paused = false
            stream?.setPaused(false)
            pcmLock.notifyAll()
        }
    }

    /**
     * Restarts a stopped stream without losing the current media position.
     * [UsbAudioStream.start] resets the native frame counter to 0, so preserve
     * elapsed playback inside [startMediaTimeUs] before rebasing.
     */
    fun restartIfStopped(): Boolean {
        val running = stream ?: return false
        if (!active) return false
        if (running.isAlive) return false
        val rate = configuredRateHz
        val framesBeforeStart = running.framesWritten
        if (!running.start()) return false
        synchronized(pcmLock) {
            paused = false
            running.setPaused(false)
            startMediaTimeUs = restartClockStartUs(
                startMediaTimeUs = startMediaTimeUs,
                startMediaTimeNeedsInit = startMediaTimeNeedsInit,
                rateHz = rate,
                framesBeforeStart = framesBeforeStart,
                mediaTimeBaseFrames = mediaTimeBaseFrames,
            )
            mediaTimeBaseFrames = running.framesWritten
        }
        Log.i(TAG, "seek rearmed clock=${running.framesWritten} startUs=$startMediaTimeUs")
        return true
    }

    fun handleDiscontinuity() {
        // A DASH segment boundary is not a seek. Resetting the sink clock
        // here made ExoPlayer wait forever after the first ~5s chunk
        // ("keeps loading") while the DAC had already stopped.
    }

    /**
     * ExoPlayer sink reset between items. Keep the USB session so the next
     * configure can reuse the stream instead of closeDevice + Feature Unit
     * re-probe (seconds of control-transfer timeouts).
     */
    fun prepareForNextItem() {
        synchronized(pcmLock) {
            pcmQueue.clear()
            queuedBytes = 0
            flushRequested = true
            eosQueued = false
            paused = false
            stream?.setPaused(false)
            pcmLock.notifyAll()
        }
        startMediaTimeNeedsInit = true
        startMediaTimeUs = 0L
        currentFallbackNegotiated = false
        mediaTimeBaseFrames = stream?.framesWritten ?: 0L
    }

    fun reset() {
        synchronized(configLock) {
            teardownLocked(closeDevice = true)
        }
    }

    /**
     * Schedules a non-blocking teardown on [lifecycleExecutor] for main-thread callers.
     * Skipped if a newer [setWanted] (`true`) occurred before execution unless [wanted] is false.
     */
    fun resetAsync() {
        if (!active && connection == null && stream == null) return
        if (!wanted && teardownPendingCount.get() > 0) return
        val gen = lifecycleGen.incrementAndGet()
        enqueueTeardown(shouldTeardown = { !wanted || lifecycleGen.get() == gen })
    }

    fun release() {
        wanted = false
        scheduleTeardown()
    }

    fun setVolume(volume: Float) = volumeController.setVolume(volume)

    private fun configureLocked(
        sampleRate: Int,
        channelCount: Int,
        sourceBits: Int,
        floatSource: Boolean,
        pcmEncoding: Int,
        rateOverrideHz: Int? = null,
        isDsd: Boolean = false,
    ): Boolean {
        val manager = appContext.getSystemService(Context.USB_SERVICE) as? UsbManager
            ?: return failLocked("USB host service unavailable")
        val usbDevice = manager.deviceList.values.firstOrNull { dev ->
            (0 until dev.interfaceCount).any {
                dev.getInterface(it).interfaceClass == UsbConstants.USB_CLASS_AUDIO
            }
        } ?: return failLocked("no USB audio device")
        if (!manager.hasPermission(usbDevice)) return failLocked("USB permission missing")
        blockReasonFor(usbDevice.vendorId, usbDevice.productId)?.let { reason ->
            return failLocked(
                "disabled for this DAC after a failed test ($reason) — turn USB Exclusive off and on to retry",
                definitive = true,
            )
        }
        val deviceKey = "${usbDevice.vendorId}:${usbDevice.productId}"

        val bits = if (sourceBits > 0) sourceBits else (if (floatSource) 24 else 16)
        val reuse = stream
        if (reuse != null &&
            reuse.isAlive &&
            writer?.isAlive == true &&
            currentDeviceKey == deviceKey &&
            configuredRateHz == sampleRate &&
            activeChannels == channelCount &&
            active &&
            sourceEncoding == pcmEncoding &&
            useFloatWrite == floatSource
        ) {
            val reported = runCatching { usbAudio.readSampleRate() }.getOrDefault(-1)
            if (reported <= 0 || reported == sampleRate) {
                if (reported > 0) {
                    lastHardwareRate = reported
                    clockMatched = rateOverrideHz == null
                }
                currentFallbackNegotiated = rateOverrideHz != null
                isDsdStream = isDsd
                lastClockWatchdogMs = SystemClock.elapsedRealtime()
                clockMismatchTicks = 0
                synchronized(stateLock) {
                    paused = false
                    startMediaTimeNeedsInit = true
                    mediaTimeBaseFrames = reuse.framesWritten
                    volumeController.ensureObserverLocked()
                    volumeController.syncListeningGainLocked()
                }
                return true
            }
            Log.w(TAG, "reuse rejected: DAC clock is ${reported}Hz, track needs ${sampleRate}Hz")
        }

        stopStreamLocked()
        // When switching sample rate/format on the same already-claimed DAC, keep the
        // existing UsbDeviceConnection open and park at alt=0 instead of closing and
        // churning snd-usb-audio (USBDEVFS_CONNECT -> USBDEVFS_DISCONNECT). If the
        // connection was closed (e.g. drain failure or different DAC), reopen cleanly.
        val reusingConnection = currentDeviceKey == deviceKey && usbAudio.isOpenFor(usbDevice)
        if (reusingConnection) {
            runCatching { usbAudio.setAltSetting(0) }
        } else {
            volumeController.clearFeatureVolume(parkUnity = true)
            usbAudio.closeDevice()
            cachedHwRatesHz = emptyList()
            connection = null
            waitForAndroidAudioIdle()
        }
        currentDeviceKey = deviceKey
        val info = usbAudio.openDevice(usbDevice)
            ?: return failLocked("openDevice failed" + (usbAudio.lastOpenError?.let { ": $it" } ?: ""))
        connection = info.connection
        val hwRates = if (isDsd) {
            cachedHwRatesHz = emptyList()
            usbAudio.queryRawSupportedSampleRates()
        } else {
            usbAudio.querySupportedSampleRates().also { cachedHwRatesHz = it }
        }
        val knownRates = hwRates.ifEmpty { platformRatesHz }

        var effectiveRate = sampleRate
        var effectiveBits = bits
        var effectiveFloatSource = floatSource
        var effectiveEncoding = pcmEncoding
        var autoNegotiatedFallback = rateOverrideHz != null

        // DoP (DSD over PCM) streams MUST NOT be sample-rate converted: resampling corrupts the
        // 0x05/0xFA marker bytes and 1-bit DSD payload.
        if (isDsd && knownRates.isNotEmpty() && effectiveRate !in knownRates) {
            return failLocked(
                "DAC hardware descriptor lacks ${effectiveRate}Hz for DoP (supports $knownRates)",
                definitive = true,
            )
        }

        // If the USB Clock Source / Format descriptors (or platform AudioDeviceInfo
        // fallback) report supported rates and the requested rate (e.g. 88.2 / 176.4 /
        // 192 / 384 kHz on a 96 kHz-max DAC) is missing, switch before opening the stream.
        if (!isDsd && rateOverrideHz == null && knownRates.isNotEmpty() && effectiveRate !in knownRates) {
            val fallback = selectExclusiveRateFallback(effectiveRate, knownRates)
            if (fallback != null && fallback != effectiveRate) {
                Log.i(
                    TAG,
                    "DAC hardware descriptor lacks ${effectiveRate}Hz (supports $knownRates); " +
                        "switching exclusive clock to ${fallback}Hz for soxr resampling",
                )
                effectiveRate = fallback
                effectiveBits = 24
                effectiveFloatSource = true
                effectiveEncoding = C.ENCODING_PCM_FLOAT
                autoNegotiatedFallback = true
            }
        }

        // 16-bit sources ride a 24-bit (or wider) alt when the DAC has one.
        // Padding is lossless, so bit-perfect playback at full volume is
        // unchanged, but software volume (and any other gain stage) is then
        // applied with 8 extra bits instead of re-quantizing to 16 bits,
        // which raised the noise floor into audible hiss on sensitive IEMs.
        val requestBits = if (effectiveBits in 1..16) 24 else effectiveBits
        var (alt, wireBits) = usbAudio.findAltSetting(requestBits, effectiveRate, channelCount)
        val isUac1 = usbAudio.currentUacVersion == 100
        // UAC1 programs SAMPLING_FREQ_CONTROL on the streaming endpoint itself, so it
        // must be sent after SET_INTERFACE activates the alt setting (not on alt=0).
        var rateSetBefore = if (isUac1) false else usbAudio.setSampleRate(effectiveRate)
        if (!usbAudio.setAltSetting(alt)) {
            val fallbackAlt = usbAudio.findAltSetting(24, effectiveRate, channelCount)
            if (fallbackAlt.first != alt && usbAudio.setAltSetting(fallbackAlt.first)) {
                alt = fallbackAlt.first
                wireBits = fallbackAlt.second
            } else {
                return failLocked("setAltSetting $alt failed", definitive = true)
            }
        }
        if (isUac1) {
            rateSetBefore = usbAudio.setSampleRate(effectiveRate)
        }
        var reported = usbAudio.readSampleRate()
        if (!rateSetBefore || (reported > 0 && reported != effectiveRate)) {
            rateSetBefore = usbAudio.setSampleRate(effectiveRate)
            reported = usbAudio.readSampleRate()
        }
        var settleTries = 0
        while (reported > 0 && reported != effectiveRate && settleTries < CLOCK_SETTLE_TRIES) {
            Thread.sleep(CLOCK_SETTLE_STEP_MS)
            reported = usbAudio.readSampleRate()
            settleTries++
        }

        // If the DAC's internal clock still rejected or clamped the requested rate
        // (e.g. reported 44.1 / 48 / 96 kHz when asked for 88.2 / 176.4 / 192 kHz),
        // fall back to a rate the DAC's internal clock actually locks to.
        if (reported > 0 && reported != effectiveRate) {
            if (isDsd) {
                return failLocked(
                    "DAC internal clock rejected DoP ${effectiveRate}Hz (reported ${reported}Hz)",
                    definitive = true,
                )
            }
            val candidates = (knownRates + reported).distinct()
            val candidateRate = selectExclusiveRateFallback(sampleRate, candidates) ?: reported
            Log.w(
                TAG,
                "DAC internal clock reported ${reported}Hz instead of ${effectiveRate}Hz; " +
                    "negotiating fallback clock ${candidateRate}Hz",
            )
            val candidateSet = if (candidateRate != reported) {
                usbAudio.setSampleRate(candidateRate)
            } else {
                true
            }
            val afterFallback = usbAudio.readSampleRate().takeIf { it > 0 } ?: candidateRate
            effectiveRate = if (candidateSet && afterFallback == candidateRate) {
                candidateRate
            } else {
                afterFallback
            }
            effectiveBits = 24
            effectiveFloatSource = true
            effectiveEncoding = C.ENCODING_PCM_FLOAT
            autoNegotiatedFallback = true
            val updatedAlt = usbAudio.findAltSetting(effectiveBits, effectiveRate, channelCount)
            if (updatedAlt.first != alt) {
                if (usbAudio.setAltSetting(updatedAlt.first)) {
                    alt = updatedAlt.first
                    wireBits = updatedAlt.second
                }
            }
            reported = usbAudio.readSampleRate()
        } else if (!isDsd && !rateSetBefore && reported <= 0 && effectiveRate > 96_000) {
            // DAC rejected SET_CUR and does not answer GET_CUR: step down through
            // lower playable rates so a 96 kHz-max DAC never gets an unclocked 192/384k stream.
            val lowerPool = (knownRates + listOf(96_000, 48_000, 44_100))
                .filter { it in 1 until effectiveRate }
                .distinct()
            var remaining = lowerPool
            while (remaining.isNotEmpty()) {
                val candidate = selectExclusiveRateFallback(effectiveRate, remaining) ?: break
                if (usbAudio.setSampleRate(candidate)) {
                    Log.w(
                        TAG,
                        "DAC rejected ${effectiveRate}Hz without GET_CUR; stepped clock down to ${candidate}Hz",
                    )
                    effectiveRate = candidate
                    effectiveBits = 24
                    effectiveFloatSource = true
                    effectiveEncoding = C.ENCODING_PCM_FLOAT
                    autoNegotiatedFallback = true
                    rateSetBefore = true
                    val updatedAlt = usbAudio.findAltSetting(effectiveBits, effectiveRate, channelCount)
                    if (updatedAlt.first != alt && usbAudio.setAltSetting(updatedAlt.first)) {
                        alt = updatedAlt.first
                        wireBits = updatedAlt.second
                    }
                    break
                }
                remaining = remaining.filter { it != candidate }
            }
        }

        val usbSpeed = UsbAudioStream.nativeUsbSpeed(info.fd)
        var selectedOut = findIsoOutEndpoint(usbDevice, info.interfaceId, alt)
            ?: return failLocked("alt $alt has no isochronous OUT endpoint", definitive = true)
        var maxPacket = isoPacketBytes(selectedOut.maxPacketSize)
        var dataInterval = selectedOut.interval.coerceAtLeast(1)

        // Never start a stream whose endpoint wMaxPacketSize is smaller than one
        // nominal packet at (effectiveRate, wireBits): native submitPcmToUrbs
        // stops immediately (mute) when b > maxPacketSize.
        if (maxPacket > 0 && requiredIsoPacketBytes(effectiveRate, channelCount, wireBits, dataInterval, usbSpeed) > maxPacket) {
            val narrowerAlt = usbAudio.findAltSetting(16, effectiveRate, channelCount)
            val narrowerOut = if (narrowerAlt.first != alt) {
                findIsoOutEndpoint(usbDevice, info.interfaceId, narrowerAlt.first)
            } else {
                null
            }
            val narrowerMax = narrowerOut?.let { isoPacketBytes(it.maxPacketSize) } ?: 0
            val narrowerInterval = narrowerOut?.interval?.coerceAtLeast(1) ?: dataInterval
            if (narrowerOut != null &&
                (narrowerMax == 0 || requiredIsoPacketBytes(effectiveRate, channelCount, narrowerAlt.second, narrowerInterval, usbSpeed) <= narrowerMax) &&
                usbAudio.setAltSetting(narrowerAlt.first)
            ) {
                alt = narrowerAlt.first
                wireBits = narrowerAlt.second
                selectedOut = narrowerOut
                maxPacket = narrowerMax
                dataInterval = narrowerInterval
                if (isUac1) {
                    rateSetBefore = usbAudio.setSampleRate(effectiveRate)
                }
            } else {
                var ratePool = (knownRates + listOf(96_000, 48_000, 44_100))
                    .filter { it in 1 until effectiveRate }
                    .distinct()
                while (ratePool.isNotEmpty()) {
                    val candidate = selectExclusiveRateFallback(effectiveRate, ratePool) ?: break
                    val candAlt = usbAudio.findAltSetting(24, candidate, channelCount)
                    val candOut = findIsoOutEndpoint(usbDevice, info.interfaceId, candAlt.first)
                    val candMax = candOut?.let { isoPacketBytes(it.maxPacketSize) } ?: 0
                    val candInterval = candOut?.interval?.coerceAtLeast(1) ?: 1
                    val fits24 = candOut != null &&
                        (candMax == 0 || requiredIsoPacketBytes(candidate, channelCount, candAlt.second, candInterval, usbSpeed) <= candMax)
                    val alt16 = if (!fits24) usbAudio.findAltSetting(16, candidate, channelCount) else candAlt
                    val out16 = if (!fits24) findIsoOutEndpoint(usbDevice, info.interfaceId, alt16.first) else candOut
                    val max16 = out16?.let { isoPacketBytes(it.maxPacketSize) } ?: 0
                    val int16 = out16?.interval?.coerceAtLeast(1) ?: 1
                    val fits16 = !fits24 && out16 != null &&
                        (max16 == 0 || requiredIsoPacketBytes(candidate, channelCount, alt16.second, int16, usbSpeed) <= max16)
                    val pickedAlt = if (fits24) candAlt else alt16
                    val pickedOut = if (fits24) candOut else out16
                    val pickedMax = if (fits24) candMax else max16
                    val pickedInt = if (fits24) candInterval else int16
                    if ((fits24 || fits16) && pickedOut != null) {
                        rateSetBefore = usbAudio.setSampleRate(candidate)
                        if (usbAudio.setAltSetting(pickedAlt.first)) {
                            reported = usbAudio.readSampleRate()
                            Log.w(
                                TAG,
                                "Endpoint maxPacket=$maxPacket too small for ${effectiveRate}Hz/${wireBits}bit; " +
                                    "stepping down to ${candidate}Hz/${pickedAlt.second}bit",
                            )
                            effectiveRate = candidate
                            effectiveBits = 24
                            effectiveFloatSource = true
                            effectiveEncoding = C.ENCODING_PCM_FLOAT
                            autoNegotiatedFallback = true
                            alt = pickedAlt.first
                            wireBits = pickedAlt.second
                            selectedOut = pickedOut
                            maxPacket = pickedMax
                            dataInterval = pickedInt
                            break
                        }
                    }
                    ratePool = ratePool.filter { it != candidate }
                }
            }
        }
        val selected = (0 until usbDevice.interfaceCount)
            .map { usbDevice.getInterface(it) }
            .firstOrNull {
                it.interfaceClass == UsbConstants.USB_CLASS_AUDIO &&
                    it.interfaceSubclass == 2 &&
                    it.id == info.interfaceId &&
                    it.alternateSetting == alt &&
                    it.endpointCount > 0
            }
        val selectedFeedback = selected?.let { iface ->
            (0 until iface.endpointCount).map { iface.getEndpoint(it) }
                .firstOrNull {
                    it.type == UsbConstants.USB_ENDPOINT_XFER_ISOC &&
                        it.direction == UsbConstants.USB_DIR_IN &&
                        isoPacketBytes(it.maxPacketSize) in 3..4
                }
        }
        val feedbackPacketSize = selectedFeedback?.maxPacketSize?.let { isoPacketBytes(it) }
            ?: info.feedbackPacketSize
        val feedbackInterval = selectedFeedback?.interval?.coerceAtLeast(1) ?: dataInterval
        val pollFeedback = selectedFeedback != null &&
            UsbAudioDevice.shouldPollExplicitFeedback(
                vendorId = usbDevice.vendorId,
                productId = usbDevice.productId,
                outAttributes = selectedOut.attributes,
                fbAttributes = selectedFeedback.attributes,
                fbMaxPacketSize = selectedFeedback.maxPacketSize,
            )
        val implicitFeedback = if (!pollFeedback && selectedFeedback == null &&
            UsbAudioDevice.shouldUseImplicitFeedback(selectedOut.attributes, hasExplicitFeedback = false)
        ) {
            runCatching { usbAudio.prepareImplicitFeedback(effectiveRate) }.getOrNull()
        } else {
            runCatching { usbAudio.releaseImplicitFeedback() }
            null
        }
        if (!isUac1) waitForClockValid()
        val initialBufferMs = bufferDurationMs
        val created = UsbAudioStream(
            info.fd,
            info.interfaceId,
            selectedOut.address,
            selectedFeedback?.address ?: 0,
            effectiveRate,
            channelCount,
            wireBits,
            maxPacket,
            dataInterval,
            feedbackPacketSize,
            feedbackInterval,
            pollFeedback,
            bufferMs = initialBufferMs,
            implicitCaptureEp = implicitFeedback?.endpointInAddress ?: 0,
            implicitCaptureMaxPacket = implicitFeedback?.maxPacketSize ?: 0,
            implicitCaptureInterval = implicitFeedback?.interval ?: 1,
            implicitCaptureBytesPerFrame = implicitFeedback?.bytesPerFrame ?: 0,
            isDop = isDsd,
        )
        if (!created.isReady) {
            created.release(usbAudio::closeDevice)
            return failLocked("decent USB start failed")
        }
        connection = info.connection
        sourceEncoding = effectiveEncoding
        activeWireBits = wireBits
        activeChannels = channelCount.coerceAtLeast(1)
        useFloatWrite = effectiveFloatSource
        configuredRateHz = effectiveRate
        currentFallbackNegotiated = autoNegotiatedFallback
        isDsdStream = isDsd
        lastFailureReason = null
        lastFailureDefinitive = false
        paused = false
        startMediaTimeNeedsInit = true
        startMediaTimeUs = 0L
        mediaTimeBaseFrames = 0L
        if (reported > 0) {
            lastHardwareRate = reported
            clockMatched = reported == effectiveRate && !autoNegotiatedFallback
        } else {
            clockMatched = rateSetBefore && usbAudio.lastRateWriteTrusted && !autoNegotiatedFallback
        }
        clockRechecked = true
        val controlId = UsbVolumeController.findAudioControlInterfaceId(usbDevice)
        val hardwareVolume = volumeController.configureFeatureVolume(info.connection, controlId)
        synchronized(stateLock) {
            active = true
            volumeController.ensureObserverLocked()
            volumeController.syncListeningGainLocked()
        }
        lastPcmGain = softwareGain()
        if (!created.start()) {
            volumeController.clearFeatureVolume(parkUnity = true)
            created.release(usbAudio::closeDevice)
            return failLocked("decent USB start failed")
        }
        stream = created
        lastClockWatchdogMs = SystemClock.elapsedRealtime()
        clockMismatchTicks = 0
        Log.i(
            TAG,
            "decent USB started ${usbDevice.productName} ${sampleRate}Hz " +
                "alt=$alt wireBits=$wireBits reported=$reported clockMatched=$clockMatched " +
                "hardwareVolume=$hardwareVolume",
        )
        Log.i(
            TAG,
            "exclusive volume hardware=${volumeController.hardwareVolume} softwareGain=${volumeController.softwareGainValue}",
        )
        sessionSummary = "started rate=${effectiveRate}Hz alt=$alt wireBits=$wireBits reported=$reported " +
            "clockMatched=$clockMatched fallback=$autoNegotiatedFallback hardwareVolume=$hardwareVolume " +
            "maxPacket=$maxPacket interval=$dataInterval feedback=${selectedFeedback != null} feedbackPolled=$pollFeedback " +
            "implicitFb=${implicitFeedback != null}"
        signalMeter.reset()
        startWriterLocked(created, initialBufferMs)
        return true
    }

    /**
     * Waits briefly if Android's mixer still reports active playback (e.g. another app
     * releasing its AudioTrack after AUDIOFOCUS_LOSS or Media3's async AudioTrack release)
     * before USBDEVFS_DISCONNECT detaches snd-usb-audio from the kernel.
     */
    private fun waitForAndroidAudioIdle() {
        val manager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        var waitedMs = 0L
        while (waitedMs < ANDROID_AUDIO_IDLE_WAIT_MS && runCatching { manager.isMusicActive }.getOrDefault(false)) {
            if (!wanted) return
            Thread.sleep(ANDROID_AUDIO_IDLE_STEP_MS)
            waitedMs += ANDROID_AUDIO_IDLE_STEP_MS
        }
        if (waitedMs > 0L) {
            // Allow audioserver/HAL a brief settle window after the last AudioTrack stops.
            Thread.sleep(ANDROID_AUDIO_SETTLE_MS)
            Log.i(TAG, "Waited ${waitedMs + ANDROID_AUDIO_SETTLE_MS}ms for Android audio mixer to go idle before USB claim")
        }
    }

    /** Bounded: waits up to 300 ms when the DAC exposes CLOCK_VALID, or briefly settles otherwise. */
    private fun waitForClockValid() {
        Thread.sleep(CLOCK_VALID_INITIAL_SETTLE_MS)
        repeat(CLOCK_VALID_TRIES) {
            when (usbAudio.readClockValidState()) {
                true -> return
                null -> return
                false -> Thread.sleep(CLOCK_VALID_STEP_MS)
            }
        }
        Log.w(TAG, "DAC clock not reported valid; starting stream anyway")
    }

    // ── Fork: safety guard + diagnostics ──

    private fun blockReasonFor(vendorId: Int, productId: Int): String? =
        sessionBlockedDevices[vendorId.toString() + ":" + productId]

    /** Forget every DAC the guard disabled. */
    fun clearBlockedDevices() {
        sessionBlockedDevices.clear()
        val prefs = volumePrefs ?: return
        val editor = prefs.edit()
        prefs.all?.keys?.filter { it.startsWith(KEY_BLOCK_PREFIX) }?.forEach { editor.remove(it) }
        editor.apply()
    }

    /**
     * The DAC is not consuming the stream at the rate it was configured for
     * and its clock was never confirmed: what it plays is garbage (loud noise
     * on a UAC1 dongle in the field). Stop now, remember the DAC for this session so the next
     * track does not blast it again, and let the sink fall back.
     */
    fun abortUnhealthy(reason: String) {
        synchronized(configLock) {
            if (!active) return
            val key = currentDeviceKey
            Log.w(TAG, "Exclusive USB aborted: $reason (device $key)")
            if (key != null) {
                sessionBlockedDevices[key] = reason
            }
            failLocked("stopped for safety: $reason")
        }
    }

    /** Text for the signal-path "copy USB diagnostic" button. */
    fun diagnosticReport(): String = buildString {
        append("LastWave USB diagnostic\n")
        append("active=$active wanted=$wanted rate=$configuredRateHz clockMatched=$clockMatched ")
        append("hardwareVolume=${volumeController.hardwareVolume} forceSoftwareVolume=${volumeController.forceSoftwareVolume}\n")
        if (sessionSummary.isNotEmpty()) append(sessionSummary).append('\n')
        val packetStats = synchronized(configLock) {
            stream?.let { runCatching { it.packetStats().summary() }.getOrDefault("unavailable") }
        }
        packetStats?.let { append("packetStats=").append(it).append('\n') }
        signalMeter.snapshot().takeIf { it.totalSamples > 0L }?.let {
            append("signalMeter=").append(it.summary()).append('\n')
        }
        lastFailureReason?.let { append("lastFailure=").append(it).append('\n') }
        append(runCatching { usbAudio.diagnosticReport() }.getOrDefault(""))
    }

    @Volatile private var currentFallbackNegotiated = false

    private fun recheckClockLocked() {
        if (clockRechecked) return
        val reported = usbAudio.readSampleRate()
        if (reported > 0) {
            lastHardwareRate = reported
            clockMatched = reported == configuredRateHz && !currentFallbackNegotiated
        }
        clockRechecked = true
    }

    private fun startWriterLocked(target: UsbAudioStream, bufferMs: Int) {
        stopWriterLocked()
        writerStop = false
        flushRequested = false
        val thread = Thread({ writeLoop(target, bufferMs) }, "ExclusiveUsbWriter").apply {
            priority = Thread.MAX_PRIORITY
        }
        writer = thread
        thread.start()
    }

    /**
     * Signal the writer thread to exit, drop queued PCM, and wait for it to
     * finish. The join is unbounded on purpose: a timeout here is what let the
     * old code release() the native context while the writer was still inside
     * write() — a use-after-free. Callers MUST stop the native stream first
     * (see [stopStreamLocked]) so a write() blocked on a full URB ring returns
     * and this join is guaranteed to terminate.
     */
    private fun stopWriterLocked() {
        writerStop = true
        synchronized(pcmLock) {
            pcmQueue.clear()
            queuedBytes = 0
            eosQueued = false
            writingInProgress = false
            pcmLock.notifyAll()
        }
        writer?.join()
        writer = null
    }

    private fun writeLoop(target: UsbAudioStream, initialBufferMs: Int) {
        runCatching { Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO) }
        var lastBufferMs = initialBufferMs
        while (!writerStop) {
            val requestedBufferMs = bufferDurationMs
            if (requestedBufferMs != lastBufferMs) {
                target.setBufferDuration(requestedBufferMs)
                lastBufferMs = requestedBufferMs
            }
            val next = synchronized(pcmLock) {
                if (!writerStop && !flushRequested && (paused || pcmQueue.isEmpty())) {
                    pcmLock.wait(20)
                }
                if (writerStop) return@synchronized null
                if (flushRequested) {
                    flushRequested = false
                    return@synchronized FLUSH_MARKER
                }
                if (paused || pcmQueue.isEmpty()) return@synchronized IDLE_MARKER
                val chunk = pcmQueue.removeFirst()
                queuedBytes = (queuedBytes - chunk.byteSize).coerceAtLeast(0)
                if (chunk !== FLUSH_MARKER && chunk !== IDLE_MARKER && chunk !== EOS_MARKER) {
                    // Mark in-flight under pcmLock before queuedBytes=0 is visible to isEnded().
                    writingInProgress = true
                }
                chunk
            } ?: break
            if (next === FLUSH_MARKER) {
                runCatching { target.flush() }
                mediaTimeBaseFrames = target.framesWritten
                continue
            }
            if (next === EOS_MARKER) {
                runCatching { target.drainTail() }
                eosQueued = false
                continue
            }
            if (next === IDLE_MARKER) {
                runCatching { target.pump() }
                continue
            }
            if (!target.isAlive) {
                writingInProgress = false
                break
            }
            if (!verifyClockWatchdog(force = false)) {
                writingInProgress = false
                break
            }
            lastWriteElapsedMs = SystemClock.elapsedRealtime()
            try {
                writeScaled(target, next)
            } finally {
                writingInProgress = false
                lastWriteElapsedMs = SystemClock.elapsedRealtime()
            }
            synchronized(pcmLock) {
                next.floats?.let { if (spareFloats.size < MAX_SPARE_CHUNKS) spareFloats.addLast(it) }
                next.raw?.let { if (spareBytes.size < MAX_SPARE_CHUNKS) spareBytes.addLast(it) }
            }
        }
    }

    /** Writer thread only: meters unscaled source PCM, applies software gain, then queues to USB. */
    private fun writeScaled(target: UsbAudioStream, chunk: QueuedPcm) {
        val rawBytes = chunk.raw
        if (!isDsdStream) {
            if (rawBytes != null) {
                signalMeter.observeRaw(rawBytes, chunk.encoding, channels = activeChannels)
            } else {
                chunk.floats?.let { floats ->
                    val expectedBits = activeWireBits.takeIf { it == 16 || it == 24 } ?: 24
                    signalMeter.observeFloat(floats, expectedBits = expectedBits, channels = activeChannels)
                }
            }
        }
        if ((isDsdStream || (volumeController.fixedBitPerfectVolume && focusGain == 1f && lastPcmGain == 1f)) && rawBytes != null) {
            target.writeRaw(rawBytes, chunk.encoding)
            return
        }
        val gain = softwareGain()
        val fromGain = lastPcmGain
        lastPcmGain = gain
        val channels = activeChannels
        // ~10ms glide on volume changes (removes zipper noise); a steady
        // gain takes exactly the previous constant-gain path.
        val rampFrames = (configuredRateHz / 100).coerceAtLeast(1)
        chunk.floats?.let { floats ->
            ExclusivePcmGain.applyRamped(floats, fromGain, gain, channels, rampFrames)
            target.write(floats)
            return
        }
        val bytes = rawBytes ?: return
        val attenuate = gain >= 0f && (gain < 1f - 1e-6f || fromGain < 1f - 1e-6f)
        if (attenuate && chunk.encoding == RAW_PCM16 && activeWireBits > 16) {
            // Scale into 24 bits instead of back into 16: same level, no
            // added quantization noise. The native layer passes 24-bit
            // through (or pads it to a 32-bit alt) losslessly.
            target.writeRaw(scalePcm16To24(bytes, fromGain, gain, channels, rampFrames, swDither), RAW_PCM24)
            return
        }
        if (attenuate) scalePcmRamped(bytes, chunk.encoding, fromGain, gain, channels, rampFrames, swDither)
        target.writeRaw(bytes, chunk.encoding)
    }

    private fun stopStreamLocked() {
        val running = stream
        // Stop the native stream FIRST. This flips running=false so a write()
        // blocked on a full URB ring returns (the native reap loop wakes roughly
        // every 200ms and breaks). Only then can stopWriterLocked()'s unbounded
        // join() terminate — joining before stop() would always time out and
        // leave the writer alive.
        runCatching { running?.stop() }
        stopWriterLocked()
        // The writer thread is now guaranteed dead, so releasing native state is
        // safe. Releasing it while the writer was still alive was a use-after-free.
        running?.release {
            volumeController.clearFeatureVolume(parkUnity = true)
            usbAudio.closeDevice()
        }
        if (running != null) cachedHwRatesHz = emptyList()
        stream = null
        isDsdStream = false
        synchronized(stateLock) {
            active = false
        }
    }

    private fun teardownLocked(closeDevice: Boolean) {
        val hadDevice = stream != null || connection != null
        stopStreamLocked()
        if (closeDevice) {
            volumeController.clearFeatureVolume(parkUnity = true)
            runCatching { usbAudio.closeDevice() }
            cachedHwRatesHz = emptyList()
            connection = null
            if (hadDevice) lastReleasedAtMs = SystemClock.elapsedRealtime()
        } else {
            volumeController.clearFeatureVolume(parkUnity = false)
        }
        synchronized(stateLock) {
            clockMatched = false
            currentFallbackNegotiated = false
            configuredRateHz = 0
            active = false
            startMediaTimeNeedsInit = true
            startMediaTimeUs = 0L
            mediaTimeBaseFrames = 0L
            paused = false
            if (closeDevice) volumeController.unregisterObserverLocked()
        }
    }

    private class QueuedPcm(
        val floats: FloatArray?,
        val raw: ByteArray?,
        val encoding: Int,
        val byteSize: Int,
    )

    private fun verifyClockWatchdog(force: Boolean): Boolean {
        val expected = configuredRateHz
        if (!active || expected <= 0) return true
        val now = SystemClock.elapsedRealtime()
        if (!force && now - lastClockWatchdogMs < CLOCK_WATCHDOG_MS) return true
        lastClockWatchdogMs = now
        val reported = runCatching { usbAudio.readSampleRate() }.getOrDefault(-1)
        if (reported > 0 && reported != expected) {
            // Ignore a single transient control-transfer glitch before dropping the DAC.
            if (++clockMismatchTicks < CLOCK_WATCHDOG_MISMATCH_TICKS) {
                Log.w(TAG, "DAC clock readback mismatch ($clockMismatchTicks/$CLOCK_WATCHDOG_MISMATCH_TICKS): expected=${expected}Hz reported=${reported}Hz")
                return true
            }
            Log.w(TAG, "DAC clock drifted: expected=${expected}Hz reported=${reported}Hz; stopping exclusive stream")
            lastFailureReason = "DAC clock drifted to ${reported}Hz"
            lastFailureDefinitive = true
            clockMatched = false
            active = false
            writerStop = true
            runCatching { stream?.stop() }
            return false
        }
        clockMismatchTicks = 0
        return true
    }

    private fun failLocked(reason: String, definitive: Boolean = false): Boolean {
        Log.w(TAG, "Exclusive USB fail-open: $reason")
        lastFailureReason = reason
        lastFailureDefinitive = definitive
        teardownLocked(closeDevice = true)
        return false
    }

    internal companion object {
        const val TAG = "ExclusiveUsb"
        const val KEY_BLOCK_PREFIX = "blocked_dac_"
        const val PLL_SETTLE_MS = 50L
        const val CLOCK_VALID_INITIAL_SETTLE_MS = 15L
        const val CLOCK_VALID_TRIES = 60
        const val CLOCK_VALID_STEP_MS = 5L
        const val CLOCK_WATCHDOG_MS = 5_000L
        const val CLOCK_WATCHDOG_MISMATCH_TICKS = 2
        const val CLOCK_SETTLE_TRIES = 10
        const val CLOCK_SETTLE_STEP_MS = 20L
        const val ANDROID_AUDIO_IDLE_WAIT_MS = 350L
        const val ANDROID_AUDIO_IDLE_STEP_MS = 25L
        const val ANDROID_AUDIO_SETTLE_MS = 50L
        const val USB_HANDBACK_WAIT_MS = 2_500L
        const val RAW_PCM16 = 2
        const val RAW_PCM24 = 0x15
        const val RAW_PCM32 = 0x16
        const val MAX_QUEUED_BYTES = 512 * 1024
        const val MAX_CHANNELS = 8
        const val MAX_SPARE_CHUNKS = 4
        private val FLUSH_MARKER = QueuedPcm(null, null, -1, 0)
        private val IDLE_MARKER = QueuedPcm(null, null, -2, 0)
        private val EOS_MARKER = QueuedPcm(null, null, -3, 0)

        fun isoPacketBytes(raw: Int): Int {
            if (raw <= 0) return 0
            val extra = (raw shr 11) and 0x3
            val size = raw and 0x7FF
            return if (extra > 0) size * (1 + extra) else raw
        }

        fun findIsoOutEndpoint(usbDevice: android.hardware.usb.UsbDevice, interfaceId: Int, alt: Int): android.hardware.usb.UsbEndpoint? {
            val selected = (0 until usbDevice.interfaceCount)
                .map { usbDevice.getInterface(it) }
                .firstOrNull {
                    it.interfaceClass == UsbConstants.USB_CLASS_AUDIO &&
                        it.interfaceSubclass == 2 &&
                        it.id == interfaceId &&
                        it.alternateSetting == alt &&
                        it.endpointCount > 0
                } ?: return null
            return (0 until selected.endpointCount)
                .map { selected.getEndpoint(it) }
                .firstOrNull {
                    it.type == UsbConstants.USB_ENDPOINT_XFER_ISOC &&
                        it.direction == UsbConstants.USB_DIR_OUT
                }
        }

        internal fun requiredIsoPacketBytes(
            rateHz: Int,
            channels: Int,
            bitDepth: Int,
            interval: Int = 1,
            usbSpeed: Int = 3,
        ): Int {
            val bpf = ((bitDepth + 7) / 8).coerceAtLeast(1) * channels.coerceIn(1, 8)
            val serviceInterval = 1 shl (interval.coerceIn(1, 16) - 1)
            val intervalsPerSecond = if (usbSpeed == 2) 1000.0 else 8000.0
            val nominalPerPacket = rateHz * serviceInterval.toDouble() / intervalsPerSecond
            val frames = kotlin.math.ceil(nominalPerPacket).toInt().coerceAtLeast(1)
            return frames * bpf
        }

        internal fun shouldHoldHandback(
            releasedAtMs: Long,
            nowMs: Long,
            usbOutputPresent: Boolean,
            maxWaitMs: Long = USB_HANDBACK_WAIT_MS,
        ): Boolean {
            if (releasedAtMs <= 0L || usbOutputPresent) return false
            return (nowMs - releasedAtMs) in 0L until maxWaitMs
        }

        internal fun resolveWireBits(
            sourceBits: Int,
            bitDepthHint: Int?,
            hasRateOverride: Boolean,
        ): Int = when {
            bitDepthHint != null && bitDepthHint > 0 -> bitDepthHint
            sourceBits > 0 -> sourceBits
            hasRateOverride -> 24
            else -> 16
        }

        fun sourceBitDepth(encoding: Int): Int = when (encoding) {
            C.ENCODING_PCM_16BIT, RAW_PCM16 -> 16
            C.ENCODING_PCM_24BIT, RAW_PCM24 -> 24
            C.ENCODING_PCM_32BIT, RAW_PCM32 -> 32
            else -> 0
        }

        fun writeRawEncoding(encoding: Int): Int = when (encoding) {
            C.ENCODING_PCM_16BIT, RAW_PCM16 -> RAW_PCM16
            C.ENCODING_PCM_24BIT, RAW_PCM24 -> RAW_PCM24
            C.ENCODING_PCM_32BIT, RAW_PCM32 -> RAW_PCM32
            else -> -1
        }

        /**
         * 16-bit LE PCM × gain -> packed 24-bit LE PCM, rounded at 24-bit
         * precision. Gain glides from [fromGain] to [toGain] over the first
         * [rampFrames] frames (constant when they are equal).
         */
        internal fun scalePcm16To24(
            src: ByteArray,
            fromGain: Float,
            toGain: Float,
            channels: Int,
            rampFrames: Int,
            dither: TriangularDither? = null,
        ): ByteArray {
            val samples = src.size / 2
            val out = ByteArray(samples * 3)
            val a = fromGain.coerceIn(0f, 1f).toDouble() * 256.0
            val b = toGain.coerceIn(0f, 1f).toDouble() * 256.0
            val ch = channels.coerceAtLeast(1)
            var i = 0
            var o = 0
            var sampleIndex = 0
            while (i + 1 < src.size) {
                val frame = sampleIndex / ch
                val g = if (a == b || frame >= rampFrames) b else a + (b - a) * frame / rampFrames
                sampleIndex++
                val sample = ((src[i].toInt() and 0xFF) or (src[i + 1].toInt() shl 8)).toShort().toInt()
                val scaled = kotlin.math.round(sample * g + (dither?.nextLsb() ?: 0.0))
                    .toInt().coerceIn(-0x800000, 0x7FFFFF)
                out[o] = (scaled and 0xFF).toByte()
                out[o + 1] = ((scaled shr 8) and 0xFF).toByte()
                out[o + 2] = ((scaled shr 16) and 0xFF).toByte()
                i += 2
                o += 3
            }
            return out
        }

        /**
         * [scalePcmBytes] with a glide from [fromGain] to [toGain] across the
         * first [rampFrames] frames, applied in short constant-gain blocks
         * (~0.7ms at 44.1k, far below audibility). Equal gains take the
         * plain constant path.
         */
        internal fun scalePcmRamped(
            bytes: ByteArray,
            rawEncoding: Int,
            fromGain: Float,
            toGain: Float,
            channels: Int,
            rampFrames: Int,
            dither: TriangularDither? = null,
        ) {
            val bytesPerSample = when (rawEncoding) {
                RAW_PCM16 -> 2
                RAW_PCM24 -> 3
                RAW_PCM32 -> 4
                else -> return
            }
            val frameBytes = bytesPerSample * channels.coerceAtLeast(1)
            val totalFrames = bytes.size / frameBytes
            if (fromGain == toGain || totalFrames == 0) {
                if (toGain < 1f - 1e-6f) scalePcmBytes(bytes, rawEncoding, toGain, dither)
                return
            }
            val rampEnd = minOf(totalFrames, rampFrames)
            var frame = 0
            while (frame < totalFrames) {
                val inRamp = frame < rampEnd
                val n = if (inRamp) minOf(RAMP_BLOCK_FRAMES, rampEnd - frame) else totalFrames - frame
                val g = if (inRamp) {
                    fromGain + (toGain - fromGain) * ((frame + n / 2f) / rampFrames)
                } else {
                    toGain
                }
                if (g < 1f - 1e-6f) {
                    val start = frame * frameBytes
                    val end = (frame + n) * frameBytes
                    val segment = bytes.copyOfRange(start, end)
                    scalePcmBytes(segment, rawEncoding, g, dither)
                    segment.copyInto(bytes, start)
                }
                frame += n
            }
        }

        private const val RAMP_BLOCK_FRAMES = 32

        private fun scalePcmBytes(
            bytes: ByteArray,
            rawEncoding: Int,
            gain: Float,
            dither: TriangularDither? = null,
        ) {
            if (gain <= 0f) {
                bytes.fill(0)
                return
            }
            val g = gain.toDouble()
            when (rawEncoding) {
                RAW_PCM16 -> {
                    var i = 0
                    while (i + 1 < bytes.size) {
                        val sample = ((bytes[i].toInt() and 0xFF) or (bytes[i + 1].toInt() shl 8))
                            .toShort().toInt()
                        val scaled = kotlin.math.round(sample * g + (dither?.nextLsb() ?: 0.0)).toInt()
                            .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                        bytes[i] = (scaled and 0xFF).toByte()
                        bytes[i + 1] = ((scaled shr 8) and 0xFF).toByte()
                        i += 2
                    }
                }
                RAW_PCM24 -> {
                    var i = 0
                    while (i + 2 < bytes.size) {
                        val b0 = bytes[i].toInt() and 0xFF
                        val b1 = bytes[i + 1].toInt() and 0xFF
                        val b2 = bytes[i + 2].toInt() and 0xFF
                        var sample = (b2 shl 16) or (b1 shl 8) or b0
                        if ((sample and 0x800000) != 0) {
                            sample = (sample shl 8) shr 8
                        }
                        val scaled = kotlin.math.round(sample * g + (dither?.nextLsb() ?: 0.0)).toInt()
                            .coerceIn(-0x800000, 0x7FFFFF)
                        bytes[i] = (scaled and 0xFF).toByte()
                        bytes[i + 1] = ((scaled shr 8) and 0xFF).toByte()
                        bytes[i + 2] = ((scaled shr 16) and 0xFF).toByte()
                        i += 3
                    }
                }
                RAW_PCM32 -> {
                    var i = 0
                    while (i + 3 < bytes.size) {
                        val b0 = bytes[i].toInt() and 0xFF
                        val b1 = bytes[i + 1].toInt() and 0xFF
                        val b2 = bytes[i + 2].toInt() and 0xFF
                        val b3 = bytes[i + 3].toInt() and 0xFF
                        val sample = (b3 shl 24) or (b2 shl 16) or (b1 shl 8) or b0
                        val scaled = kotlin.math.round(sample.toDouble() * g + (dither?.nextLsb() ?: 0.0)).toLong()
                            .coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong()).toInt()
                        bytes[i] = (scaled and 0xFF).toByte()
                        bytes[i + 1] = ((scaled shr 8) and 0xFF).toByte()
                        bytes[i + 2] = ((scaled shr 16) and 0xFF).toByte()
                        bytes[i + 3] = ((scaled shr 24) and 0xFF).toByte()
                        i += 4
                    }
                }
            }
        }
    }
}

internal fun restartClockStartUs(
    startMediaTimeUs: Long,
    startMediaTimeNeedsInit: Boolean,
    rateHz: Int,
    framesBeforeStart: Long,
    mediaTimeBaseFrames: Long,
): Long {
    if (startMediaTimeNeedsInit || rateHz <= 0) return startMediaTimeUs
    val elapsedFrames = (framesBeforeStart - mediaTimeBaseFrames).coerceAtLeast(0L)
    return startMediaTimeUs + elapsedFrames * C.MICROS_PER_SECOND / rateHz
}

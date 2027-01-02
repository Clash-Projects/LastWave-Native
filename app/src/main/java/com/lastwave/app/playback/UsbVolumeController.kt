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

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbManager
import android.media.AudioManager
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.core.content.ContextCompat
import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Shared USB volume state for both exclusive (`usbdevfs`) and Android 14+
 * `MIXER_BEHAVIOR_BIT_PERFECT` outputs:
 * - Observes `STREAM_MUSIC` hardware volume-button changes (`VOLUME_CHANGED_ACTION`),
 *   including the attach-time 100%-pin workaround ([attachMaxPinFallbackGain]).
 * - Drives DAC hardware [UacFeatureVolume] when attached and allowed (`AUTO`),
 *   keeping PCM samples untouched at unity.
 * - Falls back to `UacFeatureVolume.perceptualLinearGain(listening) * app` when
 *   no hardware Feature Unit is usable or `SOFTWARE` mode is active.
 * - Bypasses all attenuation (`1f`) when `FIXED` mode is active.
 */
internal class UsbVolumeController(
    private val appContext: Context,
    private val executor: Executor,
    private val tag: String,
    private val isActiveProvider: () -> Boolean,
    private val onVolumeChanged: (() -> Unit)? = null,
) {
    val stateLock = Object()

    private val audioManager: AudioManager? =
        appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val volumePrefs =
        appContext.getSharedPreferences("lastwave_exclusive_usb", Context.MODE_PRIVATE)

    @Volatile private var cachedMaxVolume = -1
    @Volatile private var lastKnownStreamGain = 1f
    @Volatile private var lastStreamGainReadMs = 0L
    private val streamGainRefreshQueued = AtomicBoolean(false)

    private var pendingVolume = 1f
    private var listeningGain = 1f
    @Volatile private var lastAppliedListening = Float.NaN
    @Volatile private var lastNonMaxListeningGain = Float.NaN
    @Volatile private var ignoreStreamMusicMax = false
    @Volatile private var pinnedStreamReference = Float.NaN
    @Volatile var forceSoftwareVolume = false
        private set
    @Volatile var fixedBitPerfectVolume = false
        private set
    @Volatile var hardwareVolume = false
        private set
    @Volatile var featureVolumeAttached = false
        private set
    @Volatile var softwareGainValue = 1f
        private set

    private var featureVolume: UacFeatureVolume? = null
    private var sessionConnection: UsbDeviceConnection? = null
    private var sessionRestoreVolume: UacFeatureVolume? = null
    private var volumeReceiverRegistered = false

    private val volumeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != VOLUME_CHANGED_ACTION) return
            val streamType = intent.getIntExtra(EXTRA_VOLUME_STREAM_TYPE, AudioManager.STREAM_MUSIC)
            if (streamType != AudioManager.STREAM_MUSIC) return
            val extraVol = intent.getIntExtra(EXTRA_VOLUME_STREAM_VALUE, -1).takeIf { it >= 0 }
            syncListeningGain(extraVol)
        }
    }

    init {
        lastNonMaxListeningGain = runCatching {
            volumePrefs.getFloat(KEY_LAST_NON_MAX_GAIN, Float.NaN)
        }.getOrDefault(Float.NaN)
        refreshStreamMusicGainAsync()
    }

    fun hasFeatureVolume(): Boolean = featureVolume != null && (hardwareVolume || featureVolumeAttached)

    fun setVolume(volume: Float) {
        val clamped = volume.coerceIn(0f, 1f)
        synchronized(stateLock) {
            if (kotlin.math.abs(pendingVolume - clamped) < 1e-4f) return
            pendingVolume = clamped
            applyVolumeLocked()
        }
    }

    fun setForceSoftwareVolume(value: Boolean) {
        var changed = false
        var parkFv: UacFeatureVolume? = null
        synchronized(stateLock) {
            if (forceSoftwareVolume == value) return
            forceSoftwareVolume = value
            changed = true
            if (value && isActiveProvider() && hardwareVolume) {
                parkFv = featureVolume
                hardwareVolume = false
                lastAppliedListening = Float.NaN
                applyVolumeLocked()
                Log.i(tag, "volume forced to software; Feature Unit parked at 0 dB")
            }
        }
        parkFv?.let { fv ->
            executor.execute {
                val stillOpen = synchronized(stateLock) {
                    sessionConnection != null &&
                        (featureVolume === fv || sessionRestoreVolume === fv)
                }
                if (stillOpen) runCatching { fv.setNormalized(1f) }
            }
        }
        if (changed) onVolumeChanged?.invoke()
    }

    fun setFixedBitPerfectVolume(value: Boolean) {
        var changed = false
        synchronized(stateLock) {
            if (fixedBitPerfectVolume == value) return
            fixedBitPerfectVolume = value
            changed = true
            if (value) {
                hardwareVolume = false
                softwareGainValue = 1f
            } else if (isActiveProvider()) {
                lastAppliedListening = Float.NaN
                applyVolumeLocked()
            }
            Log.i(tag, "fixedBitPerfectVolume=$value")
        }
        if (changed) onVolumeChanged?.invoke()
    }

    /**
     * Evaluates and (when allowed) attaches [UacFeatureVolume] on [connection].
     * Caller owns [connection]'s lifetime. Returns true iff hardware volume is active.
     */
    fun configureFeatureVolume(connection: UsbDeviceConnection, controlInterfaceId: Int): Boolean {
        val volumeControl = UacFeatureVolume(connection, controlInterfaceId)
        val attached: Boolean
        synchronized(stateLock) {
            if (connection !== sessionConnection) {
                sessionConnection = connection
                sessionRestoreVolume = null
            }
            lastAppliedListening = Float.NaN
            when {
                fixedBitPerfectVolume -> {
                    featureVolume = null
                    featureVolumeAttached = false
                    hardwareVolume = false
                    attached = false
                }
                !forceSoftwareVolume -> {
                    featureVolume = volumeControl
                    attached = volumeControl.attach()
                    featureVolumeAttached = attached
                    hardwareVolume = attached
                    if (attached) {
                        // Preserve the very first verified control for this USB connection
                        // so rate switches cannot overwrite the pre-attach DAC volume.
                        if (sessionRestoreVolume == null) {
                            sessionRestoreVolume = volumeControl
                        }
                    } else if (!volumeControl.capFailed) {
                        runCatching { volumeControl.parkUnityAndUnmute() }
                    }
                }
                else -> {
                    runCatching { volumeControl.parkUnityAndUnmute() }
                    featureVolume = null
                    featureVolumeAttached = false
                    hardwareVolume = false
                    attached = false
                }
            }
        }
        return attached
    }

    fun takeSessionRestoreVolume(): UacFeatureVolume? = synchronized(stateLock) {
        val pending = sessionRestoreVolume
        sessionRestoreVolume = null
        sessionConnection = null
        pending
    }

    fun clearFeatureVolume(parkUnity: Boolean = false, clearSession: Boolean = parkUnity) {
        val toRestore: UacFeatureVolume?
        synchronized(stateLock) {
            toRestore = if (clearSession && parkUnity) sessionRestoreVolume else null
            if (clearSession) {
                sessionRestoreVolume = null
                sessionConnection = null
            }
            featureVolume = null
            featureVolumeAttached = false
            hardwareVolume = false
            ignoreStreamMusicMax = false
            pinnedStreamReference = Float.NaN
            lastAppliedListening = Float.NaN
            softwareGainValue = 1f
        }
        runCatching { toRestore?.restoreOriginalVolumes() }
    }

    fun ensureObserverLocked() {
        if (volumeReceiverRegistered) return
        volumeReceiverRegistered = runCatching {
            ContextCompat.registerReceiver(
                appContext,
                volumeReceiver,
                IntentFilter(VOLUME_CHANGED_ACTION),
                ContextCompat.RECEIVER_EXPORTED,
            )
            true
        }.getOrDefault(false)
    }

    fun unregisterObserverLocked() {
        if (!volumeReceiverRegistered) return
        runCatching { appContext.unregisterReceiver(volumeReceiver) }
        volumeReceiverRegistered = false
    }

    fun refreshStreamMusicGainAsync() {
        if (!streamGainRefreshQueued.compareAndSet(false, true)) return
        executor.execute {
            try {
                syncListeningGain()
            } finally {
                streamGainRefreshQueued.set(false)
            }
        }
    }

    fun syncListeningGain(explicitVol: Int? = null) {
        val stream = readStreamMusicGain(explicitVol) ?: return
        var gainChanged = false
        var rememberGain: Float? = null
        synchronized(stateLock) {
            val next: Float
            if (ignoreStreamMusicMax) {
                val isUserKeyEvent = explicitVol != null
                if (stream >= ATTACH_MAX_PIN_GAIN &&
                    (!isUserKeyEvent || !pinnedStreamReference.isFinite() || stream <= pinnedStreamReference)
                ) {
                    return
                }
                val transition = resolvePinnedMaxTransition(
                    streamGain = stream,
                    currentListening = listeningGain,
                    pinReference = pinnedStreamReference,
                )
                ignoreStreamMusicMax = transition.keepIgnoringMax
                pinnedStreamReference = transition.nextPinReference
                next = transition.gain
            } else {
                next = stream
            }
            // Only a level chosen while listening through the DAC is its listening
            // level. Remembering every read stored the phone-speaker volume taken
            // at app start, and the next attach opened the DAC at ~-53 dB.
            if (isActiveProvider()) rememberGain = next
            if (lastAppliedListening.isFinite() &&
                kotlin.math.abs(next - listeningGain) < 1e-4f
            ) {
                listeningGain = next
                return
            }
            val prevSoft = softwareGainValue
            val prevHw = hardwareVolume
            listeningGain = next
            applyVolumeLocked()
            gainChanged = kotlin.math.abs(softwareGainValue - prevSoft) >= 1e-4f || prevHw != hardwareVolume
        }
        rememberGain?.let { rememberStreamGain(it) }
        if (gainChanged) onVolumeChanged?.invoke()
    }

    fun syncListeningGainLocked() {
        listeningGain = listeningGainForDac()
        applyVolumeLocked()
    }

    fun applyVolumeLocked() {
        if (fixedBitPerfectVolume) {
            hardwareVolume = false
            softwareGainValue = 1f
            return
        }
        val listening = listeningGain.coerceIn(0f, 1f)
        val unchanged = lastAppliedListening.isFinite() && kotlin.math.abs(listening - lastAppliedListening) < 1e-4f
        val app = pendingVolume.coerceIn(0f, 1f)
        if (hardwareVolume && isActiveProvider() && !unchanged) {
            if (Looper.myLooper() == Looper.getMainLooper()) {
                // Never run blocking USB controlTransfer IOCTLs on the main thread,
                // and do not raise software gain to unity before SET_CUR verifies.
                softwareGainValue = minOf(softwareGainValue, app)
                executor.execute {
                    var fellBack = false
                    synchronized(stateLock) {
                        if (hardwareVolume && isActiveProvider()) {
                            val current = listeningGain.coerceIn(0f, 1f)
                            lastAppliedListening = current
                            if (featureVolume?.setNormalized(current) != true) {
                                val failedFv = featureVolume
                                hardwareVolume = false
                                softwareGainValue = UacFeatureVolume.perceptualLinearGain(current) * pendingVolume.coerceIn(0f, 1f)
                                fellBack = true
                                Log.w(tag, "Feature Unit SET_CUR failed; falling back to perceptual software gain")
                                scheduleParkFailedFeatureUnit(failedFv)
                            } else {
                                softwareGainValue = pendingVolume.coerceIn(0f, 1f)
                            }
                        }
                    }
                    if (fellBack) onVolumeChanged?.invoke()
                }
                return
            }
            lastAppliedListening = listening
            if (featureVolume?.setNormalized(listening) != true) {
                val failedFv = featureVolume
                hardwareVolume = false
                Log.w(tag, "Feature Unit SET_CUR failed; falling back to perceptual software gain")
                scheduleParkFailedFeatureUnit(failedFv)
            }
        } else {
            lastAppliedListening = listening
        }
        softwareGainValue = if (hardwareVolume) app else UacFeatureVolume.perceptualLinearGain(listening) * app
    }

    private fun scheduleParkFailedFeatureUnit(failedFv: UacFeatureVolume?) {
        if (failedFv == null) return
        executor.execute {
            val shouldPark = synchronized(stateLock) {
                if (!isActiveProvider() || featureVolume !== failedFv) {
                    false
                } else {
                    featureVolume = null
                    featureVolumeAttached = false
                    true
                }
            }
            if (shouldPark) {
                runCatching { failedFv.parkUnityAndUnmute() }
            }
        }
    }

    private fun readStreamMusicGain(explicitVol: Int? = null): Float? {
        val manager = audioManager ?: return null
        val onMainThread = Looper.myLooper() == Looper.getMainLooper()
        val max = if (cachedMaxVolume > 0) cachedMaxVolume else if (onMainThread) {
            refreshStreamMusicGainAsync()
            return null
        } else {
            runCatching { manager.getStreamMaxVolume(AudioManager.STREAM_MUSIC) }.getOrDefault(0).also {
                if (it > 0) cachedMaxVolume = it
            }
        }
        if (max <= 0) return null
        val now = SystemClock.elapsedRealtime()
        if (explicitVol == null && onMainThread) {
            val stale = lastStreamGainReadMs == 0L || now - lastStreamGainReadMs >= 1500L
            if (stale) refreshStreamMusicGainAsync()
            return if (lastStreamGainReadMs > 0L) lastKnownStreamGain else null
        }
        val vol = explicitVol ?: if (now - lastStreamGainReadMs < 1500L) {
            // Round, not truncate: 0.95999f * 25 must stay step 24, not drift to 23.
            kotlin.math.round(lastKnownStreamGain * max).toInt()
        } else {
            lastStreamGainReadMs = now
            runCatching { manager.getStreamVolume(AudioManager.STREAM_MUSIC) }.getOrDefault(max)
        }
        val gain = vol.coerceIn(0, max).toFloat() / max
        lastKnownStreamGain = gain
        return gain
    }

    private fun rememberStreamGain(gain: Float?) {
        if (gain != null && gain in MIN_REMEMBERED_GAIN..ATTACH_MAX_PIN_GAIN) {
            lastNonMaxListeningGain = gain
            runCatching { volumePrefs.edit().putFloat(KEY_LAST_NON_MAX_GAIN, gain).apply() }
        }
    }

    private fun listeningGainForDac(): Float {
        val stream = readStreamMusicGain() ?: return listeningGain
        // Preserve an active pin-hold across stream reconfigures/track changes
        // so a held sub-max reference (e.g. 24/25 while playing at 0.36) is
        // never mistaken for a freshly chosen listening level. Retry aligning
        // STREAM_MUSIC once the USB route is actually active (setWanted runs
        // before active=true).
        if (ignoreStreamMusicMax && stream > listeningGain) {
            alignPinnedStreamVolumeLocked(listeningGain)?.let { aligned ->
                ignoreStreamMusicMax = false
                pinnedStreamReference = Float.NaN
                return aligned
            }
            return listeningGain
        }
        attachMaxPinFallbackGain(stream, lastNonMaxListeningGain)?.let { fallback ->
            alignPinnedStreamVolumeLocked(fallback)?.let { aligned ->
                ignoreStreamMusicMax = false
                pinnedStreamReference = Float.NaN
                return aligned
            }
            ignoreStreamMusicMax = true
            pinnedStreamReference = stream
            Log.i(tag, "STREAM_MUSIC pinned at max on attach; holding safe listening gain $fallback")
            return fallback
        }
        ignoreStreamMusicMax = false
        pinnedStreamReference = Float.NaN
        return stream
    }

    private fun alignPinnedStreamVolumeLocked(targetGain: Float): Float? {
        if (!isActiveProvider() || Looper.myLooper() == Looper.getMainLooper()) return null
        val manager = audioManager ?: return null
        val max = cachedMaxVolume.takeIf { it > 0 }
            ?: runCatching { manager.getStreamMaxVolume(AudioManager.STREAM_MUSIC) }.getOrDefault(0).also {
                if (it > 0) cachedMaxVolume = it
            }
        if (max <= 1) return null
        val minStep = if (targetGain <= 0f) 0 else 1
        val targetStep = kotlin.math.round(targetGain.coerceIn(0f, 1f) * max)
            .toInt()
            .coerceIn(minStep, max - 1)
        return runCatching {
            manager.setStreamVolume(AudioManager.STREAM_MUSIC, targetStep, 0)
            val actual = manager.getStreamVolume(AudioManager.STREAM_MUSIC).coerceIn(0, max)
            val actualGain = actual.toFloat() / max
            if (actualGain < ATTACH_MAX_PIN_GAIN) {
                lastKnownStreamGain = actualGain
                lastStreamGainReadMs = SystemClock.elapsedRealtime()
                Log.i(tag, "Aligned pinned STREAM_MUSIC from max to $actual/$max ($actualGain)")
                actualGain
            } else {
                null
            }
        }.getOrNull()
    }

    companion object {
        const val VOLUME_CHANGED_ACTION = "android.media.VOLUME_CHANGED_ACTION"
        const val EXTRA_VOLUME_STREAM_TYPE = "android.media.EXTRA_VOLUME_STREAM_TYPE"
        const val EXTRA_VOLUME_STREAM_VALUE = "android.media.EXTRA_VOLUME_STREAM_VALUE"
        const val KEY_LAST_NON_MAX_GAIN = "last_non_max_stream_gain"

        fun findAudioControlInterfaceId(device: UsbDevice): Int =
            (0 until device.interfaceCount)
                .map { device.getInterface(it) }
                .firstOrNull {
                    it.interfaceClass == UsbConstants.USB_CLASS_AUDIO && it.interfaceSubclass == 1
                }?.id ?: 0

        fun findPermittedAudioDevice(
            usbManager: UsbManager,
            productNameHint: String? = null,
        ): UsbDevice? {
            val audioDevices = usbManager.deviceList.values.filter { dev ->
                (0 until dev.interfaceCount).any {
                    dev.getInterface(it).interfaceClass == UsbConstants.USB_CLASS_AUDIO
                }
            }
            if (audioDevices.isEmpty()) return null
            val hint = productNameHint?.trim()?.takeIf { it.isNotEmpty() }
            if (audioDevices.size == 1) {
                val only = audioDevices[0]
                val name = only.productName?.trim()?.takeIf { it.isNotEmpty() }
                val matches = hint == null || name == null || productMatchesHint(name, hint)
                return only.takeIf { matches && usbManager.hasPermission(it) }
            }
            if (hint == null) return null
            val matching = audioDevices.filter { dev ->
                val name = dev.productName?.trim()?.takeIf { it.isNotEmpty() }
                name != null && productMatchesHint(name, hint)
            }
            return matching.singleOrNull()?.takeIf { usbManager.hasPermission(it) }
        }

        private fun productMatchesHint(deviceName: String, hint: String): Boolean =
            deviceName.equals(hint, ignoreCase = true) ||
                hint.startsWith(deviceName, ignoreCase = true) ||
                deviceName.startsWith(hint, ignoreCase = true)
    }
}

/**
 * Gain to use when a raw STREAM_MUSIC read is the attach-time 100% pin.
 *
 * Android reports the media volume pinned at max the moment a USB DAC
 * attaches, while the user's real level is still the last non-max volume-key
 * press. Applying the pinned reading at full scale is what boosted the
 * volume to 100 on every remove/re-attach. The remembered level is what the
 * user hears on their next key press, so it wins while the read is pinned.
 * Null means the raw reading is trustworthy.
 */
internal fun attachMaxPinFallbackGain(streamGain: Float, rememberedGain: Float): Float? {
    if (streamGain < ATTACH_MAX_PIN_GAIN) return null
    if (rememberedGain.isFinite() && rememberedGain in MIN_REMEMBERED_GAIN..ATTACH_MAX_PIN_GAIN) {
        return rememberedGain
    }
    // Never trust a pinned 100% reading on first attach before a real level is known.
    return DEFAULT_SAFE_ATTACH_GAIN
}

internal data class PinnedMaxTransition(
    val gain: Float,
    val keepIgnoringMax: Boolean,
    val nextPinReference: Float,
)

/**
 * Translates volume-key updates while holding off an attach-time 100% pin so
 * a single Volume Down tap (e.g. 25/25 -> 24/25) steps down from the safe
 * level instead of jumping straight to 96%.
 */
internal fun resolvePinnedMaxTransition(
    streamGain: Float,
    currentListening: Float,
    pinReference: Float,
): PinnedMaxTransition {
    val clampedStream = streamGain.coerceIn(0f, 1f)
    val clampedCurrent = currentListening.coerceIn(0f, 1f)
    if (clampedStream <= 0f) {
        return PinnedMaxTransition(0f, keepIgnoringMax = false, nextPinReference = Float.NaN)
    }
    // Exit only once the raw OS level reaches or drops below the active level,
    // so a downward step never jumps upward and unmutes silence.
    if (clampedStream <= clampedCurrent) {
        return PinnedMaxTransition(clampedStream, keepIgnoringMax = false, nextPinReference = Float.NaN)
    }
    val reference = if (pinReference.isFinite()) pinReference else 1f
    val adjusted = (clampedCurrent + (clampedStream - reference)).coerceIn(0f, 1f)
    return PinnedMaxTransition(adjusted, keepIgnoringMax = true, nextPinReference = clampedStream)
}

/** Raw readings at/above this are the attach-time pin, not a chosen level. */
private const val ATTACH_MAX_PIN_GAIN = 0.999f

/** Quietest level remembered as the user's real listening gain. */
private const val MIN_REMEMBERED_GAIN = 0.01f

/** Safe starting gain (~-30.8 dB perceptual) when attach is pinned at max with no saved level. */
internal const val DEFAULT_SAFE_ATTACH_GAIN = 0.4f

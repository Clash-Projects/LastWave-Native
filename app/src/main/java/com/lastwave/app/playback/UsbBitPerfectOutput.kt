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

import android.content.Context
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbManager
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioMixerAttributes
import android.os.Build
import androidx.annotation.RequiresApi
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong

/** Requests the platform USB mode only for the PCM format actually sent to AudioTrack. */
class UsbBitPerfectOutput(
    private val manager: AudioManager?,
    appContext: Context? = null,
) {
    private var device: AudioDeviceInfo? = null
    private var format: AudioFormat? = null
    @Volatile private var enabled = false
    private var attributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()
    @Volatile private var requestedDevice: AudioDeviceInfo? = null
    private var requestedMixer: Any? = null
    @Volatile var activeAndroidEncoding: Int = 0
        private set
    @Volatile private var attributesRevoked = false
    private var mixerListener: Any? = null
    @Volatile var onAttributesLost: (() -> Unit)? = null
    @Volatile var onVolumeStateChanged: (() -> Unit)? = null
    @Volatile var lastUnsupportedReason: String? = null
        private set

    private val appContext: Context? = appContext?.applicationContext
    private val volumeEpoch = AtomicLong(0L)
    private val volumeExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "UsbBitPerfectVolume").apply { isDaemon = true }
    }
    private var uacConnection: UsbDeviceConnection? = null
    private var uacControlId: Int = 0
    private val volumeController: UsbVolumeController? = this.appContext?.let { ctx ->
        UsbVolumeController(
            appContext = ctx,
            executor = volumeExecutor,
            tag = TAG,
            isActiveProvider = { enabled && requestedDevice != null && !attributesRevoked },
            onVolumeChanged = { onVolumeStateChanged?.invoke() },
        )
    }

    fun setVolume(volume: Float) {
        volumeController?.setVolume(volume)
    }

    fun setForceSoftwareVolume(value: Boolean) {
        val vc = volumeController ?: return
        val wasForced = vc.forceSoftwareVolume
        vc.setForceSoftwareVolume(value)
        if (wasForced && !value && !vc.fixedBitPerfectVolume) {
            scheduleAttachIfActive()
        }
    }

    fun setFixedBitPerfectVolume(value: Boolean) {
        val vc = volumeController ?: return
        val wasFixed = vc.fixedBitPerfectVolume
        vc.setFixedBitPerfectVolume(value)
        if (wasFixed && !value && !vc.forceSoftwareVolume) {
            scheduleAttachIfActive()
        }
    }

    fun isFixedBitPerfectVolume(): Boolean = volumeController?.fixedBitPerfectVolume == true

    fun usesHardwareVolume(): Boolean =
        Build.VERSION.SDK_INT >= 34 && enabled && requestedDevice != null && !attributesRevoked &&
            volumeController?.hardwareVolume == true

    fun syncListeningGain() {
        volumeController?.syncListeningGain()
    }

    fun softwareGain(fallbackAppVolume: Float): Float =
        if (enabled && requestedDevice != null && !attributesRevoked) {
            volumeController?.softwareGainValue ?: fallbackAppVolume
        } else {
            fallbackAppVolume
        }

    fun release() {
        synchronized(this) {
            enabled = false
            clear(revokePreferred = true, parkUac = true, unregisterVolume = true)
        }
    }

    @Synchronized
    fun setDevice(value: AudioDeviceInfo?) {
        if (device?.id == value?.id) return
        clear()
        device = value
        apply()
    }

    @Synchronized
    fun setEnabled(value: Boolean) {
        if (enabled == value) return
        enabled = value
        if (!value) {
            clear(revokePreferred = true, parkUac = true, unregisterVolume = true)
            return
        }
        apply()
    }

    @Synchronized
    fun setAttributes(value: AudioAttributes) {
        if (attributes == value) return
        clear()
        attributes = value
        apply()
    }

    @Synchronized
    fun setFormat(value: AudioFormat?) {
        if (sameFormat(format, value)) return
        clear()
        format = value
        apply()
    }

    @Synchronized
    fun isUsbTargetAttached(): Boolean =
        enabled && Build.VERSION.SDK_INT >= 34 &&
            device?.let {
                it.type == AudioDeviceInfo.TYPE_USB_DEVICE || it.type == AudioDeviceInfo.TYPE_USB_HEADSET
            } == true

    @Synchronized
    fun isConfigured(): Boolean {
        if (Build.VERSION.SDK_INT < 34 || !enabled || attributesRevoked) return false
        val target = requestedDevice ?: return false
        val expected = requestedMixer ?: return false
        val mgr = manager ?: return false
        return Api34MixerHelper.matchesPreferred(mgr, attributes, target, expected, ::sameFormat)
    }

    @Synchronized
    fun isConfiguredFor(deviceId: Int?, pcm: AudioFormat): Boolean {
        if (Build.VERSION.SDK_INT < 34 || !enabled || attributesRevoked || deviceId == null || deviceId <= 0) {
            return false
        }
        val target = requestedDevice ?: return false
        if (target.id != deviceId) return false
        val expected = requestedMixer ?: return false
        val mgr = manager ?: return false
        return Api34MixerHelper.matchesPreferred(mgr, attributes, target, expected, ::sameFormat) &&
            Api34MixerHelper.matchesFormat(expected, pcm, ::sameFormat)
    }

    /**
     * Confirms that the playing AudioTrack's reported routed device matches the
     * USB device currently holding our granted BIT_PERFECT mixer attributes.
     */
    @Synchronized
    fun isActualRouteMatched(routedDeviceId: Int?): Boolean {
        if (Build.VERSION.SDK_INT < 34 || !enabled || attributesRevoked) return false
        return matchesTargetDeviceId(requestedDevice?.id, routedDeviceId)
    }

    /**
     * Runtime guard for the active AudioTrack path: returns false if another app
     * or Android itself stole/revoked the bit-perfect mixer preference or the USB
     * target disappeared, clearing local claimed state without stomping on another
     * client's active preference.
     */
    fun verifyActive(): Boolean {
        val lostCallback: (() -> Unit)?
        synchronized(this) {
            if (Build.VERSION.SDK_INT < 34 || !enabled || attributesRevoked) return false
            val target = requestedDevice ?: return false
            val expected = requestedMixer ?: return false
            val mgr = manager ?: return false
            val connected = runCatching {
                mgr.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any { it.id == target.id }
            }.getOrDefault(false)
            if (connected && Api34MixerHelper.matchesPreferred(mgr, attributes, target, expected, ::sameFormat)) {
                return true
            }
            android.util.Log.w(
                TAG,
                "BIT-PERFECT mixer preference lost mid-stream (connected=$connected) on ${target.productName}",
            )
            attributesRevoked = true
            clear(revokePreferred = false, parkUac = connected, unregisterVolume = true)
            lostCallback = onAttributesLost
        }
        lostCallback?.invoke()
        return false
    }

    private fun apply() {
        if (Build.VERSION.SDK_INT < 34) {
            if (enabled) {
                android.util.Log.w(
                    TAG,
                    "BIT-PERFECT mixer bypass requires Android 14+ (API 34); " +
                        "SDK=${Build.VERSION.SDK_INT} cannot bypass the shared mixer",
                )
            }
            return
        }
        val target = device
        val pcm = format
        val mgr = manager
        if (!enabled || target == null || pcm == null || mgr == null) {
            clear()
            return
        }
        if (target.type != AudioDeviceInfo.TYPE_USB_DEVICE && target.type != AudioDeviceInfo.TYPE_USB_HEADSET) return
        runCatching {
            val bitPerfectModes = Api34MixerHelper.getSupportedBitPerfectModes(mgr, target)
            if (bitPerfectModes.isEmpty()) {
                android.util.Log.w(
                    TAG,
                    "BIT-PERFECT unsupported by DAC ${target.productName}: " +
                        "no BIT_PERFECT mixer mode advertised — clearing any stale preference",
                )
                // Must clear before returning: a previously-granted preference for this
                // device would otherwise persist, routing PCM through the BIT_PERFECT
                // path even though the device can't honour it (→ buzzing noise).
                clear(clearUnsupportedReason = false)
                lastUnsupportedReason =
                    "Android Audio HAL on this device does not advertise BIT_PERFECT mode for ${target.productName}."
                return
            }
            val supported = selectBestBitPerfectMode(bitPerfectModes, pcm)
            if (supported == null) {
                val want = "${pcm.encoding}/${pcm.sampleRate}Hz/mask=${pcm.channelMask}"
                val have = Api34MixerHelper.describeFormats(bitPerfectModes)
                android.util.Log.w(
                    TAG,
                    "BIT-PERFECT format mismatch: want $want; DAC offers [$have] — " +
                        "clearing stale preference to prevent mis-routed PCM (buzzing)",
                )
                // Must clear: the previous configure may have set a BIT_PERFECT preference
                // for a different format (e.g. 48 kHz on EarPods). Leaving it active while
                // feeding 44.1 kHz samples produces the exact buzzing symptom reported.
                clear(clearUnsupportedReason = false)
                lastUnsupportedReason =
                    "DAC ${target.productName} has no BIT_PERFECT mixer mode matching ${pcm.sampleRate} Hz."
                return
            }
            if (Api34MixerHelper.setPreferred(mgr, attributes, target, supported)) {
                requestedDevice = target
                requestedMixer = supported
                activeAndroidEncoding = Api34MixerHelper.encodingOf(supported)
                attributesRevoked = false
                lastUnsupportedReason = null
                ensureListenerLocked(mgr)
                onBitPerfectGrantedLocked(target)
                android.util.Log.i(
                    TAG,
                    "BIT-PERFECT mixer bypass granted: want=${pcm.encoding} granted=$activeAndroidEncoding/" +
                        "${pcm.sampleRate}Hz -> ${target.productName}",
                )
            } else {
                lastUnsupportedReason =
                    "Android rejected the BIT_PERFECT mixer configuration on ${target.productName}."
                android.util.Log.w(TAG, "BIT-PERFECT setPreferredMixerAttributes rejected by platform")
            }
        }
    }

    @RequiresApi(34)
    private fun selectBestBitPerfectMode(
        bitPerfectModes: List<AudioMixerAttributes>,
        want: AudioFormat,
    ): AudioMixerAttributes? {
        val matchingRateAndMask = bitPerfectModes.filter { mode ->
            val candidate = mode.format ?: return@filter false
            candidate.sampleRate == want.sampleRate && candidate.channelMask == want.channelMask
        }
        if (matchingRateAndMask.isEmpty()) return null
        for (enc in rankedAndroidEncodingsFor(want.encoding)) {
            matchingRateAndMask.firstOrNull { it.format?.encoding == enc }?.let { return it }
        }
        return null
    }

    private fun rankedAndroidEncodingsFor(encoding: Int): IntArray {
        val enc24 = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) AudioFormat.ENCODING_PCM_24BIT_PACKED else 0
        val enc32 = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) AudioFormat.ENCODING_PCM_32BIT else 0
        return Companion.rankedAndroidEncodingsFor(encoding, enc24, enc32)
    }

    @RequiresApi(34)
    private fun ensureListenerLocked(mgr: AudioManager) {
        if (mixerListener != null) return
        val listener = Api34MixerHelper.registerListener(mgr) { attr, changedDevice, newValue ->
            val lostCallback: (() -> Unit)?
            synchronized(this@UsbBitPerfectOutput) {
                val activeDevice = requestedDevice ?: return@registerListener
                val activeMixer = requestedMixer as? AudioMixerAttributes ?: return@registerListener
                if (changedDevice.id != activeDevice.id || attr.usage != attributes.usage) {
                    return@registerListener
                }
                val stillMatches = newValue != null &&
                    newValue.mixerBehavior == AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT &&
                    sameFormat(newValue.format, activeMixer.format)
                if (stillMatches) return@registerListener
                android.util.Log.w(
                    TAG,
                    "BIT-PERFECT mixer attributes overwritten externally on ${changedDevice.productName}",
                )
                attributesRevoked = true
                clear(revokePreferred = false, parkUac = true, unregisterVolume = true)
                lostCallback = onAttributesLost
            }
            lostCallback?.invoke()
        }
        mixerListener = listener
    }

    @Synchronized
    private fun scheduleAttachIfActive() {
        val target = requestedDevice ?: return
        if (!enabled || attributesRevoked || Build.VERSION.SDK_INT < 34) return
        onBitPerfectGrantedLocked(target)
    }

    private fun onBitPerfectGrantedLocked(target: AudioDeviceInfo) {
        val vc = volumeController ?: return
        synchronized(vc.stateLock) {
            vc.ensureObserverLocked()
            vc.syncListeningGainLocked()
        }
        if (vc.fixedBitPerfectVolume || vc.forceSoftwareVolume) return
        val gen = volumeEpoch.incrementAndGet()
        val targetId = target.id
        val productHint = target.productName?.toString()
        volumeExecutor.execute {
            attachUacVolumeOnWorker(vc, targetId, productHint, gen)
        }
    }

    private fun attachUacVolumeOnWorker(
        vc: UsbVolumeController,
        targetDeviceId: Int,
        productHint: String?,
        gen: Long,
    ) {
        closeUacConnectionOnWorker(vc, parkUnity = false)
        if (volumeEpoch.get() != gen || !enabled || attributesRevoked || requestedDevice?.id != targetDeviceId) return
        if (vc.fixedBitPerfectVolume || vc.forceSoftwareVolume) return
        val ctx = appContext ?: return
        val usbManager = ctx.getSystemService(Context.USB_SERVICE) as? UsbManager ?: return
        val usbDevice = UsbVolumeController.findPermittedAudioDevice(usbManager, productHint) ?: return
        val conn = runCatching { usbManager.openDevice(usbDevice) }.getOrNull() ?: return
        if (volumeEpoch.get() != gen || !enabled || attributesRevoked || requestedDevice?.id != targetDeviceId) {
            runCatching { conn.close() }
            return
        }
        val controlId = UsbVolumeController.findAudioControlInterfaceId(usbDevice)
        val attached = vc.configureFeatureVolume(conn, controlId)
        if (attached) {
            uacConnection = conn
            uacControlId = controlId
            synchronized(vc.stateLock) {
                vc.ensureObserverLocked()
                vc.syncListeningGainLocked()
            }
            onVolumeStateChanged?.invoke()
            android.util.Log.i(
                TAG,
                "BIT-PERFECT DAC hardware UAC Feature Unit attached on ${usbDevice.productName}",
            )
        } else {
            vc.clearFeatureVolume(parkUnity = false, clearSession = true)
            runCatching { conn.close() }
        }
    }

    private fun closeUacConnectionOnWorker(
        vc: UsbVolumeController?,
        parkUnity: Boolean,
        restoreVolume: UacFeatureVolume? = null,
    ) {
        val hadConnection = uacConnection
        val hadControlId = uacControlId
        val pendingRestore = restoreVolume ?: vc?.takeSessionRestoreVolume()
        vc?.clearFeatureVolume(parkUnity = false, clearSession = true)
        uacConnection = null
        uacControlId = 0
        if (hadConnection != null) {
            if (pendingRestore != null) {
                runCatching { pendingRestore.restoreOriginalVolumes() }
            } else if (parkUnity) {
                runCatching { UacFeatureVolume(hadConnection, hadControlId).parkUnityAndUnmute() }
            }
            runCatching { hadConnection.close() }
        }
    }

    private fun clear(
        revokePreferred: Boolean = true,
        parkUac: Boolean = true,
        unregisterVolume: Boolean = !enabled || attributesRevoked || device == null,
        clearUnsupportedReason: Boolean = true,
    ) {
        if (clearUnsupportedReason) lastUnsupportedReason = null
        val previous = requestedDevice
        requestedDevice = null
        requestedMixer = null
        activeAndroidEncoding = 0
        volumeEpoch.incrementAndGet()
        volumeController?.let { vc ->
            if (unregisterVolume) {
                synchronized(vc.stateLock) {
                    vc.unregisterObserverLocked()
                }
            }
            // Clear hardwareVolume immediately, then restore pre-attach DAC volume
            // and close the connection on the worker in FIFO order.
            val toRestore = if (parkUac) vc.takeSessionRestoreVolume() else null
            vc.clearFeatureVolume(parkUnity = false, clearSession = true)
            volumeExecutor.execute {
                closeUacConnectionOnWorker(vc = null, parkUnity = parkUac, restoreVolume = toRestore)
            }
        }
        val registeredListener = mixerListener
        mixerListener = null
        if (Build.VERSION.SDK_INT >= 34) {
            val mgr = manager
            if (mgr != null && registeredListener != null) {
                Api34MixerHelper.unregisterListener(mgr, registeredListener)
            }
            if (revokePreferred && mgr != null && previous != null) {
                Api34MixerHelper.clearPreferred(mgr, attributes, previous)
            }
        }
    }

    /**
     * AudioFormat does not implement value equality, so referential `==`
     * never matches a platform-returned descriptor against our request —
     * every USB request silently failed and read-back was always false.
     * Compare the fields that define the wire format instead.
     */
    private fun sameFormat(a: AudioFormat?, b: AudioFormat?): Boolean {
        if (a == null || b == null) return a == null && b == null
        if (a === b) return true
        return runCatching {
            a.encoding == b.encoding &&
                a.sampleRate == b.sampleRate &&
                a.channelMask == b.channelMask
        }.getOrDefault(false)
    }

    @RequiresApi(34)
    private object Api34MixerHelper {
        fun getSupportedBitPerfectModes(mgr: AudioManager, target: AudioDeviceInfo): List<AudioMixerAttributes> =
            runCatching {
                mgr.getSupportedMixerAttributes(target).filter {
                    it.mixerBehavior == AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT
                }
            }.getOrDefault(emptyList())

        fun setPreferred(
            mgr: AudioManager,
            attrs: AudioAttributes,
            target: AudioDeviceInfo,
            chosen: AudioMixerAttributes,
        ): Boolean = runCatching { mgr.setPreferredMixerAttributes(attrs, target, chosen) }.getOrDefault(false)

        fun clearPreferred(mgr: AudioManager, attrs: AudioAttributes, target: AudioDeviceInfo) {
            runCatching { mgr.clearPreferredMixerAttributes(attrs, target) }
        }

        fun encodingOf(chosen: AudioMixerAttributes): Int = chosen.format?.encoding ?: 0

        fun describeFormats(modes: List<AudioMixerAttributes>): String =
            modes.mapNotNull { it.format }
                .joinToString { "${it.encoding}/${it.sampleRate}Hz/mask=${it.channelMask}" }

        fun matchesPreferred(
            mgr: AudioManager,
            attrs: AudioAttributes,
            target: AudioDeviceInfo,
            expected: Any,
            sameFormat: (AudioFormat?, AudioFormat?) -> Boolean,
        ): Boolean {
            val expectedAttrs = expected as? AudioMixerAttributes ?: return false
            return runCatching {
                val live = mgr.getPreferredMixerAttributes(attrs, target)
                live?.mixerBehavior == AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT &&
                    sameFormat(live.format, expectedAttrs.format)
            }.getOrDefault(false)
        }

        fun registerListener(
            mgr: AudioManager,
            onChanged: (AudioAttributes, AudioDeviceInfo, AudioMixerAttributes?) -> Unit,
        ): AudioManager.OnPreferredMixerAttributesChangedListener? {
            val listener = AudioManager.OnPreferredMixerAttributesChangedListener { attrs, dev, value ->
                onChanged(attrs, dev, value)
            }
            return runCatching {
                mgr.addOnPreferredMixerAttributesChangedListener(Runnable::run, listener)
                listener
            }.getOrNull()
        }

        fun matchesFormat(
            expected: Any,
            pcm: AudioFormat,
            sameFormat: (AudioFormat?, AudioFormat?) -> Boolean,
        ): Boolean {
            val expectedAttrs = expected as? AudioMixerAttributes ?: return false
            return sameFormat(expectedAttrs.format, pcm)
        }

        fun unregisterListener(mgr: AudioManager, listener: Any) {
            val typed = listener as? AudioManager.OnPreferredMixerAttributesChangedListener ?: return
            runCatching { mgr.removeOnPreferredMixerAttributesChangedListener(typed) }
        }
    }

    internal companion object {
        const val TAG = "UsbBitPerfect"

        internal fun matchesTargetDeviceId(
            requestedId: Int?,
            routedId: Int?,
        ): Boolean = requestedId != null && routedId != null && requestedId > 0 && requestedId == routedId

        internal fun rankedAndroidEncodingsFor(
            encoding: Int,
            enc24: Int,
            enc32: Int,
        ): IntArray {
            if (encoding == 0) return IntArray(0)
            return when (encoding) {
                AudioFormat.ENCODING_PCM_16BIT ->
                    intArrayOf(AudioFormat.ENCODING_PCM_16BIT, enc24, enc32, AudioFormat.ENCODING_PCM_FLOAT)
                enc24 ->
                    intArrayOf(enc24, enc32, AudioFormat.ENCODING_PCM_FLOAT)
                // Keep 32-bit integer exact: float32 only holds a 24-bit mantissa.
                enc32 ->
                    intArrayOf(enc32)
                AudioFormat.ENCODING_PCM_FLOAT ->
                    intArrayOf(AudioFormat.ENCODING_PCM_FLOAT, enc32, enc24)
                else -> intArrayOf(encoding)
            }.filter { it != 0 }.toIntArray()
        }
    }
}

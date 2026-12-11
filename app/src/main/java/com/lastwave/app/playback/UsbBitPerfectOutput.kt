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

import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioMixerAttributes
import android.os.Build
import androidx.annotation.RequiresApi

/** Requests the platform USB mode only for the PCM format actually sent to AudioTrack. */
class UsbBitPerfectOutput(private val manager: AudioManager?) {
    private var device: AudioDeviceInfo? = null
    private var format: AudioFormat? = null
    private var enabled = false
    private var attributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()
    private var requestedDevice: AudioDeviceInfo? = null
    private var requestedMixer: Any? = null
    @Volatile var activeAndroidEncoding: Int = 0
        private set
    @Volatile private var attributesRevoked = false
    private var mixerListener: Any? = null
    @Volatile var onAttributesLost: (() -> Unit)? = null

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
            clear(revokePreferred = false)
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
                clear()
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
                clear()
                return
            }
            if (Api34MixerHelper.setPreferred(mgr, attributes, target, supported)) {
                requestedDevice = target
                requestedMixer = supported
                activeAndroidEncoding = Api34MixerHelper.encodingOf(supported)
                attributesRevoked = false
                ensureListenerLocked(mgr)
                android.util.Log.i(
                    TAG,
                    "BIT-PERFECT mixer bypass granted: want=${pcm.encoding} granted=$activeAndroidEncoding/" +
                        "${pcm.sampleRate}Hz -> ${target.productName}",
                )
            } else {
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
        return when (encoding) {
            AudioFormat.ENCODING_PCM_16BIT ->
                intArrayOf(AudioFormat.ENCODING_PCM_16BIT, enc24, enc32, AudioFormat.ENCODING_PCM_FLOAT)
            enc24 ->
                intArrayOf(enc24, enc32, AudioFormat.ENCODING_PCM_FLOAT)
            enc32 ->
                intArrayOf(enc32, AudioFormat.ENCODING_PCM_FLOAT)
            AudioFormat.ENCODING_PCM_FLOAT ->
                intArrayOf(AudioFormat.ENCODING_PCM_FLOAT, enc32, enc24)
            else -> intArrayOf(encoding)
        }.filter { it != 0 }.toIntArray()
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
                clear(revokePreferred = false)
                lostCallback = onAttributesLost
            }
            lostCallback?.invoke()
        }
        mixerListener = listener
    }

    private fun clear(revokePreferred: Boolean = true) {
        val previous = requestedDevice
        requestedDevice = null
        requestedMixer = null
        activeAndroidEncoding = 0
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

        fun unregisterListener(mgr: AudioManager, listener: Any) {
            val typed = listener as? AudioManager.OnPreferredMixerAttributesChangedListener ?: return
            runCatching { mgr.removeOnPreferredMixerAttributesChangedListener(typed) }
        }
    }

    private companion object {
        const val TAG = "UsbBitPerfect"
    }
}

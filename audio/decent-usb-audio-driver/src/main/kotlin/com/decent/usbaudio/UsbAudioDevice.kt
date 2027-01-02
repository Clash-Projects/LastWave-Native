package com.decent.usbaudio

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager
import android.os.Build
import android.util.Log


/**
 * Manages the lifecycle of a USB Audio Class device for bit-perfect output.
 *
 * Responsibilities:
 * - Discover connected USB audio devices
 * - Request user permission via [UsbManager.requestPermission]
 * - Open the device and extract endpoint/interface info
 * - Provide the file descriptor and endpoint addresses to [UsbAudioStream]
 *
 * This class does NOT perform audio I/O — that's handled by the native layer
 * via [UsbAudioStream].
 *
 * @author DecentPlayer project
 */
class UsbAudioDevice private constructor(private val context: Context) {

    private var usbManager: UsbManager? = context.getSystemService(Context.USB_SERVICE) as? UsbManager
    private var connection: UsbDeviceConnection? = null
    private var currentDevice: UsbDevice? = null
    private var claimedInterface: UsbInterface? = null
    private var claimedControlInterface: UsbInterface? = null
    private var claimedCaptureInterface: UsbInterface? = null
    /**
     * bInterfaceNumber of the PLAYBACK AudioStreaming interface (-1 = unknown).
     * USB headset-style dongles also expose a CAPTURE (microphone) AS
     * interface; every alt-setting/descriptor operation must stay on the
     * playback one or the driver ends up driving the microphone.
     */
    @Volatile private var playbackInterfaceId: Int = -1
    @Volatile private var audioControlInterfaceId: Int = 0

    /** UAC version of the open device (100 / 200 / 300, 0 = unknown). */
    @Volatile var currentUacVersion: Int = 0
        private set

    /** Per playback alt: sample rates from the UAC1 Format Type I descriptor (empty = not stated). */
    private var parsedAltRates: Map<Int, AltRates> = emptyMap()
    private var parsedAltChannels: Map<Int, Int> = emptyMap()
    @Volatile var lastRateWriteTrusted: Boolean = false
        private set

    private class AltRates(val discrete: List<Int>, val min: Int, val max: Int) {
        fun accepts(rate: Int): Boolean =
            if (discrete.isNotEmpty()) rate in discrete else min in 1..rate && rate <= max
        fun isSingleRate(rate: Int): Boolean =
            if (discrete.isNotEmpty()) discrete.size == 1 && discrete[0] == rate else min == rate && max == rate
        override fun toString(): String =
            if (discrete.isNotEmpty()) discrete.joinToString("/") else "$min-$max"
    }

    /** Human-readable trace of the last open/rate negotiation (copied from the signal-path page). */
    private val trace = StringBuilder()
    private fun trace(line: String) {
        synchronized(trace) {
            if (trace.length > 6000) trace.setLength(0)
            trace.append(line).append('\n')
        }
        Log.i(TAG, line)
    }

    /** Why the last [openDevice] returned null (for the signal-path page). */
    @Volatile var lastOpenError: String? = null
        private set

    companion object {
        private const val TAG = "UsbAudioDevice"
        private const val ACTION_USB_PERMISSION_SUFFIX = ".USB_AUDIO_PERMISSION"
        private const val CONTROL_TIMEOUT_MS = 100

        @Volatile
        private var instance: UsbAudioDevice? = null

        /**
         * DACs that get their async feedback endpoint polled while streaming.
         * Opt-in per device because polling disrupted ISO timing on other
         * hardware (#161).
         */
        private val CONTINUOUS_FEEDBACK_DEVICES = setOf(
            0x2fc6 to 0xf82d, // Luxury & Precision UAC Device (#474)
            0x2d87 to 0x003b, // Cayin RU3 UAC 2.0
        )

        fun needsContinuousFeedback(vendorId: Int, productId: Int): Boolean =
            (vendorId to productId) in CONTINUOUS_FEEDBACK_DEVICES

        fun isExplicitFeedbackPair(
            outAttributes: Int,
            fbAttributes: Int,
            fbMaxPacketSize: Int,
        ): Boolean {
            val outSyncType = (outAttributes shr 2) and 0x03
            val fbUsageType = (fbAttributes shr 4) and 0x03
            val rawSize = fbMaxPacketSize and 0x7FF
            val packetBytes = rawSize * (1 + ((fbMaxPacketSize shr 11) and 0x03))
            return outSyncType == 0x01 && packetBytes in 3..4 && (fbUsageType == 0x01 || fbUsageType == 0x00)
        }

        fun shouldPollExplicitFeedback(
            vendorId: Int,
            productId: Int,
            outAttributes: Int,
            fbAttributes: Int,
            fbMaxPacketSize: Int,
        ): Boolean = needsContinuousFeedback(vendorId, productId) ||
            isExplicitFeedbackPair(outAttributes, fbAttributes, fbMaxPacketSize)

        fun shouldUseImplicitFeedback(
            outAttributes: Int,
            hasExplicitFeedback: Boolean,
        ): Boolean = !hasExplicitFeedback && ((outAttributes shr 2) and 0x03) == 0x01

        fun acceptsUac1CaptureRate(
            hasRateControl: Boolean,
            statedSingleRate: Boolean,
            setSucceeded: Boolean,
            verifiedRate: Int,
            targetRateHz: Int,
        ): Boolean {
            if (verifiedRate == targetRateHz) return true
            return statedSingleRate && (!hasRateControl || !setSucceeded)
        }

        /**
         * Get the singleton instance. All callers share the same connection
         * share the same connection and fd, preventing ENODEV from competing opens.
         */
        fun getInstance(context: Context): UsbAudioDevice {
            return instance ?: synchronized(this) {
                instance ?: UsbAudioDevice(context.applicationContext).also { instance = it }
            }
        }
    }


    /**
     * Find the first connected USB audio output device.
     *
     * Scans all USB devices for one with an AudioStreaming interface
     * (class=1, subclass=2) that has an isochronous OUT endpoint.
     *
     * @return The USB device, or null if none found.
     */
    fun findUsbAudioDevice(): UsbDevice? {
        val manager = usbManager ?: return null
        for (device in manager.deviceList.values) {
            for (i in 0 until device.interfaceCount) {
                val iface = device.getInterface(i)
                // USB Audio Class: class=1 (Audio), subclass=2 (AudioStreaming)
                if (iface.interfaceClass == UsbConstants.USB_CLASS_AUDIO &&
                    iface.interfaceSubclass == 2) {
                    Log.i(TAG, "Found USB audio device: ${device.productName} " +
                            "(vendor=0x${device.vendorId.toString(16)}, " +
                            "product=0x${device.productId.toString(16)})")
                    return device
                }
            }
        }
        Log.d(TAG, "No USB audio device found")
        return null
    }

    /**
     * Check if we already have permission to access the device.
     */
    fun hasPermission(device: UsbDevice): Boolean {
        return usbManager?.hasPermission(device) == true
    }

    /**
     * Request permission from the user to access the USB device.
     *
     * @param device   The USB device to request access for.
     * @param callback Called with true if permission granted, false otherwise.
     */
    fun requestPermission(device: UsbDevice, callback: (Boolean) -> Unit) {
        val manager = usbManager
        if (manager == null) {
            callback(false)
            return
        }
        if (manager.hasPermission(device)) {
            Log.i(TAG, "Permission already granted for ${device.productName}")
            callback(true)
            return
        }

        val intent = Intent(context.packageName + ACTION_USB_PERMISSION_SUFFIX)
        intent.setPackage(context.packageName)
        val permissionFlags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
        val permissionIntent = PendingIntent.getBroadcast(
                context, 0,
                intent,
                permissionFlags
        )

        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context, intent: Intent) {
                if (intent.action == context.packageName + ACTION_USB_PERMISSION_SUFFIX) {
                    val granted = intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)
                    Log.i(TAG, "USB permission result: granted=$granted for ${device.productName}")
                    context.unregisterReceiver(this)
                    callback(granted)
                }
            }
        }

        val filter = IntentFilter(context.packageName + ACTION_USB_PERMISSION_SUFFIX)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            context.registerReceiver(receiver, filter)
        }

        manager.requestPermission(device, permissionIntent)
        Log.i(TAG, "Permission requested for ${device.productName}")
    }

    /**
     * Open the USB device and extract all information needed for audio I/O.
     *
     * Finds the AudioStreaming interface, locates the isochronous OUT and
     * feedback IN endpoints, and returns everything the native layer needs.
     *
     * @param device The USB audio device to open.
     * @return Device info with fd and endpoint addresses, or null on failure.
     */
    /** Cached device info from the last successful openDevice() call. */
    private var cachedDeviceInfo: UsbAudioDeviceInfo? = null

    fun openDevice(device: UsbDevice): UsbAudioDeviceInfo? {
        // Return cached info if already open for this exact connected USB device
        val cached = cachedDeviceInfo
        if (cached != null && connection != null && isSameConnectedDevice(device)) {
            Log.i(TAG, "Device already open, reusing fd=${cached.fd}")
            return cached
        }
        // Close any stale connection before opening new, always reattaching the kernel driver
        // so a failed reopen can never leave a DAC stranded without snd-usb-audio.
        if (connection != null || claimedInterface != null || claimedControlInterface != null) {
            closeDevice()
        }
        lastOpenError = null
        val manager = usbManager
        if (manager == null) {
            Log.w(TAG, "USB host service unavailable on this device")
            lastOpenError = "USB host service unavailable"
            return null
        }
        val conn = manager.openDevice(device)
        if (conn == null) {
            Log.e(TAG, "Failed to open device ${device.productName}")
            lastOpenError = "Android refused to open the device"
            return null
        }
        // The playback AS interface is the one owning an isochronous OUT
        // endpoint in some alt setting (capture interfaces only have IN).
        playbackInterfaceId = (0 until device.interfaceCount)
            .map { device.getInterface(it) }
            .firstOrNull { iface ->
                iface.interfaceClass == UsbConstants.USB_CLASS_AUDIO &&
                    iface.interfaceSubclass == 2 &&
                    (0 until iface.endpointCount).any { e ->
                        val ep = iface.getEndpoint(e)
                        ep.type == UsbConstants.USB_ENDPOINT_XFER_ISOC && ep.direction == UsbConstants.USB_DIR_OUT
                    }
            }?.id ?: -1
        Log.i(TAG, "Playback AudioStreaming interface: $playbackInterfaceId")

        if (currentDevice?.vendorId != device.vendorId || currentDevice?.productId != device.productId) {
            cachedSupportedRates = emptyList()
            cachedRawSupportedRates = emptyList()
        }

        // Find the AudioStreaming interface and its endpoints
        var streamingInterface: UsbInterface? = null
        var endpointOut = -1
        var endpointFeedback = -1
        var maxPacketSize = 0
        var altSettingCount = 0

        // Count alternate settings for the streaming interface
        for (i in 0 until device.interfaceCount) {
            val iface = device.getInterface(i)
            if (iface.interfaceClass == UsbConstants.USB_CLASS_AUDIO &&
                iface.interfaceSubclass == 2 && isPlaybackId(iface.id)) {
                altSettingCount++

                // Look for endpoints in non-zero alt settings
                if (iface.endpointCount > 0 && streamingInterface == null) {
                    streamingInterface = iface

                    for (e in 0 until iface.endpointCount) {
                        val ep = iface.getEndpoint(e)
                        when {
                            // Isochronous OUT endpoint (audio data)
                            ep.type == UsbConstants.USB_ENDPOINT_XFER_ISOC &&
                                    ep.direction == UsbConstants.USB_DIR_OUT -> {
                                endpointOut = ep.address
                                maxPacketSize = ep.maxPacketSize
                                Log.i(TAG, "Found ISO OUT endpoint: address=0x${ep.address.toString(16)}, " +
                                        "maxPacket=$maxPacketSize, interval=${ep.interval}")
                            }
                            // Isochronous IN endpoint (explicit feedback packets are 3-4 bytes)
                            ep.type == UsbConstants.USB_ENDPOINT_XFER_ISOC &&
                                    ep.direction == UsbConstants.USB_DIR_IN &&
                                    (ep.maxPacketSize and 0x7FF) in 3..4 -> {
                                endpointFeedback = ep.address
                                Log.i(TAG, "Found ISO IN (feedback) endpoint: address=0x${ep.address.toString(16)}, " +
                                        "interval=${ep.interval}")
                            }
                        }
                    }
                }
            }
        }

        if (streamingInterface == null || endpointOut < 0) {
            Log.e(TAG, "No suitable AudioStreaming interface/endpoint found")
            lastOpenError = "no playback endpoint in the USB descriptors"
            conn.close()
            return null
        }

        // Claim the AudioControl interface (0) with force=true to disconnect kernel driver
        val controlInterface = (0 until device.interfaceCount)
                .map { device.getInterface(it) }
                .firstOrNull { it.interfaceClass == UsbConstants.USB_CLASS_AUDIO && it.interfaceSubclass == 1 }

        if (controlInterface != null) {
            audioControlInterfaceId = controlInterface.id
            val claimed = conn.claimInterface(controlInterface, true)
            Log.i(TAG, "Claimed AudioControl interface ${controlInterface.id} force=true: $claimed")
            claimedControlInterface = if (claimed) controlInterface else null
        } else {
            audioControlInterfaceId = 0
            claimedControlInterface = null
        }

        // Claim the AudioStreaming interface with force=true to disconnect kernel driver (snd-usb-audio)
        // NOTE: We claim the zero-bandwidth alt setting (alt=0). The actual streaming alt setting
        // will be activated later via setInterface() which allocates USB bandwidth.
        val claimed = conn.claimInterface(streamingInterface, true)
        Log.i(TAG, "Claimed AudioStreaming interface ${streamingInterface.id} force=true: $claimed " +
                "(alt=${streamingInterface.alternateSetting}, endpoints=${streamingInterface.endpointCount})")
        if (!claimed) {
            Log.e(TAG, "Failed to claim streaming interface — kernel driver may still be active")
            lastOpenError = "Android kept the DAC (interface ${streamingInterface.id} could not be claimed)"
            conn.close()
            return null
        }
        claimedInterface = streamingInterface

        // Force alt=0 to stop any streaming left by kernel driver
        val zeroAlt = (0 until device.interfaceCount)
                .map { device.getInterface(it) }
                .firstOrNull { it.interfaceClass == UsbConstants.USB_CLASS_AUDIO &&
                        it.interfaceSubclass == 2 && it.alternateSetting == 0 && isPlaybackId(it.id) }
        if (zeroAlt != null) {
            conn.setInterface(zeroAlt)
            Log.i(TAG, "Reset streaming to alt=0 (zero-bandwidth)")
        }
        Thread.sleep(100)

        // Log all available alt settings for debugging
        for (i in 0 until device.interfaceCount) {
            val iface = device.getInterface(i)
            if (iface.interfaceClass == UsbConstants.USB_CLASS_AUDIO && iface.interfaceSubclass == 2) {
                Log.d(TAG, "  AudioStreaming alt=${iface.alternateSetting}: " +
                        "id=${iface.id}, endpoints=${iface.endpointCount}")
            }
        }

        val fd = conn.fileDescriptor
        val interfaceId = streamingInterface.id

        Log.i(TAG, "Device opened: ${device.productName}, fd=$fd, " +
                "iface=$interfaceId, epOut=0x${endpointOut.toString(16)}, " +
                "epFb=0x${endpointFeedback.toString(16)}, " +
                "maxPacket=$maxPacketSize, altSettings=$altSettingCount")

        connection = conn
        currentDevice = device

        // Auto-detect Clock Source ID, best alt setting, and UAC version from USB descriptors
        val uacVersion = parseUacVersion(conn)
        currentUacVersion = uacVersion
        synchronized(trace) { trace.setLength(0) }
        trace("device=${device.productName} vid=0x${device.vendorId.toString(16)} pid=0x${device.productId.toString(16)} uac=$uacVersion playbackIface=$playbackInterfaceId speed=${UsbAudioStream.usbSpeedName(conn.fileDescriptor)}")
        val clockSourceId = parseClockSourceId(conn)
        val (bestAlt, bestBits) = parseBestAltSetting(conn, uacVersion)
        val bestAltInterface = (0 until device.interfaceCount)
            .map { device.getInterface(it) }
            .firstOrNull {
                it.interfaceClass == UsbConstants.USB_CLASS_AUDIO &&
                    it.interfaceSubclass == 2 &&
                    it.alternateSetting == bestAlt &&
                    isPlaybackId(it.id)
            }
        val bestAltOut = bestAltInterface?.let { iface ->
            (0 until iface.endpointCount).map { iface.getEndpoint(it) }
                .firstOrNull {
                    it.type == UsbConstants.USB_ENDPOINT_XFER_ISOC &&
                        it.direction == UsbConstants.USB_DIR_OUT
                }
        }
        val bestAltFeedback = bestAltInterface?.let { iface ->
            (0 until iface.endpointCount).map { iface.getEndpoint(it) }
                .firstOrNull {
                    it.type == UsbConstants.USB_ENDPOINT_XFER_ISOC &&
                        it.direction == UsbConstants.USB_DIR_IN &&
                        (it.maxPacketSize and 0x7FF) in 3..4
                }
        }
        if (bestAltOut != null) {
            endpointOut = bestAltOut.address
            maxPacketSize = bestAltOut.maxPacketSize
        }
        if (bestAltFeedback != null) endpointFeedback = bestAltFeedback.address
        val dataInterval = bestAltOut?.interval ?: 1
        val feedbackPacketSize = bestAltFeedback?.maxPacketSize ?: 4
        val feedbackInterval = bestAltFeedback?.interval ?: dataInterval
        Log.i(TAG, "Auto-detected: clockSourceId=0x${clockSourceId.toString(16)}, " +
                "bestAlt=$bestAlt, bestBits=$bestBits, uacVersion=$uacVersion, " +
                "epOut=0x${endpointOut.toString(16)}, maxPacket=$maxPacketSize, " +
                "dataInterval=$dataInterval, epFb=0x${endpointFeedback.toString(16)}, " +
                "fbPacket=$feedbackPacketSize, fbInterval=$feedbackInterval")

        val info = UsbAudioDeviceInfo(
                connection = conn,
                fd = fd,
                deviceName = device.productName ?: "USB Audio Device",
                interfaceId = interfaceId,
                endpointOutAddress = endpointOut,
                endpointFeedbackAddress = endpointFeedback,
                maxPacketSize = maxPacketSize,
                dataInterval = dataInterval,
                feedbackPacketSize = feedbackPacketSize,
                feedbackInterval = feedbackInterval,
                altSettingCount = altSettingCount,
                clockSourceId = clockSourceId,
                bestAltSetting = bestAlt,
                bestBitDepth = bestBits,
                uacVersion = uacVersion,
        )
        cachedDeviceInfo = info
        return info
    }

    /**
     * Perform a USB device reset via native ioctl, then close and reopen.
     * This clears any stale clock/endpoint state left by the kernel driver.
     * After reset, the DAC reinitializes and will accept our SET_CUR.
     */
    fun resetAndReopen() {
        val conn = connection ?: return
        val fd = conn.fileDescriptor

        Log.i(TAG, "Performing REAL USBDEVFS_RESET on fd=$fd...")

        // Real USB port reset via native ioctl — resets DAC clock state
        val ret = UsbAudioStream.nativeUsbReset(fd)
        Log.i(TAG, "USBDEVFS_RESET result: $ret")

        // Reset releases all interface claims. The fd remains valid.
        // Clear cache so openDevice re-claims, but KEEP the connection
        // so the same fd is reused (native claims are on this fd).
        cachedDeviceInfo = null
        claimedInterface = null
        claimedControlInterface = null
        // DO NOT close connection — the fd from reset+native claim must be reused
        // The next openDevice() will see connection != null and skip re-opening
    }

    /** All parsed CLOCK_SOURCE (0x0A) entity IDs in AudioControl order. */
    private var parsedClockSourceIds: List<Int> = emptyList()
    /** Optional CLOCK_SELECTOR (0x0B) entity ID and its 1-indexed input pin -> clockSourceId list. */
    private var parsedClockSelectorId: Int = -1
    private var parsedClockSelectorPins: List<Int> = emptyList()
    /**
     * Clock Source IDs that actually drive the PLAYBACK path: the playback
     * AS interface's bTerminalLink -> USB-streaming Input Terminal ->
     * bCSourceID, followed through Clock Multipliers / Selectors. Empty when
     * the topology can't be resolved (then every parsed source is tried).
     *
     * DACs with a microphone/capture path expose more than one Clock Source
     * (e.g. CrinEar Protocol Micro: 0x1B for the mic, 0x1E for playback).
     * Setting/reading the first one in descriptor order programmed the mic
     * clock and then "verified" it, leaving the real playback clock at its
     * old rate; on an adaptive endpoint that underruns continuously and
     * sounds distorted/hissy.
     */
    private var playbackClockSourceIds: List<Int> = emptyList()
    /** Active clock source ID last selected via setSampleRate(). */
    @Volatile private var activeClockSourceId: Int = -1
    /** Per-Clock-Source supported sample rates discovered via GET_RANGE. */
    private val clockSourceRateMap = mutableMapOf<Int, Set<Int>>()

    /**
     * Parse raw USB descriptors to find all UAC2 Clock Source entity IDs (0x0A)
     * and any Clock Selector entity (0x0B) for dual-oscillator (44.1k + 48k) DACs.
     *
     * @return Primary Clock Source entity ID, or -1 if not found.
     */
    private fun parseClockSourceId(conn: UsbDeviceConnection): Int {
        val raw = conn.rawDescriptors ?: return -1
        val sources = mutableListOf<Int>()
        var selectorId = -1
        val selectorPins = mutableListOf<Int>()

        var i = 0
        var inAudioControl = false

        while (i + 1 < raw.size) {
            val bLength = raw[i].toInt() and 0xFF
            if (bLength < 2) break
            if (i + bLength > raw.size) break

            val bDescriptorType = raw[i + 1].toInt() and 0xFF

            // Interface descriptor (0x04)
            if (bDescriptorType == 0x04 && bLength >= 9) {
                val bInterfaceClass = raw[i + 5].toInt() and 0xFF
                val bInterfaceSubClass = raw[i + 6].toInt() and 0xFF
                // AudioControl = class 1, subclass 1
                inAudioControl = (bInterfaceClass == 1 && bInterfaceSubClass == 1)
            }

            // CS_INTERFACE descriptor (0x24) inside AudioControl
            if (inAudioControl && bDescriptorType == 0x24 && bLength >= 4) {
                val bDescriptorSubtype = raw[i + 2].toInt() and 0xFF
                // CLOCK_SOURCE = 0x0A
                if (bDescriptorSubtype == 0x0A && bLength >= 5) {
                    val bClockID = raw[i + 3].toInt() and 0xFF
                    if (bClockID > 0 && bClockID !in sources) {
                        sources += bClockID
                        Log.i(TAG, "parseClockSourceId: found CLOCK_SOURCE bClockID=0x${bClockID.toString(16)}")
                    }
                } else if (bDescriptorSubtype == 0x0B && bLength >= 5 && selectorId < 0) {
                    // CLOCK_SELECTOR = 0x0B: [bLength, 0x24, 0x0B, bClockID, bNrInPins, baCSourceID(1..p)...]
                    selectorId = raw[i + 3].toInt() and 0xFF
                    val nrPins = raw[i + 4].toInt() and 0xFF
                    for (p in 0 until nrPins) {
                        val off = i + 5 + p
                        if (off < i + bLength) {
                            selectorPins += raw[off].toInt() and 0xFF
                        }
                    }
                    Log.i(TAG, "parseClockSourceId: found CLOCK_SELECTOR id=0x${selectorId.toString(16)} pins=$selectorPins")
                }
            }

            i += bLength
        }

        val playbackClocks = resolvePlaybackClockSources(raw, sources)
        // Playback-path clocks first, so every "try in order" loop below
        // (set / read / range / valid) hits the right entity first.
        parsedClockSourceIds = (playbackClocks + sources).distinct()
        playbackClockSourceIds = playbackClocks
        parsedClockSelectorId = selectorId
        parsedClockSelectorPins = selectorPins
        if (playbackClocks.isNotEmpty()) {
            Log.i(TAG, "parseClockSourceId: playback clock(s)=${playbackClocks.map { "0x" + it.toString(16) }} of ${sources.map { "0x" + it.toString(16) }}")
            trace("playbackClock=${playbackClocks.joinToString(",") { "0x" + it.toString(16) }} allClocks=${sources.joinToString(",") { "0x" + it.toString(16) }}")
        }
        val primary = parsedClockSourceIds.firstOrNull() ?: -1
        activeClockSourceId = primary
        if (primary < 0) {
            Log.w(TAG, "parseClockSourceId: no CLOCK_SOURCE descriptor found")
        }
        return primary
    }

    /**
     * Walks the UAC2 topology from the playback streaming interface to the
     * Clock Source(s) feeding it. Returns an empty list when anything is
     * missing or ambiguous; callers then fall back to descriptor order.
     */
    private fun resolvePlaybackClockSources(raw: ByteArray, allSources: List<Int>): List<Int> = runCatching {
        if (allSources.size <= 1) return@runCatching allSources
        val inputTerminalClock = mutableMapOf<Int, Int>()   // terminal ID -> bCSourceID
        val multiplierSource = mutableMapOf<Int, Int>()     // multiplier ID -> bCSourceID
        val selectorInputs = mutableMapOf<Int, List<Int>>() // selector ID -> pins
        var terminalLink = -1
        var inAudioControl = false
        var currentIface = -1
        var i = 0
        while (i + 1 < raw.size) {
            val bLength = raw[i].toInt() and 0xFF
            if (bLength < 2 || i + bLength > raw.size) break
            val type = raw[i + 1].toInt() and 0xFF
            if (type == 0x04 && bLength >= 9) {
                currentIface = raw[i + 2].toInt() and 0xFF
                val cls = raw[i + 5].toInt() and 0xFF
                val sub = raw[i + 6].toInt() and 0xFF
                inAudioControl = cls == 1 && sub == 1
            } else if (type == 0x24 && bLength >= 4) {
                val subtype = raw[i + 2].toInt() and 0xFF
                if (inAudioControl) {
                    val id = raw[i + 3].toInt() and 0xFF
                    when (subtype) {
                        // INPUT_TERMINAL: [.., bTerminalID, wTerminalType(2), bAssocTerminal, bCSourceID, ..]
                        0x02 -> if (bLength >= 8) inputTerminalClock[id] = raw[i + 7].toInt() and 0xFF
                        // CLOCK_SELECTOR: [.., bClockID, bNrInPins, baCSourceID...]
                        0x0B -> if (bLength >= 5) {
                            val n = raw[i + 4].toInt() and 0xFF
                            selectorInputs[id] = (0 until n).mapNotNull { p ->
                                (i + 5 + p).takeIf { it < i + bLength }?.let { raw[it].toInt() and 0xFF }
                            }
                        }
                        // CLOCK_MULTIPLIER: [.., bClockID, bCSourceID, ..]
                        0x0C -> if (bLength >= 5) multiplierSource[id] = raw[i + 4].toInt() and 0xFF
                    }
                } else if (subtype == 0x01 && bLength >= 4 && terminalLink < 0 &&
                    playbackInterfaceId >= 0 && currentIface == playbackInterfaceId
                ) {
                    // AS_GENERAL of the playback interface: [.., bTerminalLink, ..]
                    terminalLink = raw[i + 3].toInt() and 0xFF
                }
            }
            i += bLength
        }
        val start = inputTerminalClock[terminalLink] ?: return@runCatching emptyList()
        val result = linkedSetOf<Int>()
        val seen = mutableSetOf<Int>()
        fun walk(id: Int) {
            if (!seen.add(id)) return
            when {
                id in allSources -> result += id
                id in multiplierSource -> walk(multiplierSource.getValue(id))
                id in selectorInputs -> selectorInputs.getValue(id).forEach { walk(it) }
            }
        }
        walk(start)
        result.toList()
    }.getOrDefault(emptyList())

    /**
     * Parse raw USB descriptors to find the best (highest bit depth) alt setting
     * for the AudioStreaming interface.
     *
     * Scans AS Format Type I descriptors (CS_INTERFACE 0x02) for bBitResolution
     * and returns the alt setting with the highest value.
     *
     * @return Pair(altSetting, bitDepth), or Pair(1, 16) as default.
     */
    /** Parsed alt setting: (altNumber, bitResolution) */
    private var parsedAltSettings: List<Pair<Int, Int>> = emptyList()

    private fun parseBestAltSetting(conn: UsbDeviceConnection, uacVersion: Int): Pair<Int, Int> {
        val raw = conn.rawDescriptors ?: return Pair(1, 16)
        val altSettings = mutableListOf<Pair<Int, Int>>()
        val altRates = HashMap<Int, AltRates>()
        val altChannels = HashMap<Int, Int>()

        var i = 0
        var currentAlt = 0
        var inAudioStreaming = false
        var bestAlt = 1
        var bestBits = 16

        while (i + 1 < raw.size) {
            val bLength = raw[i].toInt() and 0xFF
            if (bLength < 2) break
            if (i + bLength > raw.size) break

            val bDescriptorType = raw[i + 1].toInt() and 0xFF

            // Interface descriptor (0x04)
            if (bDescriptorType == 0x04 && bLength >= 9) {
                val bInterfaceNumber = raw[i + 2].toInt() and 0xFF
                val bInterfaceClass = raw[i + 5].toInt() and 0xFF
                val bInterfaceSubClass = raw[i + 6].toInt() and 0xFF
                val bAlternateSetting = raw[i + 3].toInt() and 0xFF
                inAudioStreaming = (bInterfaceClass == 1 && bInterfaceSubClass == 2) &&
                    isPlaybackId(bInterfaceNumber)
                if (inAudioStreaming) currentAlt = bAlternateSetting
            }

            if (inAudioStreaming && bDescriptorType == 0x24 && bLength >= 6) {
                val bDescriptorSubtype = raw[i + 2].toInt() and 0xFF
                if (uacVersion == 300 && bDescriptorSubtype == 0x01 && currentAlt > 0) {
                    val fmt = parseUac3AsGeneralFormat(raw, i, bLength)
                    if (fmt != null) {
                        val containerBits = fmt.first * 8
                        trace("alt=$currentAlt uac3 bits=${fmt.second} container=$containerBits")
                        altSettings.add(Pair(currentAlt, containerBits))
                        if (containerBits > bestBits) {
                            bestBits = containerBits
                            bestAlt = currentAlt
                        }
                    }
                } else if (bDescriptorSubtype == 0x01 && uacVersion != 100 && currentAlt > 0 && bLength >= 11) {
                    val nrCh = raw[i + 10].toInt() and 0xFF
                    if (nrCh in 1..16) altChannels[currentAlt] = nrCh
                } else if (bDescriptorSubtype == 0x02) {
                    if (uacVersion == 100 && currentAlt > 0) {
                        val nrCh = raw[i + 4].toInt() and 0xFF
                        if (nrCh in 1..16) altChannels[currentAlt] = nrCh
                    }
                    val bSubslotSize: Int
                    val bBitResolution: Int
                    if (uacVersion == 100) {
                        bSubslotSize = if (bLength >= 7) raw[i + 5].toInt() and 0xFF else 2
                        bBitResolution = if (bLength >= 7) raw[i + 6].toInt() and 0xFF else 16
                    } else {
                        bSubslotSize = raw[i + 4].toInt() and 0xFF
                        bBitResolution = raw[i + 5].toInt() and 0xFF
                    }
                    val containerBits = bSubslotSize * 8
                    Log.i(TAG, "parseBestAltSetting: alt=$currentAlt subslotSize=$bSubslotSize bitResolution=$bBitResolution containerBits=$containerBits")
                    if (uacVersion == 100 && currentAlt > 0 && bLength >= 8) {
                        val samFreqType = raw[i + 7].toInt() and 0xFF
                        val discrete = mutableListOf<Int>()
                        var lo = 0
                        var hi = 0
                        if (samFreqType == 0 && bLength >= 14) {
                            lo = readLeInt24(raw, i + 8)
                            hi = readLeInt24(raw, i + 11)
                        } else {
                            for (k in 0 until samFreqType) {
                                val off = i + 8 + k * 3
                                if (off + 2 < i + bLength) discrete += readLeInt24(raw, off)
                            }
                        }
                        altRates[currentAlt] = AltRates(discrete, lo, hi)
                    }
                    trace("alt=$currentAlt bits=$bBitResolution container=$containerBits ch=${altChannels[currentAlt] ?: "-"} rates=${altRates[currentAlt] ?: "-"}")

                    if (currentAlt > 0) {
                        altSettings.add(Pair(currentAlt, containerBits))
                    }
                    if (containerBits > bestBits && currentAlt > 0) {
                        bestBits = containerBits
                        bestAlt = currentAlt
                    }
                }
            }

            i += bLength
        }

        parsedAltSettings = altSettings
        parsedAltRates = altRates
        parsedAltChannels = altChannels
        Log.i(TAG, "parseBestAltSetting: best alt=$bestAlt bits=$bestBits, all=$altSettings")
        return Pair(bestAlt, bestBits)
    }

    /**
     * Parse the USB Audio Class version from the AudioControl interface header descriptor.
     *
     * Reads the `bcdADC` field (bytes 3–4 of the AC Header CS_INTERFACE descriptor,
     * subtype 0x01) to distinguish UAC 1.0 (0x0100) from UAC 2.0 (0x0200).
     *
     * - UAC 1.0 → returns 100 (simple USB headsets, e.g. Apple EarPods USB-C)
     * - UAC 2.0 → returns 200 (audiophile DACs with Clock Source entities)
     * - Unknown  → returns 0
     *
     * This is used to gate UAC 2.0-only features (exclusive isochronous output,
     * SET_CUR clock control) away from simple headsets that do not implement them.
     */
    fun parseUacVersion(conn: UsbDeviceConnection): Int {
        val raw = conn.rawDescriptors ?: return 0
        val version = parseUacVersionFromDescriptors(raw)
        if (version > 0) {
            Log.i(TAG, "parseUacVersion: detected UAC $version")
        } else {
            Log.w(TAG, "parseUacVersion: no AC Header or protocol descriptor found, returning 0")
        }
        return version
    }

    /**
     * Find the alt setting that matches the given source bit depth exactly.
     * If no exact match, returns the next higher bit depth.
     * Fallback: returns the best (highest) alt setting.
     *
     * @return Pair(altSetting, bitDepth)
     */
    /**
     * Like [findAltSettingForBitDepth] but, when the descriptors state per-alt
     * sample rates (UAC1), only among alts that accept [rateHz]. UAC1 DACs
     * expose different alts for different rate ranges; streaming a rate the
     * selected alt does not support plays garbage.
     */
    fun findAltSetting(targetBitDepth: Int, rateHz: Int, channelCount: Int = 2): Pair<Int, Int> {
        val channelFiltered = if (parsedAltChannels.isNotEmpty() && channelCount > 0) {
            parsedAltSettings.filter { (alt, _) -> (parsedAltChannels[alt] ?: channelCount) == channelCount }
                .ifEmpty { parsedAltSettings }
        } else {
            parsedAltSettings
        }
        val rated = parsedAltRates
        val usable = if (rated.isNotEmpty() && rateHz > 0) {
            channelFiltered.filter { (alt, _) -> rated[alt]?.accepts(rateHz) ?: true }
                .ifEmpty {
                    trace("findAltSetting: no alt states $rateHz Hz for ${channelCount}ch; falling back")
                    channelFiltered
                }
        } else {
            channelFiltered
        }
        val pick = if (usable.isNotEmpty()) {
            usable.firstOrNull { it.second == targetBitDepth }
                ?: usable.filter { it.second > targetBitDepth }.minByOrNull { it.second }
                ?: usable.maxByOrNull { it.second }!!
        } else {
            findAltSettingForBitDepth(targetBitDepth)
        }
        trace("findAltSetting(bits=$targetBitDepth, rate=$rateHz, ch=$channelCount) -> alt=${pick.first} wireBits=${pick.second}")
        return pick
    }

    /** Rates every playback alt states (UAC1); empty when the descriptors do not say. */
    fun statedRatesFor(alt: Int): String = parsedAltRates[alt]?.toString() ?: ""

    fun findAltSettingForBitDepth(targetBitDepth: Int): Pair<Int, Int> {
        if (parsedAltSettings.isEmpty()) {
            val info = cachedDeviceInfo ?: return Pair(1, 16)
            return Pair(info.bestAltSetting, info.bestBitDepth)
        }

        // Exact match
        val exact = parsedAltSettings.firstOrNull { it.second == targetBitDepth }
        if (exact != null) {
            Log.i(TAG, "findAltSettingForBitDepth($targetBitDepth): exact match alt=${exact.first}")
            return exact
        }

        // Next higher
        val higher = parsedAltSettings
                .filter { it.second > targetBitDepth }
                .minByOrNull { it.second }
        if (higher != null) {
            Log.i(TAG, "findAltSettingForBitDepth($targetBitDepth): next higher alt=${higher.first} bits=${higher.second}")
            return higher
        }

        // Fallback to best
        val best = parsedAltSettings.maxByOrNull { it.second } ?: Pair(1, 16)
        Log.i(TAG, "findAltSettingForBitDepth($targetBitDepth): fallback to best alt=${best.first} bits=${best.second}")
        return best
    }

    private var cachedSupportedRates: List<Int> = emptyList()
    private var cachedRawSupportedRates: List<Int> = emptyList()

    /**
     * Close the USB device and release all resources.
     */
    /** True for the playback AS interface, or for any when it is unknown. */
    private fun isPlaybackId(interfaceNumber: Int): Boolean =
        playbackInterfaceId < 0 || interfaceNumber == playbackInterfaceId

    private fun isSameConnectedDevice(device: UsbDevice): Boolean {
        val current = currentDevice ?: return false
        return current.deviceId == device.deviceId &&
            current.deviceName == device.deviceName &&
            current.vendorId == device.vendorId &&
            current.productId == device.productId
    }

    fun isOpenFor(device: UsbDevice): Boolean =
        cachedDeviceInfo != null &&
            connection != null &&
            isSameConnectedDevice(device)

    fun closeDevice() {
        cachedDeviceInfo = null
        clockSourceRateMap.clear()
        parsedClockSourceIds = emptyList()
        playbackClockSourceIds = emptyList()
        parsedClockSelectorId = -1
        parsedClockSelectorPins = emptyList()
        activeClockSourceId = -1
        parsedAltChannels = emptyMap()
        lastRateWriteTrusted = false
        val conn = connection
        val fd = conn?.fileDescriptor ?: -1
        val controlIface = claimedControlInterface
        val streamIface = claimedInterface
        val captureIface = claimedCaptureInterface
        claimedControlInterface = null
        claimedInterface = null
        claimedCaptureInterface = null
        // Park streaming interfaces at zero-bandwidth alt=0 before releasing them so
        // xHCI drops ISO bandwidth cleanly before snd-usb-audio probes the device.
        if (conn != null && captureIface != null) {
            runCatching { parkInterfaceZeroAlt(conn, captureIface.id) }
        }
        if (conn != null && streamIface != null) {
            runCatching { setAltSetting(0) }
        }
        // Release ALL interfaces BEFORE calling USBDEVFS_CONNECT on AudioControl:
        // snd-usb-audio probes AudioControl and immediately claims all AudioStreaming
        // interfaces; if any AudioStreaming interface is still claimed, probe fails with -EBUSY.
        captureIface?.let { iface ->
            runCatching { conn?.releaseInterface(iface) }
        }
        streamIface?.let { iface ->
            runCatching { conn?.releaseInterface(iface) }
        }
        controlIface?.let { iface ->
            runCatching { conn?.releaseInterface(iface) }
        }
        if (fd >= 0) {
            val controlAttachRet = controlIface?.let { iface ->
                runCatching { UsbAudioStream.nativeUsbAttachKernelDriver(fd, iface.id) }.getOrDefault(-1)
            } ?: 0
            streamIface?.let { iface ->
                runCatching { UsbAudioStream.nativeUsbAttachKernelDriver(fd, iface.id) }
            }
            captureIface?.let { iface ->
                runCatching { UsbAudioStream.nativeUsbAttachKernelDriver(fd, iface.id) }
            }
            if (controlAttachRet < 0) {
                // Do not issue USBDEVFS_RESET on close: it power-cycles/re-enumerates
                // the DAC (and can panic buggy vendor kernels), even after unplug.
                Log.w(TAG, "USBDEVFS_CONNECT failed on AudioControl iface=${controlIface?.id}; closing without port reset")
            }
        }
        val hadOpenDevice = conn != null || controlIface != null || streamIface != null || captureIface != null
        runCatching { conn?.close() }
        connection = null
        currentDevice = null
        playbackInterfaceId = -1
        audioControlInterfaceId = 0
        if (hadOpenDevice) {
            Log.i(TAG, "USB device closed")
        }
    }

    /**
     * Queries all hardware-clock sample rates supported by the connected USB DAC.
     * Combines UAC 2.0 Clock Source GET_RANGE (CS_SAM_FREQ_CONTROL = 0x01) across
     * all Clock Source entities (supporting dual-crystal 44.1k+48k DACs) and
     * UAC 1.0 AudioStreaming Format Type I tSamFreq descriptor tables.
     */
    fun querySupportedSampleRates(): List<Int> {
        if (cachedSupportedRates.isNotEmpty()) return cachedSupportedRates
        val conn = connection ?: return emptyList()
        val rates = linkedSetOf<Int>()

        // 1. Probe UAC 2.0 Clock Source GET_RANGE (bRequest = 0x02, wValue = 0x0100).
        //    Never on UAC1: those IDs would address unrelated units.
        val detectedId = cachedDeviceInfo?.clockSourceId ?: -1
        val candidateIds = if (currentUacVersion == 100) emptyList() else buildList {
            if (parsedClockSourceIds.isNotEmpty()) {
                addAll(parsedClockSourceIds)
            } else if (detectedId > 0) {
                add(detectedId)
            } else {
                addAll(listOf(0x05, 0x09, 0x0A, 0x0B, 0x0C, 0x28, 0x29, 0x06, 0x07, 0x08, 0x10, 0x20))
            }
        }.distinct()
        val rangeBuf = ByteArray(258)
        val stopOnFirstHit = parsedClockSourceIds.size <= 1
        for (csId in candidateIds) {
            val wIndex = (csId shl 8) or (audioControlInterfaceId and 0xFF)
            val ret = conn.controlTransfer(
                0xA1,
                0x02,   // GET_RANGE
                0x0100, // CS_SAM_FREQ_CONTROL
                wIndex,
                rangeBuf,
                rangeBuf.size,
                CONTROL_TIMEOUT_MS,
            )
            if (ret >= 14) {
                val csRates = linkedSetOf<Int>()
                val count = (rangeBuf[0].toInt() and 0xFF) or ((rangeBuf[1].toInt() and 0xFF) shl 8)
                val maxEntries = ((ret - 2) / 12).coerceAtMost(count)
                for (idx in 0 until maxEntries) {
                    val base = 2 + idx * 12
                    val dMin = readLeInt32(rangeBuf, base)
                    val dMax = readLeInt32(rangeBuf, base + 4)
                    val dRes = readLeInt32(rangeBuf, base + 8)
                    if (dMin in 8000..1536000 && dMax >= dMin) {
                        csRates += supportedStandardRatesInRange(dMin, dMax, dRes)
                    }
                }
                if (csRates.isNotEmpty()) {
                    clockSourceRateMap[csId] = csRates
                    rates.addAll(csRates)
                    if (stopOnFirstHit && csId !in parsedClockSourceIds) break
                }
            }
        }

        // 2. Parse UAC 1.0 Format Type I discrete/continuous tSamFreq from raw USB descriptors
        val raw = conn.rawDescriptors
        if (raw != null) {
            var i = 0
            var inAudioStreaming = false
            while (i + 1 < raw.size) {
                val bLength = raw[i].toInt() and 0xFF
                if (bLength < 2 || i + bLength > raw.size) break
                val bDescriptorType = raw[i + 1].toInt() and 0xFF
                if (bDescriptorType == 0x04 && bLength >= 9) {
                    val num = raw[i + 2].toInt() and 0xFF
                    val cls = raw[i + 5].toInt() and 0xFF
                    val sub = raw[i + 6].toInt() and 0xFF
                    inAudioStreaming = (cls == 1 && sub == 2) && isPlaybackId(num)
                } else if (inAudioStreaming && bDescriptorType == 0x24 && bLength >= 8) {
                    val subtype = raw[i + 2].toInt() and 0xFF
                    if (subtype == 0x02) { // FORMAT_TYPE
                        val samFreqType = raw[i + 7].toInt() and 0xFF
                        if (samFreqType == 0 && bLength >= 14) {
                            val lower = readLeInt24(raw, i + 8)
                            val upper = readLeInt24(raw, i + 11)
                            if (lower in 8000..1536000) rates += lower
                            if (upper in 8000..1536000) rates += upper
                            rates += supportedStandardRatesInRange(lower, upper, 0)
                        } else if (samFreqType > 0) {
                            for (k in 0 until samFreqType) {
                                val off = i + 8 + k * 3
                                if (off + 2 < i + bLength) {
                                    val freq = readLeInt24(raw, off)
                                    if (freq in 8000..1536000) rates += freq
                                }
                            }
                        }
                    }
                }
                i += bLength
            }
        }

        val sorted = rates.sorted()
        if (sorted.isNotEmpty()) {
            cachedRawSupportedRates = sorted
            cachedSupportedRates = sorted
            Log.i(TAG, "querySupportedSampleRates: DAC hardware clock rates=$sorted (perClock=$clockSourceRateMap)")
        }
        return sorted
    }

    /**
     * Returns all hardware sample rates advertised by the DAC's descriptors without stripping
     * 44.1 kHz high-rate multiples (88.2 / 176.4 / 352.8 / 705.6 kHz). Required for DoP (DSD over PCM)
     * streams which cannot be sample-rate converted without destroying the DoP markers.
     */
    fun queryRawSupportedSampleRates(): List<Int> {
        if (cachedRawSupportedRates.isEmpty()) {
            querySupportedSampleRates()
        }
        return cachedRawSupportedRates
    }

    private fun readLeInt24(buf: ByteArray, offset: Int): Int =
        (buf[offset].toInt() and 0xFF) or
            ((buf[offset + 1].toInt() and 0xFF) shl 8) or
            ((buf[offset + 2].toInt() and 0xFF) shl 16)

    private fun readLeInt32(buf: ByteArray, offset: Int): Int =
        (buf[offset].toInt() and 0xFF) or
            ((buf[offset + 1].toInt() and 0xFF) shl 8) or
            ((buf[offset + 2].toInt() and 0xFF) shl 16) or
            ((buf[offset + 3].toInt() and 0xFF) shl 24)

    private fun selectClockSelectorPinIfNeeded(conn: UsbDeviceConnection, targetClockSourceId: Int) {
        if (parsedClockSelectorId <= 0 || parsedClockSelectorPins.isEmpty()) return
        val pinZeroIndex = parsedClockSelectorPins.indexOf(targetClockSourceId)
        if (pinZeroIndex < 0) return
        val pinNumber = (pinZeroIndex + 1).toByte() // UAC2 Clock Selector pins are 1-based
        val pinData = byteArrayOf(pinNumber)
        val wIndex = (parsedClockSelectorId shl 8) or (audioControlInterfaceId and 0xFF)
        val ret = conn.controlTransfer(
            0x21,
            0x01,   // SET_CUR
            0x0100, // CS_CLOCK_SELECTOR_CONTROL
            wIndex,
            pinData,
            pinData.size,
            CONTROL_TIMEOUT_MS,
        )
        Log.i(TAG, "selectClockSelectorPin: selector=0x${parsedClockSelectorId.toString(16)} -> pin=$pinNumber (csId=0x${targetClockSourceId.toString(16)}, ret=$ret)")
    }

    /**
     * Set the sample rate on a UAC2 Clock Source entity via SET_CUR control transfer,
     * with Clock Selector switching for dual-oscillator DACs and UAC1 Endpoint fallback.
     */
    fun setSampleRate(sampleRateHz: Int): Boolean {
        val conn = connection ?: return false
        lastRateWriteTrusted = false
        if (currentUacVersion == 100) {
            // UAC1 has no Clock Source entities. Blasting UAC2 SET_CUR at
            // guessed entity IDs can hit a Feature/Mixer unit instead and
            // never sets the rate. UAC1 sets it on the streaming endpoint.
            val ok = setUac1EndpointRate(conn, sampleRateHz)
            lastRateWriteTrusted = ok
            trace("setSampleRate($sampleRateHz) UAC1 endpoint: ${if (ok) "OK" else "FAILED"}")
            return ok
        }

        val data = ByteArray(4)
        data[0] = (sampleRateHz and 0xFF).toByte()
        data[1] = ((sampleRateHz shr 8) and 0xFF).toByte()
        data[2] = ((sampleRateHz shr 16) and 0xFF).toByte()
        data[3] = ((sampleRateHz shr 24) and 0xFF).toByte()

        val clockSourceIds = orderClockSourceCandidates(
            sampleRateHz = sampleRateHz,
            playbackClocks = playbackClockSourceIds,
            parsedClocks = parsedClockSourceIds,
            detectedId = cachedDeviceInfo?.clockSourceId ?: -1,
            clockSourceRates = clockSourceRateMap,
        )

        for (csId in clockSourceIds) {
            selectClockSelectorPinIfNeeded(conn, csId)
            val wIndex = (csId shl 8) or (audioControlInterfaceId and 0xFF)
            val ret = conn.controlTransfer(
                    0x21,    // bmRequestType: Host-to-Device, Class, Interface
                    0x01,    // bRequest: SET_CUR
                    0x0100,  // wValue: CS_SAM_FREQ_CONTROL
                    wIndex,
                    data,
                    data.size,
                    CONTROL_TIMEOUT_MS     // timeout ms
            )
            if (ret == data.size) {
                activeClockSourceId = csId
                lastRateWriteTrusted = csId in parsedClockSourceIds ||
                    csId in playbackClockSourceIds ||
                    clockSourceRateMap[csId]?.contains(sampleRateHz) == true
                Log.i(TAG, "setSampleRate($sampleRateHz Hz): SUCCESS with clockSourceId=0x${csId.toString(16)} (wIndex=0x${wIndex.toString(16)}, ret=$ret, trusted=$lastRateWriteTrusted)")
                return true
            }
        }

        // UAC 1.0 fallback: Endpoint SAMPLING_FREQ_CONTROL (bmRequestType=0x22, bRequest=0x01, wValue=0x0100)
        val epOut = cachedDeviceInfo?.endpointOutAddress ?: -1
        if (epOut > 0) {
            val uac1Data = byteArrayOf(
                (sampleRateHz and 0xFF).toByte(),
                ((sampleRateHz shr 8) and 0xFF).toByte(),
                ((sampleRateHz shr 16) and 0xFF).toByte(),
            )
            val ret = conn.controlTransfer(
                0x22,
                0x01,
                0x0100,
                epOut,
                uac1Data,
                uac1Data.size,
                CONTROL_TIMEOUT_MS,
            )
            if (ret == uac1Data.size) {
                lastRateWriteTrusted = true
                Log.i(TAG, "setSampleRate($sampleRateHz Hz): SUCCESS via UAC1 endpoint 0x${epOut.toString(16)}")
                return true
            }
        }

        Log.w(TAG, "setSampleRate($sampleRateHz Hz): all clock source IDs failed, DAC may auto-detect")
        return false
    }

    /**
     * Read the current sample rate from the DAC via UAC2 GET_CUR (or UAC1 Endpoint GET_CUR).
     * This verifies whether our SET_CUR actually took effect.
     */
    fun readSampleRate(): Int {
        val conn = connection ?: return -1
        if (currentUacVersion == 100) {
            val rate = readUac1EndpointRate(conn)
            trace("readSampleRate UAC1 endpoint: ${if (rate > 0) "$rate Hz" else "not supported by the DAC"}")
            return rate
        }
        val data = ByteArray(4)

        val detectedId = cachedDeviceInfo?.clockSourceId ?: -1
        val clockSourceIds = buildList {
            if (activeClockSourceId > 0) add(activeClockSourceId)
            if (parsedClockSourceIds.isNotEmpty()) {
                addAll(parsedClockSourceIds)
            } else if (detectedId > 0) {
                add(detectedId)
            } else {
                addAll(listOf(0x05, 0x09, 0x0A, 0x0B, 0x0C, 0x28, 0x29))
            }
        }.distinct()
        for (csId in clockSourceIds) {
            val wIndex = (csId shl 8) or (audioControlInterfaceId and 0xFF)
            val ret = conn.controlTransfer(
                    0xA1,    // bmRequestType: Device-to-Host, Class, Interface
                    0x01,    // bRequest: GET_CUR (actually CUR is 0x01 for both)
                    0x0100,  // wValue: CS_SAM_FREQ_CONTROL
                    wIndex,
                    data,
                    data.size,
                    CONTROL_TIMEOUT_MS
            )
            if (ret >= 4) {
                val rate = (data[0].toInt() and 0xFF) or
                        ((data[1].toInt() and 0xFF) shl 8) or
                        ((data[2].toInt() and 0xFF) shl 16) or
                        ((data[3].toInt() and 0xFF) shl 24)
                Log.i(TAG, "readSampleRate: GET_CUR clockSourceId=0x${csId.toString(16)} " +
                        "returned $rate Hz (raw=${data.joinToString(",") { "0x${(it.toInt() and 0xFF).toString(16)}" }})")
                return rate
            }
        }

        val epOut = cachedDeviceInfo?.endpointOutAddress ?: -1
        if (epOut > 0) {
            val uac1Data = ByteArray(3)
            val ret = conn.controlTransfer(
                0xA2,
                0x81, // UAC1 GET_CUR
                0x0100,
                epOut,
                uac1Data,
                uac1Data.size,
                CONTROL_TIMEOUT_MS,
            )
            if (ret >= 3) {
                val rate = readLeInt24(uac1Data, 0)
                if (rate in 8000..1536000) {
                    Log.i(TAG, "readSampleRate: UAC1 endpoint 0x${epOut.toString(16)} returned $rate Hz")
                    return rate
                }
            }
        }

        Log.w(TAG, "readSampleRate: all GET_CUR attempts failed")
        return -1
    }

    /**
     * Read the CLOCK_VALID control from the DAC via UAC2 GET_CUR.
     * This checks whether the Clock Source entity's clock is locked and stable
     * after a sample rate change. Standard practice per UAC2 spec: verify clock after SET_CUR before proceeding.
     *
     * UAC2 spec: Clock Source descriptor, CS = 0x02 (CUR_CLOCK_VALID_CONTROL)
     * Returns: true if clock is valid, false if not or on error.
     */
    private fun setUac1EndpointRate(conn: UsbDeviceConnection, rate: Int): Boolean {
        val epOut = cachedDeviceInfo?.endpointOutAddress ?: return false
        if (epOut <= 0) return false
        val data = byteArrayOf(
            (rate and 0xFF).toByte(),
            ((rate shr 8) and 0xFF).toByte(),
            ((rate shr 16) and 0xFF).toByte(),
        )
        // bmRequestType 0x22 = Host-to-Device | Class | Endpoint, SET_CUR (0x01),
        // wValue = SAMPLING_FREQ_CONTROL (0x01) << 8, wIndex = endpoint address.
        return conn.controlTransfer(0x22, 0x01, 0x0100, epOut, data, data.size, CONTROL_TIMEOUT_MS) == data.size
    }

    private fun readUac1EndpointRate(conn: UsbDeviceConnection): Int {
        val epOut = cachedDeviceInfo?.endpointOutAddress ?: return -1
        if (epOut <= 0) return -1
        val data = ByteArray(3)
        val ret = conn.controlTransfer(0xA2, 0x81, 0x0100, epOut, data, data.size, CONTROL_TIMEOUT_MS)
        if (ret < 3) return -1
        val rate = readLeInt24(data, 0)
        return if (rate in 8000..1536000) rate else -1
    }

    /** Text report of what the driver saw and decided, plus raw descriptors. */
    fun diagnosticReport(): String = buildString {
        synchronized(trace) { append(trace) }
        val raw = connection?.rawDescriptors
        if (raw != null) {
            append("descriptors(${raw.size} B):\n")
            raw.toList().chunked(32).forEach { row ->
                append(row.joinToString("") { "%02x".format(it.toInt() and 0xFF) }).append('\n')
            }
        }
    }

    /**
     * Reads UAC2 CLOCK_VALID_CONTROL: `true` when locked, `false` when still locking,
     * or `null` when no clock entity implements the control.
     */
    fun readClockValidState(): Boolean? {
        val conn = connection ?: return null
        val data = ByteArray(1)

        val detectedId = cachedDeviceInfo?.clockSourceId ?: -1
        val clockSourceIds = buildList {
            if (activeClockSourceId > 0) add(activeClockSourceId)
            if (detectedId > 0) add(detectedId)
            addAll(parsedClockSourceIds)
            if (isEmpty()) addAll(listOf(0x05, 0x09, 0x0A, 0x0B, 0x0C, 0x28, 0x29))
        }.distinct()
        for (csId in clockSourceIds) {
            val wIndex = (csId shl 8) or (audioControlInterfaceId and 0xFF)
            val ret = conn.controlTransfer(
                    0xA1,    // bmRequestType: Device-to-Host, Class, Interface
                    0x01,    // bRequest: GET_CUR
                    0x0200,  // wValue: CS=0x02 (CLOCK_VALID_CONTROL), CN=0x00
                    wIndex,
                    data,
                    data.size,
                    CONTROL_TIMEOUT_MS
            )
            if (ret >= 1) {
                val valid = data[0].toInt() and 0x01
                Log.i(TAG, "readClockValid: clockSourceId=0x${csId.toString(16)} valid=$valid")
                return valid == 1
            }
        }
        Log.w(TAG, "readClockValid: all GET_CUR attempts failed")
        return null
    }

    /**
     * Claims and activates a matching capture AudioStreaming ISO IN interface for
     * implicit-feedback pacing when an async playback endpoint has no explicit feedback EP.
     */
    fun prepareImplicitFeedback(rateHz: Int): ImplicitFeedbackInfo? {
        releaseImplicitFeedback()
        val conn = connection ?: return null
        val device = currentDevice ?: return null
        val raw = conn.rawDescriptors ?: return null
        val formats = parseCaptureAltFormats(raw, playbackInterfaceId, currentUacVersion)
        if (formats.isEmpty()) return null

        for (i in 0 until device.interfaceCount) {
            val iface = device.getInterface(i)
            if (iface.interfaceClass != UsbConstants.USB_CLASS_AUDIO ||
                iface.interfaceSubclass != 2 ||
                iface.id == playbackInterfaceId ||
                iface.alternateSetting <= 0
            ) {
                continue
            }
            val fmt = formats[iface.id to iface.alternateSetting] ?: continue
            if (fmt.rates != null && rateHz > 0 && !fmt.rates.accepts(rateHz)) continue
            val epIn = (0 until iface.endpointCount)
                .map { iface.getEndpoint(it) }
                .firstOrNull {
                    it.type == UsbConstants.USB_ENDPOINT_XFER_ISOC &&
                        it.direction == UsbConstants.USB_DIR_IN &&
                        ((it.maxPacketSize and 0x7FF) * (1 + ((it.maxPacketSize shr 11) and 0x03))) > 4
                } ?: continue
            val bpf = fmt.subslotBytes * fmt.channels
            if (bpf <= 0) continue
            val rawMax = epIn.maxPacketSize
            val maxPacket = (rawMax and 0x7FF) * (1 + ((rawMax shr 11) and 0x03))
            if (!conn.claimInterface(iface, true)) {
                Log.w(TAG, "Implicit feedback: failed to claim capture iface=${iface.id}")
                continue
            }
            if (!conn.setInterface(iface)) {
                Log.w(TAG, "Implicit feedback: failed to select capture alt=${iface.alternateSetting} on iface=${iface.id}")
                runCatching { conn.releaseInterface(iface) }
                runCatching { UsbAudioStream.nativeUsbAttachKernelDriver(conn.fileDescriptor, iface.id) }
                continue
            }
            if (currentUacVersion == 100 && rateHz > 0) {
                val singleMatchingRate = fmt.rates?.isSingleRate(rateHz) == true
                val skipRateControl = singleMatchingRate && !fmt.hasRateControl
                if (!skipRateControl) {
                    val rateBytes = byteArrayOf(
                        (rateHz and 0xFF).toByte(),
                        ((rateHz shr 8) and 0xFF).toByte(),
                        ((rateHz shr 16) and 0xFF).toByte(),
                    )
                    val setRet = conn.controlTransfer(0x22, 0x01, 0x0100, epIn.address, rateBytes, rateBytes.size, CONTROL_TIMEOUT_MS)
                    val check = ByteArray(3)
                    val getRet = if (setRet == rateBytes.size) {
                        conn.controlTransfer(0xA2, 0x81, 0x0100, epIn.address, check, check.size, CONTROL_TIMEOUT_MS)
                    } else {
                        -1
                    }
                    val verifiedRate = if (getRet >= 3) readLeInt24(check, 0) else -1
                    if (!acceptsUac1CaptureRate(fmt.hasRateControl, singleMatchingRate, setRet == rateBytes.size, verifiedRate, rateHz)) {
                        Log.w(TAG, "Implicit feedback: capture ep=0x${epIn.address.toString(16)} rate mismatch want=${rateHz}Hz got=${verifiedRate}Hz")
                        runCatching { parkInterfaceZeroAlt(conn, iface.id) }
                        runCatching { conn.releaseInterface(iface) }
                        runCatching { UsbAudioStream.nativeUsbAttachKernelDriver(conn.fileDescriptor, iface.id) }
                        continue
                    }
                }
            }
            claimedCaptureInterface = iface
            Log.i(
                TAG,
                "Implicit feedback active: iface=${iface.id} alt=${iface.alternateSetting} " +
                    "ep=0x${epIn.address.toString(16)} maxPkt=$maxPacket interval=${epIn.interval} bpf=$bpf",
            )
            return ImplicitFeedbackInfo(
                interfaceId = iface.id,
                altSetting = iface.alternateSetting,
                endpointInAddress = epIn.address,
                maxPacketSize = maxPacket,
                interval = epIn.interval.coerceAtLeast(1),
                bytesPerFrame = bpf,
            )
        }
        return null
    }

    fun releaseImplicitFeedback() {
        val captureIface = claimedCaptureInterface ?: return
        claimedCaptureInterface = null
        val conn = connection ?: return
        runCatching { parkInterfaceZeroAlt(conn, captureIface.id) }
        runCatching { conn.releaseInterface(captureIface) }
        runCatching { UsbAudioStream.nativeUsbAttachKernelDriver(conn.fileDescriptor, captureIface.id) }
    }

    private fun parkInterfaceZeroAlt(conn: UsbDeviceConnection, ifaceId: Int) {
        val device = currentDevice ?: return
        val zero = (0 until device.interfaceCount)
            .map { device.getInterface(it) }
            .firstOrNull {
                it.interfaceClass == UsbConstants.USB_CLASS_AUDIO &&
                    it.interfaceSubclass == 2 &&
                    it.id == ifaceId &&
                    it.alternateSetting == 0
            } ?: return
        conn.setInterface(zero)
    }

    private fun parseCaptureAltFormats(
        raw: ByteArray,
        playbackIfaceId: Int,
        uacVersion: Int,
    ): Map<Pair<Int, Int>, CaptureAltFormat> {
        val out = HashMap<Pair<Int, Int>, CaptureAltFormat>()
        var i = 0
        var ifaceId = -1
        var alt = 0
        var inCapture = false
        var channels = 0
        while (i + 1 < raw.size) {
            val bLength = raw[i].toInt() and 0xFF
            if (bLength < 2 || i + bLength > raw.size) break
            val type = raw[i + 1].toInt() and 0xFF
            if (type == 0x04 && bLength >= 9) {
                ifaceId = raw[i + 2].toInt() and 0xFF
                alt = raw[i + 3].toInt() and 0xFF
                val cls = raw[i + 5].toInt() and 0xFF
                val sub = raw[i + 6].toInt() and 0xFF
                inCapture = cls == 1 && sub == 2 && ifaceId != playbackIfaceId && alt > 0
                channels = 0
            } else if (inCapture && type == 0x24 && bLength >= 6) {
                val subtype = raw[i + 2].toInt() and 0xFF
                if (uacVersion == 300 && subtype == 0x01) {
                    val fmt = parseUac3AsGeneralFormat(raw, i, bLength)
                    if (fmt != null) {
                        out[ifaceId to alt] = CaptureAltFormat(fmt.first, 2, null)
                    }
                } else if (subtype == 0x01 && uacVersion != 100 && bLength >= 11) {
                    val nrCh = raw[i + 10].toInt() and 0xFF
                    if (nrCh in 1..8) channels = nrCh
                } else if (subtype == 0x02) {
                    val subslot: Int
                    val ch: Int
                    var rates: AltRates? = null
                    if (uacVersion == 100 && bLength >= 7) {
                        ch = raw[i + 4].toInt() and 0xFF
                        subslot = raw[i + 5].toInt() and 0xFF
                        if (bLength >= 8) {
                            val samFreqType = raw[i + 7].toInt() and 0xFF
                            val discrete = mutableListOf<Int>()
                            var lo = 0
                            var hi = 0
                            if (samFreqType == 0 && bLength >= 14) {
                                lo = readLeInt24(raw, i + 8)
                                hi = readLeInt24(raw, i + 11)
                            } else {
                                for (k in 0 until samFreqType) {
                                    val off = i + 8 + k * 3
                                    if (off + 2 < i + bLength) discrete += readLeInt24(raw, off)
                                }
                            }
                            if (discrete.isNotEmpty() || lo > 0) rates = AltRates(discrete, lo, hi)
                        }
                    } else {
                        subslot = raw[i + 4].toInt() and 0xFF
                        ch = if (channels > 0) channels else 2
                    }
                    if (subslot in 1..4 && ch in 1..8) {
                        out[ifaceId to alt] = CaptureAltFormat(subslot, ch, rates, hasRateControl = false)
                    }
                }
            } else if (inCapture && type == 0x25 && bLength >= 4 && uacVersion == 100) {
                // CS_ENDPOINT EP_GENERAL: bmAttributes bit 0 = sampling frequency control.
                val subtype = raw[i + 2].toInt() and 0xFF
                if (subtype == 0x01 && (raw[i + 3].toInt() and 0x01) != 0) {
                    out[ifaceId to alt]?.let { existing ->
                        out[ifaceId to alt] = existing.copy(hasRateControl = true)
                    }
                }
            }
            i += bLength
        }
        return out
    }

    private data class CaptureAltFormat(
        val subslotBytes: Int,
        val channels: Int,
        val rates: AltRates?,
        val hasRateControl: Boolean = false,
    )

    fun readClockValid(): Boolean = readClockValidState() == true

    /**
     * Set the alternate setting on the streaming interface via Java API.
     * This may properly allocate USB bandwidth, which the native ioctl might not.
     */
    fun setAltSetting(altSetting: Int): Boolean {
        val conn = connection ?: return false
        val device = currentDevice ?: return false

        // Find the UsbInterface with the matching alt setting
        for (i in 0 until device.interfaceCount) {
            val iface = device.getInterface(i)
            if (iface.interfaceClass == UsbConstants.USB_CLASS_AUDIO &&
                iface.interfaceSubclass == 2 &&
                iface.alternateSetting == altSetting &&
                isPlaybackId(iface.id)) {
                val result = conn.setInterface(iface)
                Log.i(TAG, "setAltSetting($altSetting) via Java API: $result " +
                        "(iface id=${iface.id}, endpoints=${iface.endpointCount})")
                return result
            }
        }

        Log.w(TAG, "setAltSetting($altSetting): no matching UsbInterface found, " +
                "trying all AudioStreaming interfaces...")

        // Fallback: try any AudioStreaming interface with matching alt
        for (i in 0 until device.interfaceCount) {
            val iface = device.getInterface(i)
            if (iface.interfaceClass == UsbConstants.USB_CLASS_AUDIO &&
                iface.interfaceSubclass == 2) {
                Log.d(TAG, "  interface $i: id=${iface.id} alt=${iface.alternateSetting} " +
                        "endpoints=${iface.endpointCount}")
            }
        }

        return false
    }

}

/**
 * Expands a UAC clock/format rate interval to common sample rates that the
 * interval actually permits. A zero resolution means the interval is
 * continuous; a positive resolution admits rates aligned from [minimumHz].
 */
fun supportedStandardRatesInRange(minimumHz: Int, maximumHz: Int, resolutionHz: Int): Set<Int> {
    if (minimumHz <= 0 || maximumHz < minimumHz) return emptySet()
    val standardRates = intArrayOf(
        44100, 48000, 88200, 96000, 176400, 192000, 352800, 384000, 705600, 768000,
    )
    return buildSet {
        add(minimumHz)
        add(maximumHz)
        for (rate in standardRates) {
            if (rate in minimumHz..maximumHz &&
                (resolutionHz <= 0 || (rate - minimumHz) % resolutionHz == 0)
            ) {
                add(rate)
            }
        }
    }
}

/**
 * Orders UAC2 clock source candidates for [sampleRateHz].
 * Clocks whose GET_RANGE explicitly answered without [sampleRateHz] are skipped so a
 * bridge that echoes unsupported SET_CUR values is never mistaken for a valid clock.
 */
fun orderClockSourceCandidates(
    sampleRateHz: Int,
    playbackClocks: List<Int>,
    parsedClocks: List<Int>,
    detectedId: Int,
    clockSourceRates: Map<Int, Set<Int>>,
): List<Int> {
    val allowed = playbackClocks.ifEmpty { parsedClocks }.distinct()
    if (allowed.isNotEmpty()) {
        val matching = allowed
            .filter { id -> clockSourceRates[id]?.contains(sampleRateHz) == true }
            .sortedByDescending { id -> clockSourceRates[id]?.size ?: 0 }
        val unknown = allowed.filter { id -> clockSourceRates[id].isNullOrEmpty() }
        return (matching + unknown).distinct()
    }
    val discoveredMatches = clockSourceRates.entries
        .filter { sampleRateHz in it.value }
        .sortedByDescending { it.value.size }
        .map { it.key }
    if (discoveredMatches.isNotEmpty()) return discoveredMatches
    if (detectedId > 0) {
        val known = clockSourceRates[detectedId]
        return if (known.isNullOrEmpty()) listOf(detectedId) else emptyList()
    }
    return listOf(
        0x05, 0x09, 0x0A, 0x0B, 0x0C, 0x0D,
        0x28, 0x29, 0x2A, 0x06, 0x07, 0x08,
        0x10, 0x11, 0x12, 0x20, 0x21, 0x22,
    )
}

/**
 * Detects USB Audio Class version (100 / 200 / 300) from raw configuration descriptors.
 * UAC 3.0 removes bcdADC from the AC Header, so bInterfaceProtocol (0x30) takes precedence.
 */
fun parseUacVersionFromDescriptors(raw: ByteArray): Int {
    var i = 0
    var inAudioControl = false
    var protocolHint = 0
    while (i + 1 < raw.size) {
        val bLength = raw[i].toInt() and 0xFF
        if (bLength < 2 || i + bLength > raw.size) break
        val bDescriptorType = raw[i + 1].toInt() and 0xFF
        if (bDescriptorType == 0x04 && bLength >= 9) {
            val cls = raw[i + 5].toInt() and 0xFF
            val sub = raw[i + 6].toInt() and 0xFF
            val proto = raw[i + 7].toInt() and 0xFF
            inAudioControl = (cls == 1 && sub == 1)
            if (inAudioControl) {
                when (proto) {
                    0x30 -> return 300
                    0x20 -> protocolHint = 200
                    0x00 -> if (protocolHint == 0) protocolHint = 100
                }
            }
        } else if (inAudioControl && bDescriptorType == 0x24 && bLength >= 5) {
            val subtype = raw[i + 2].toInt() and 0xFF
            if (subtype == 0x01) {
                if (protocolHint == 200) return 200
                val bcdLo = raw[i + 3].toInt() and 0xFF
                val bcdHi = raw[i + 4].toInt() and 0xFF
                val bcd = (bcdHi shl 8) or bcdLo
                return when (bcdHi) {
                    1 -> 100
                    2 -> 200
                    3 -> 300
                    else -> when (bcd) {
                        0x0100 -> 100
                        0x0200 -> 200
                        0x0300 -> 300
                        else -> protocolHint
                    }
                }
            }
        }
        i += bLength
    }
    return protocolHint
}

/**
 * Parses a UAC 3.0 AS_GENERAL descriptor (subtype 0x01) into (subslotSizeBytes, bitResolution)
 * when bmFormats advertises PCM (bit 0). Returns null for non-PCM or short descriptors.
 */
fun parseUac3AsGeneralFormat(raw: ByteArray, offset: Int, length: Int): Pair<Int, Int>? {
    if (length < 16 || offset < 0 || offset + 16 > raw.size) return null
    val bmFormats = (raw[offset + 10].toInt() and 0xFF) or
        ((raw[offset + 11].toInt() and 0xFF) shl 8) or
        ((raw[offset + 12].toInt() and 0xFF) shl 16) or
        ((raw[offset + 13].toInt() and 0xFF) shl 24)
    if ((bmFormats and 0x01) == 0) return null
    val subslotSize = raw[offset + 14].toInt() and 0xFF
    val bitResolution = raw[offset + 15].toInt() and 0xFF
    if (subslotSize !in 1..4 || bitResolution !in 8..32) return null
    return Pair(subslotSize, bitResolution)
}

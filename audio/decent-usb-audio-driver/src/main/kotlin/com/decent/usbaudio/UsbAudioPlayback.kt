package com.decent.usbaudio

import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice

/** Capture-only remotes also expose AudioStreaming interfaces. */
fun UsbDevice.hasAudioPlayback(): Boolean =
    (0 until interfaceCount).any { index ->
        val iface = getInterface(index)
        iface.interfaceClass == UsbConstants.USB_CLASS_AUDIO &&
            iface.interfaceSubclass == 2 &&
            (0 until iface.endpointCount).any { endpointIndex ->
                val endpoint = iface.getEndpoint(endpointIndex)
                endpoint.type == UsbConstants.USB_ENDPOINT_XFER_ISOC &&
                    endpoint.direction == UsbConstants.USB_DIR_OUT
            }
    }

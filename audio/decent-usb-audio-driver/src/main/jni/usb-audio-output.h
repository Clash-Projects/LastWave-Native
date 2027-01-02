/**
 * @file usb-audio-output.h
 * @brief Direct USB audio output context for bit-perfect playback.
 *
 * Pipeline architecture:
 * - URB ring sized from the selected USB buffer duration
 * - Each URB = 8 ISO packets (1ms of audio at high-speed)
 * - URBs complete in FIFO order (ISO_ASAP guarantees this)
 * - URB addresses stay stable until transfers are drained
 */

#pragma once

#include <atomic>
#include <cstdint>
#include <linux/usbdevice_fs.h>

/**
 * Number of isochronous packets per URB submission.
 * At USB high-speed (125us microframes), 8 packets = 1ms of audio.
 */
#define USB_AUDIO_PACKETS_PER_URB 8

/**
 * Max bytes per URB data buffer.
 * Generously sized (16 KB) for 352.8/384/768 kHz 32-bit stereo and bInterval > 1
 * endpoints so residual buffers and URB slots never overflow or drop frames.
 */
#define USB_AUDIO_URB_BUFFER_SIZE 16384

struct UrbSlot {
    alignas(usbdevfs_urb) uint8_t urbStorage[
            sizeof(usbdevfs_urb) + USB_AUDIO_PACKETS_PER_URB * sizeof(usbdevfs_iso_packet_desc)];

    usbdevfs_urb *urb() { return reinterpret_cast<usbdevfs_urb *>(urbStorage); }
};

/**
 * Aggregate state for one USB audio output stream.
 */
struct UsbAudioContext {
    int fd;
    int interfaceId;
    int endpointOut;
    int endpointFeedback;
    int32_t sampleRate;
    int32_t channelCount;
    int32_t bitDepth;
    int32_t bytesPerSample;
    int32_t bytesPerFrame;
    int32_t maxPacketSize;
    int32_t dataInterval;
    int32_t feedbackPacketSize;
    int32_t feedbackInterval;
    int32_t usbSpeed;

    std::atomic<bool> running;

    /** Scratch buffer for PCM format conversion (float -> int16/24/32). */
    uint8_t *transferBuffer;
    int32_t transferBufferCapacity;

    int64_t framesWritten;
    std::atomic<uint64_t> shortPackets;
    std::atomic<uint64_t> failedUrbs;
    std::atomic<uint64_t> reapTimeouts;
    std::atomic<uint64_t> oversizedPackets;
    bool interfaceClaimed;

    // ── Ring buffer ─────────────────────────────────────────────
    /** Pre-allocated URB slots. Never freed during streaming. */
    UrbSlot *ring;
    uint8_t *ringPcm;
    int slotBytes;
    int ringCapacity;
    int targetUrbs;

    /** Index of next slot to fill and submit (wraps modulo ringCapacity). */
    int submitIdx;

    /** Index of next slot to reap (wraps modulo ringCapacity). */
    int reapIdx;

    /** Number of URBs currently submitted and not yet reaped. */
    int urbsInFlight;

    /** Fractional accumulator for sample-rate-to-packet-size conversion. */
    double frameAccumulator;

    /**
     * Frames per microframe, calibrated from the DAC's async feedback endpoint.
     * More accurate than the nominal sampleRate/8000.0 calculation because it
     * reflects the DAC's actual hardware clock frequency.
     * E.g., nominal 44100Hz = 5.5125 fpmf, but DAC may report 5.5127 (44101.6Hz).
     * Without calibration, the drift causes periodic pops as the DAC's internal
     * buffer underflows or overflows.
     */
    double calibratedFpmf;

    /**
     * Residual buffer for bytes that didn't align to a complete frame
     * at the end of a write() call. Prepended to the next call's data
     * to avoid micro-discontinuities (pops) at buffer boundaries.
     * Max size = bytesPerFrame - 1 (e.g., 7 bytes for 32-bit stereo).
     */
    uint8_t residualBuffer[USB_AUDIO_URB_BUFFER_SIZE];
    int residualBytes;

    // ── Continuous feedback ─────────────────────────────────────
    /**
     * Dedicated URB for the async feedback endpoint. Submitted at start
     * and continuously recycled during streaming. When the reap loop
     * gets this URB instead of an audio URB, it updates calibratedFpmf
     * and resubmits — tracking the DAC's actual clock in real-time.
     * Effective polling interval is ~1 ms (the host controller schedules
     * the feedback endpoint once per microframe).
     */
    struct usbdevfs_urb *feedbackUrb;
    uint8_t feedbackBuffer[4];
    bool feedbackInFlight;
    /**
     * Off by default: feedback URBs sharing the audio reap queue on one usbdevfs
     * fd disrupted ISO OUT timing on some Android xHCI hosts. Enabled per device
     * by UsbAudioDevice.needsContinuousFeedback for DACs that need it.
     */
    bool continuousFeedback;
};

// ── Functions accessible from native-audio-engine ──────────────────

/**
 * Submit PCM data (already in the target bit depth) to the USB pipeline.
 * Blocks when the URB ring is full (natural backpressure from DAC clock).
 */
void submitPcmToUrbs(UsbAudioContext *ctx, const uint8_t *pcmData, int totalBytes);

/** 16-bit → 32-bit: shift left 16. */
void padInt16ToInt32(const uint8_t *src, uint8_t *dst, int numSamples);

/** 24-bit packed (3 bytes/sample) → 32-bit: sign-extend + shift left 8. */
void padInt24ToInt32(const uint8_t *src, uint8_t *dst, int numSamples);

/** int32 (24-bit sign-extended from libFLAC) → 32-bit: shift left 8. */
void shiftInt32From24(const uint8_t *src, uint8_t *dst, int numSamples);

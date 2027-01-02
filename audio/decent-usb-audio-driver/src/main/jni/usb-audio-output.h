/**
 * @file usb-audio-output.h
 * @brief Direct USB audio output context for bit-perfect playback.
 *
 * Pipeline architecture:
 * - Bounded producer-consumer PCM FIFO fed by ExclusiveUsbWriter
 * - Dedicated urgent-audio native worker thread waiting on poll(usbFd, eventFd)
 * - URB ring sized from the selected USB buffer duration
 * - Each URB = 8 ISO packets (1ms of audio at high-speed)
 * - URBs complete in FIFO order (ISO_ASAP guarantees this)
 * - URB addresses stay stable until transfers are drained
 */

#pragma once

#include <atomic>
#include <condition_variable>
#include <cstddef>
#include <cstdint>
#include <linux/usbdevice_fs.h>
#include <mutex>
#include <thread>

/**
 * Number of isochronous packets per URB submission.
 * At USB high-speed (125us microframes), 8 packets = 1ms of audio.
 */
#define USB_AUDIO_PACKETS_PER_URB 8

/**
 * Max bytes per URB data buffer.
 * Generously sized (16 KB) for 352.8/384/768 kHz 32-bit stereo and bInterval > 1
 * endpoints so URB slots never overflow or drop frames.
 */
#define USB_AUDIO_URB_BUFFER_SIZE 16384

struct UrbSlot {
    alignas(usbdevfs_urb) uint8_t urbStorage[
            sizeof(usbdevfs_urb) + USB_AUDIO_PACKETS_PER_URB * sizeof(usbdevfs_iso_packet_desc)];
    size_t musicBytes = 0;
    uint64_t epoch = 0;

    usbdevfs_urb *urb() { return reinterpret_cast<usbdevfs_urb *>(urbStorage); }
};

/**
 * Aggregate state for one USB audio output stream.
 */
struct UsbAudioContext {
    int fd = -1;
    int wakeFd = -1;
    int interfaceId = 0;
    int endpointOut = 0;
    int endpointFeedback = 0;
    int32_t sampleRate = 0;
    int32_t channelCount = 0;
    int32_t bitDepth = 0;
    int32_t bytesPerSample = 0;
    int32_t bytesPerFrame = 0;
    int32_t maxPacketSize = 0;
    int32_t dataInterval = 1;
    int32_t feedbackPacketSize = 4;
    int32_t feedbackInterval = 1;
    int32_t usbSpeed = 0;

    std::atomic<bool> running{false};
    std::atomic<bool> workerStop{false};
    std::atomic<bool> paused{false};

    /** Scratch buffer for PCM format conversion on the Java writer thread. */
    uint8_t *transferBuffer = nullptr;
    int32_t transferBufferCapacity = 0;

    std::atomic<int64_t> framesWritten{0};
    std::atomic<uint64_t> acceptedMusicBytes{0};
    std::atomic<uint64_t> flushEpoch{0};
    std::atomic<uint64_t> shortPackets{0};
    std::atomic<uint64_t> failedUrbs{0};
    std::atomic<uint64_t> reapTimeouts{0};
    std::atomic<uint64_t> oversizedPackets{0};
    std::atomic<uint64_t> starvedEvents{0};
    bool interfaceClaimed = false;

    // ── Producer-consumer PCM FIFO (guarded by ioMutex) ─────────
    std::mutex ioMutex;
    std::condition_variable spaceCv;
    uint8_t *pcmFifo = nullptr;
    size_t fifoCapacity = 0;
    size_t fifoHead = 0;
    size_t fifoTail = 0;
    size_t fifoSize = 0;
    bool flushPending = false;
    bool eosPending = false;
    bool isDop = false;
    uint8_t lastDopMarker = 0xFA;
    std::atomic<bool> submittingUrb{false};
    std::thread workerThread;

    // ── URB ring (owned by workerThread while running) ──────────
    UrbSlot *ring = nullptr;
    uint8_t *ringPcm = nullptr;
    int slotBytes = 0;
    int ringCapacity = 0;
    std::atomic<int32_t> targetUrbs{0};
    int submitIdx = 0;
    int reapIdx = 0;
    std::atomic<int> urbsInFlight{0};
    bool hadSubmittedUrb = false;
    bool starvedLatched = false;

    /** Fractional accumulator for sample-rate-to-packet-size conversion. */
    double frameAccumulator = 0.0;

    /** Frames per microframe, calibrated from the DAC's async feedback endpoint. */
    double calibratedFpmf = 0.0;

    // ── Continuous feedback (owned by workerThread while running) ─
    struct usbdevfs_urb *feedbackUrb = nullptr;
    uint8_t feedbackBuffer[4] = {};
    bool feedbackInFlight = false;
    bool continuousFeedback = false;
    int feedbackErrors = 0;

    // ── Implicit feedback capture ring (owned by workerThread while running) ─
    static constexpr int kCaptureUrbCount = 4;
    struct CaptureSlot {
        struct usbdevfs_urb *urb = nullptr;
        uint8_t *buffer = nullptr;
        bool inFlight = false;
    };
    int captureEndpoint = 0;
    int captureMaxPacket = 0;
    int captureInterval = 1;
    int captureBytesPerFrame = 0;
    bool implicitFeedback = false;
    int captureErrors = 0;
    int64_t captureWindowFrames = 0;
    int captureWindowPackets = 0;
    CaptureSlot captureSlots[kCaptureUrbCount]{};
};

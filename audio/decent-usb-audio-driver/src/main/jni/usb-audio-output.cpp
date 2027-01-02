/**
 * @file usb-audio-output.cpp
 * @brief Direct USB audio output via Linux usbdevfs isochronous transfers.
 *
 * Pipeline: Java writer pushes converted PCM into a bounded circular FIFO; a
 * dedicated urgent-audio native worker thread waits on poll(usbFd, eventFd),
 * reaps completed audio/feedback URBs immediately, and submits full ISO URBs
 * directly from the FIFO without hot-path allocations or busy-sleep polling.
 */

#include "usb-audio-output.h"

#include <android/log.h>
#include <algorithm>
#include <cerrno>
#include <cmath>
#include <cstdlib>
#include <cstring>
#include <jni.h>
#include <linux/usb/ch9.h>
#include <linux/usbdevice_fs.h>
#include <memory>
#include <new>
#include <poll.h>
#include <sys/eventfd.h>
#include <sys/ioctl.h>
#include <sys/resource.h>
#include <time.h>
#include <unistd.h>
#include <unordered_map>

#ifndef USBDEVFS_URB_ISO_ASAP
#define USBDEVFS_URB_ISO_ASAP 0x02
#endif

#define TAG "UsbAudioOutput"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO,  TAG, __VA_ARGS__)
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN,  TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, TAG, __VA_ARGS__)

// ── Float / integer PCM conversions ─────────────────────────────────

static inline float clampf(float v) { return v > 1.0f ? 1.0f : (v < -1.0f ? -1.0f : v); }

static void convertFloatToInt16(const float *src, uint8_t *dst, int n) {
    auto *out = reinterpret_cast<int16_t *>(dst);
    for (int i = 0; i < n; i++) {
        float s = clampf(src[i]) * 32768.0f;
        long v = std::lrintf(s);
        if (v > 32767L) v = 32767L;
        if (v < -32768L) v = -32768L;
        out[i] = static_cast<int16_t>(v);
    }
}

static void convertFloatToInt24(const float *src, uint8_t *dst, int n) {
    for (int i = 0; i < n; i++) {
        float s = clampf(src[i]) * 8388608.0f;
        long v = std::lrintf(s);
        if (v > 8388607L) v = 8388607L;
        if (v < -8388608L) v = -8388608L;
        dst[i * 3] = static_cast<uint8_t>(v & 0xFF);
        dst[i * 3 + 1] = static_cast<uint8_t>((v >> 8) & 0xFF);
        dst[i * 3 + 2] = static_cast<uint8_t>((v >> 16) & 0xFF);
    }
}

static void convertFloatToInt32(const float *src, uint8_t *dst, int n) {
    auto *out = reinterpret_cast<int32_t *>(dst);
    for (int i = 0; i < n; i++) {
        // Double preserves all 32 integer bits; float32 only holds a 24-bit mantissa.
        double s = static_cast<double>(clampf(src[i])) * 2147483648.0;
        long long v = std::llround(s);
        if (v > 2147483647LL) v = 2147483647LL;
        if (v < -2147483648LL) v = -2147483648LL;
        out[i] = static_cast<int32_t>(v);
    }
}

static void padInt16ToInt24(const uint8_t *src, uint8_t *dst, int numSamples) {
    for (int i = 0; i < numSamples; i++) {
        dst[i * 3] = 0;
        dst[i * 3 + 1] = src[i * 2];
        dst[i * 3 + 2] = src[i * 2 + 1];
    }
}

static void padInt16ToInt32(const uint8_t *src, uint8_t *dst, int numSamples) {
    auto *out = reinterpret_cast<int32_t *>(dst);
    auto *in16 = reinterpret_cast<const int16_t *>(src);
    for (int i = 0; i < numSamples; i++) {
        out[i] = static_cast<int32_t>(static_cast<uint32_t>(static_cast<int32_t>(in16[i])) << 16);
    }
}

static void padInt24ToInt32(const uint8_t *src, uint8_t *dst, int numSamples) {
    auto *out = reinterpret_cast<int32_t *>(dst);
    for (int i = 0; i < numSamples; i++) {
        uint32_t b0 = static_cast<uint32_t>(src[i * 3]);
        uint32_t b1 = static_cast<uint32_t>(src[i * 3 + 1]);
        uint32_t b2 = static_cast<uint32_t>(src[i * 3 + 2]);
        uint32_t u = (b2 << 16) | (b1 << 8) | b0;
        if (u & 0x800000) u |= 0xFF000000;
        out[i] = static_cast<int32_t>(u << 8);
    }
}

static void packInt32ToInt24(const uint8_t *src, uint8_t *dst, int numSamples) {
    for (int i = 0; i < numSamples; i++) {
        dst[i * 3] = src[i * 4 + 1];
        dst[i * 3 + 1] = src[i * 4 + 2];
        dst[i * 3 + 2] = src[i * 4 + 3];
    }
}

static void packInt24ToInt16(const uint8_t *src, uint8_t *dst, int numSamples) {
    for (int i = 0; i < numSamples; i++) {
        dst[i * 2] = src[i * 3 + 1];
        dst[i * 2 + 1] = src[i * 3 + 2];
    }
}

static void packInt32ToInt16(const uint8_t *src, uint8_t *dst, int numSamples) {
    for (int i = 0; i < numSamples; i++) {
        dst[i * 2] = src[i * 4 + 2];
        dst[i * 2 + 1] = src[i * 4 + 3];
    }
}

// ── Time and wakeup helpers ─────────────────────────────────────────

static int64_t monotonicMs() {
    struct timespec ts{};
    clock_gettime(CLOCK_MONOTONIC, &ts);
    return static_cast<int64_t>(ts.tv_sec) * 1000LL + ts.tv_nsec / 1000000LL;
}

static void signalWakeFd(UsbAudioContext *ctx) {
    if (ctx->wakeFd < 0) return;
    uint64_t one = 1;
    ssize_t ignored;
    do {
        ignored = write(ctx->wakeFd, &one, sizeof(one));
    } while (ignored < 0 && errno == EINTR);
    (void)ignored;
}

static void clearWakeFd(UsbAudioContext *ctx) {
    if (ctx->wakeFd < 0) return;
    uint64_t value = 0;
    ssize_t ignored;
    do {
        ignored = read(ctx->wakeFd, &value, sizeof(value));
    } while (ignored < 0 && errno == EINTR);
    (void)ignored;
}

static void markStopped(UsbAudioContext *ctx, bool stopWorker = false) {
    {
        // Mutate shutdown flags under ioMutex so a writer checking the predicate
        // cannot miss spaceCv.notify_all() and hang forever in join().
        std::lock_guard<std::mutex> lock(ctx->ioMutex);
        ctx->running.store(false);
        if (stopWorker) ctx->workerStop.store(true);
    }
    ctx->spaceCv.notify_all();
    signalWakeFd(ctx);
}

// ── Ring buffer and FIFO management ─────────────────────────────────

constexpr int kMaxBufferMs = 480;

static int packetPeriodMicroframes(const UsbAudioContext *ctx) {
    const int exponent = std::clamp(ctx->dataInterval, 1, 16) - 1;
    return (ctx->usbSpeed == USB_SPEED_FULL ? 8 : 1) << exponent;
}

static int bufferUrbCount(const UsbAudioContext *ctx, int bufferMs) {
    const int urbUs = packetPeriodMicroframes(ctx) * 125 * USB_AUDIO_PACKETS_PER_URB;
    const int requestedUs = std::clamp(bufferMs, 40, kMaxBufferMs) * 1000;
    return std::max(1, (requestedUs + urbUs - 1) / urbUs);
}

static bool allocBuffers(UsbAudioContext *ctx, int bufferMs) {
    ctx->ringCapacity = bufferUrbCount(ctx, kMaxBufferMs);
    ctx->targetUrbs.store(
            std::min(bufferUrbCount(ctx, bufferMs), ctx->ringCapacity),
            std::memory_order_relaxed);
    const int maxPacketBytes = USB_AUDIO_URB_BUFFER_SIZE / USB_AUDIO_PACKETS_PER_URB;
    ctx->slotBytes = ctx->maxPacketSize > 0
            ? std::min(ctx->maxPacketSize, maxPacketBytes) * USB_AUDIO_PACKETS_PER_URB
            : USB_AUDIO_URB_BUFFER_SIZE;
    if (ctx->slotBytes <= 0 || ctx->bytesPerFrame <= 0) return false;
    ctx->ring = static_cast<UrbSlot *>(calloc(ctx->ringCapacity, sizeof(UrbSlot)));
    ctx->ringPcm = static_cast<uint8_t *>(malloc(
            static_cast<size_t>(ctx->ringCapacity) * ctx->slotBytes));
    ctx->fifoCapacity = std::max<size_t>(static_cast<size_t>(ctx->slotBytes) * 8, 128u * 1024u);
    ctx->pcmFifo = static_cast<uint8_t *>(malloc(ctx->fifoCapacity));
    return ctx->ring && ctx->ringPcm && ctx->pcmFifo;
}

static void freeBuffers(UsbAudioContext *ctx) {
    free(ctx->pcmFifo);
    ctx->pcmFifo = nullptr;
    free(ctx->ringPcm);
    ctx->ringPcm = nullptr;
    free(ctx->ring);
    ctx->ring = nullptr;
}

static void setBufferDuration(UsbAudioContext *ctx, int bufferMs) {
    const int clamped = std::min(bufferUrbCount(ctx, bufferMs), std::max(1, ctx->ringCapacity));
    ctx->targetUrbs.store(clamped, std::memory_order_relaxed);
}

// ── Continuous feedback ─────────────────────────────────────────────

static bool allocFeedbackUrb(UsbAudioContext *ctx) {
    const size_t sz = sizeof(struct usbdevfs_urb) + sizeof(struct usbdevfs_iso_packet_desc);
    ctx->feedbackUrb = static_cast<struct usbdevfs_urb *>(calloc(1, sz));
    if (!ctx->feedbackUrb) return false;
    ctx->feedbackInFlight = false;
    memset(ctx->feedbackBuffer, 0, sizeof(ctx->feedbackBuffer));
    return true;
}

static constexpr int kMaxFeedbackErrors = 3;

static void recordFeedbackError(UsbAudioContext *ctx, const char *reason) {
    if (++ctx->feedbackErrors >= kMaxFeedbackErrors) {
        ctx->continuousFeedback = false;
        LOGW("Disabling continuous feedback after %d errors (%s); keeping nominal rate",
             ctx->feedbackErrors, reason);
    }
}

static bool submitFeedbackUrb(UsbAudioContext *ctx) {
    if (!ctx->continuousFeedback || ctx->endpointFeedback <= 0 || !ctx->feedbackUrb ||
        ctx->feedbackInFlight) {
        return false;
    }

    struct usbdevfs_urb *u = ctx->feedbackUrb;
    const size_t sz = sizeof(struct usbdevfs_urb) + sizeof(struct usbdevfs_iso_packet_desc);
    memset(u, 0, sz);
    u->type = USBDEVFS_URB_TYPE_ISO;
    u->flags = USBDEVFS_URB_ISO_ASAP;
    u->endpoint = static_cast<unsigned char>(ctx->endpointFeedback);
    u->buffer = ctx->feedbackBuffer;
    u->buffer_length = ctx->feedbackPacketSize;
    u->number_of_packets = 1;
    u->iso_frame_desc[0].length = ctx->feedbackPacketSize;

    if (ioctl(ctx->fd, USBDEVFS_SUBMITURB, u) < 0) {
        LOGW("submitFeedbackUrb: failed errno=%d (%s)", errno, strerror(errno));
        recordFeedbackError(ctx, "submit failed");
        return false;
    }
    ctx->feedbackInFlight = true;
    return true;
}

static std::atomic<int64_t> g_feedbackCount{0};

static void handleFeedbackCompletion(UsbAudioContext *ctx) {
    ctx->feedbackInFlight = false;
    const int64_t count = g_feedbackCount.fetch_add(1, std::memory_order_relaxed) + 1;

    const auto &desc = ctx->feedbackUrb->iso_frame_desc[0];
    if (ctx->feedbackUrb->status != 0 || desc.status != 0 ||
        desc.actual_length < static_cast<unsigned>(ctx->feedbackPacketSize)) {
        recordFeedbackError(ctx, "short or failed feedback URB");
    } else {
        uint8_t *fb = ctx->feedbackBuffer;
        uint32_t raw = fb[0] | (fb[1] << 8) | (fb[2] << 16);
        if (ctx->feedbackPacketSize == 4) raw |= static_cast<uint32_t>(fb[3]) << 24;
        double newFpmf = raw / (ctx->feedbackPacketSize == 3 ? 16384.0 : 65536.0);

        const double period = ctx->usbSpeed == USB_SPEED_FULL
                ? packetPeriodMicroframes(ctx) / 8.0
                : packetPeriodMicroframes(ctx);
        const double nominal = ctx->sampleRate * packetPeriodMicroframes(ctx) / 8000.0;
        newFpmf *= period;
        if (newFpmf > nominal * 0.99 && newFpmf < nominal * 1.01) {
            ctx->feedbackErrors = 0;
            ctx->calibratedFpmf = newFpmf;
            if (count % 10000 == 0) {
                LOGI("Feedback #%lld: fpmf=%.4f (%.1f Hz)",
                     static_cast<long long>(count), newFpmf, newFpmf * 8000.0);
            }
        } else {
            recordFeedbackError(ctx, "out-of-range feedback rate");
        }
    }

    if (ctx->running.load() && !ctx->workerStop.load() && ctx->continuousFeedback) {
        submitFeedbackUrb(ctx);
    }
}

// ── Implicit feedback (capture-stream pacing) ───────────────────────

static void freeCaptureRing(UsbAudioContext *ctx) {
    for (int i = 0; i < UsbAudioContext::kCaptureUrbCount; ++i) {
        free(ctx->captureSlots[i].urb);
        ctx->captureSlots[i].urb = nullptr;
        free(ctx->captureSlots[i].buffer);
        ctx->captureSlots[i].buffer = nullptr;
        ctx->captureSlots[i].inFlight = false;
    }
}

static bool allocCaptureRing(UsbAudioContext *ctx) {
    const int pktBytes = std::min(ctx->captureMaxPacket, USB_AUDIO_URB_BUFFER_SIZE / USB_AUDIO_PACKETS_PER_URB);
    if (pktBytes <= 4 || ctx->captureBytesPerFrame <= 0) return false;
    ctx->captureMaxPacket = pktBytes;
    const size_t urbSz = sizeof(struct usbdevfs_urb) +
            USB_AUDIO_PACKETS_PER_URB * sizeof(struct usbdevfs_iso_packet_desc);
    const size_t bufSz = static_cast<size_t>(pktBytes) * USB_AUDIO_PACKETS_PER_URB;
    for (int i = 0; i < UsbAudioContext::kCaptureUrbCount; ++i) {
        ctx->captureSlots[i].urb = static_cast<struct usbdevfs_urb *>(calloc(1, urbSz));
        ctx->captureSlots[i].buffer = static_cast<uint8_t *>(malloc(bufSz));
        ctx->captureSlots[i].inFlight = false;
        if (!ctx->captureSlots[i].urb || !ctx->captureSlots[i].buffer) {
            freeCaptureRing(ctx);
            return false;
        }
    }
    return true;
}

static void recordCaptureError(UsbAudioContext *ctx, const char *reason) {
    if (++ctx->captureErrors >= kMaxFeedbackErrors) {
        ctx->implicitFeedback = false;
        LOGW("Disabling implicit feedback after %d errors (%s); keeping nominal rate",
             ctx->captureErrors, reason);
    }
}

static bool anyCaptureInFlight(const UsbAudioContext *ctx) {
    for (int i = 0; i < UsbAudioContext::kCaptureUrbCount; ++i) {
        if (ctx->captureSlots[i].inFlight) return true;
    }
    return false;
}

static int findCaptureSlot(const UsbAudioContext *ctx, const struct usbdevfs_urb *urb) {
    for (int i = 0; i < UsbAudioContext::kCaptureUrbCount; ++i) {
        if (ctx->captureSlots[i].urb == urb) return i;
    }
    return -1;
}

static bool submitCaptureUrb(UsbAudioContext *ctx, int idx) {
    if (!ctx->implicitFeedback || ctx->captureEndpoint <= 0 || idx < 0 ||
        idx >= UsbAudioContext::kCaptureUrbCount) {
        return false;
    }
    auto &slot = ctx->captureSlots[idx];
    if (!slot.urb || !slot.buffer || slot.inFlight) return false;
    const size_t urbSz = sizeof(struct usbdevfs_urb) +
            USB_AUDIO_PACKETS_PER_URB * sizeof(struct usbdevfs_iso_packet_desc);
    memset(slot.urb, 0, urbSz);
    slot.urb->type = USBDEVFS_URB_TYPE_ISO;
    slot.urb->flags = USBDEVFS_URB_ISO_ASAP;
    slot.urb->endpoint = static_cast<unsigned char>(ctx->captureEndpoint);
    slot.urb->buffer = slot.buffer;
    slot.urb->buffer_length = ctx->captureMaxPacket * USB_AUDIO_PACKETS_PER_URB;
    slot.urb->number_of_packets = USB_AUDIO_PACKETS_PER_URB;
    for (int p = 0; p < USB_AUDIO_PACKETS_PER_URB; ++p) {
        slot.urb->iso_frame_desc[p].length = static_cast<unsigned>(ctx->captureMaxPacket);
    }
    if (ioctl(ctx->fd, USBDEVFS_SUBMITURB, slot.urb) < 0) {
        LOGW("submitCaptureUrb[%d]: failed errno=%d (%s)", idx, errno, strerror(errno));
        recordCaptureError(ctx, "submit failed");
        return false;
    }
    slot.inFlight = true;
    return true;
}

static constexpr int kCaptureFeedbackWindowPackets = 512;

static void handleCaptureCompletion(UsbAudioContext *ctx, int idx) {
    auto &slot = ctx->captureSlots[idx];
    slot.inFlight = false;
    const auto *urb = slot.urb;
    if (!urb || urb->status != 0) {
        recordCaptureError(ctx, "capture URB failed");
    } else if (ctx->captureBytesPerFrame > 0) {
        for (int p = 0; p < urb->number_of_packets; ++p) {
            const auto &desc = urb->iso_frame_desc[p];
            if (desc.status == 0 && desc.actual_length >= static_cast<unsigned>(ctx->captureBytesPerFrame) &&
                (desc.actual_length % static_cast<unsigned>(ctx->captureBytesPerFrame)) == 0) {
                ctx->captureWindowFrames += desc.actual_length / static_cast<unsigned>(ctx->captureBytesPerFrame);
                ctx->captureWindowPackets++;
            }
        }
        // Average over many packets before checking +/-1%: individual 8-microframe
        // 44.1 kHz URBs legitimately alternate between 44 and 45 frames (+2.04%).
        if (ctx->captureWindowPackets >= kCaptureFeedbackWindowPackets) {
            const int capExponent = std::clamp(ctx->captureInterval, 1, 16) - 1;
            const int capPeriod = (ctx->usbSpeed == USB_SPEED_FULL ? 8 : 1) << capExponent;
            const int dataPeriod = packetPeriodMicroframes(ctx);
            const double framesPerCapPkt =
                    static_cast<double>(ctx->captureWindowFrames) / ctx->captureWindowPackets;
            const double measuredFpmf = framesPerCapPkt * (static_cast<double>(dataPeriod) / capPeriod);
            const double nominal = ctx->sampleRate * dataPeriod / 8000.0;
            ctx->captureWindowFrames = 0;
            ctx->captureWindowPackets = 0;
            if (measuredFpmf > nominal * 0.99 && measuredFpmf < nominal * 1.01) {
                ctx->captureErrors = 0;
                ctx->calibratedFpmf = ctx->calibratedFpmf * 0.9 + measuredFpmf * 0.1;
            } else {
                recordCaptureError(ctx, "out-of-range capture rate");
            }
        }
    }
    if (ctx->running.load() && !ctx->workerStop.load() && ctx->implicitFeedback) {
        submitCaptureUrb(ctx, idx);
    }
}

// ── ISO URB submission / reap ───────────────────────────────────────

static UrbSlot *findRingSlot(UsbAudioContext *ctx, const struct usbdevfs_urb *urb) {
    if (!ctx->ring || !urb) return nullptr;
    for (int i = 0; i < ctx->ringCapacity; ++i) {
        if (ctx->ring[i].urb() == urb) return &ctx->ring[i];
    }
    return nullptr;
}

static void recordCompletedUrb(UsbAudioContext *ctx, struct usbdevfs_urb *urb) {
    if (urb->status != 0) {
        ctx->failedUrbs.fetch_add(1, std::memory_order_relaxed);
    }
    UrbSlot *slot = findRingSlot(ctx, urb);
    const size_t musicBytes = slot ? slot->musicBytes : 0;
    const uint64_t slotEpoch = slot ? slot->epoch : 0;
    if (slot) {
        slot->musicBytes = 0;
        slot->epoch = 0;
    }
    const size_t slotCap = ctx->slotBytes > 0 ? static_cast<size_t>(ctx->slotBytes) : 0;
    auto *buf = static_cast<uint8_t *>(urb->buffer);
    size_t packetStart = 0;
    size_t acceptedMusic = 0;
    for (int p = 0; p < urb->number_of_packets; ++p) {
        const auto &desc = urb->iso_frame_desc[p];
        const size_t pktLen = static_cast<size_t>(desc.length);
        const size_t sent = (desc.status == 0 && desc.actual_length <= desc.length)
                ? static_cast<size_t>(desc.actual_length)
                : 0;
        if (desc.status != 0 || desc.actual_length < desc.length) {
            ctx->shortPackets.fetch_add(1, std::memory_order_relaxed);
            if (buf && packetStart <= slotCap && pktLen <= slotCap - packetStart && sent < pktLen) {
                memset(buf + packetStart + sent, 0, pktLen - sent);
            }
        }
        if (packetStart < musicBytes) {
            acceptedMusic += std::min(sent, musicBytes - packetStart);
        }
        packetStart += pktLen;
    }
    if (acceptedMusic > 0) {
        // Check flushEpoch and advance acceptedMusicBytes under ioMutex so a
        // concurrent nativeFlush() cannot let pre-seek URBs advance the new clock.
        std::lock_guard<std::mutex> lock(ctx->ioMutex);
        if (slot && slotEpoch == ctx->flushEpoch.load(std::memory_order_relaxed)) {
            ctx->acceptedMusicBytes.fetch_add(acceptedMusic, std::memory_order_relaxed);
        }
    }
}

static int submitRingUrb(
        UsbAudioContext *ctx,
        const int *pktSizes,
        int numPackets,
        int totalBytes,
        size_t musicBytes,
        uint64_t epoch) {
    UrbSlot *slot = &ctx->ring[ctx->submitIdx];
    struct usbdevfs_urb *u = slot->urb();

    const size_t clearSize = sizeof(struct usbdevfs_urb) +
            numPackets * sizeof(struct usbdevfs_iso_packet_desc);
    memset(u, 0, clearSize);

    u->type = USBDEVFS_URB_TYPE_ISO;
    u->flags = USBDEVFS_URB_ISO_ASAP;
    u->endpoint = static_cast<unsigned char>(ctx->endpointOut);
    u->buffer = ctx->ringPcm + ctx->submitIdx * ctx->slotBytes;
    u->buffer_length = totalBytes;
    u->number_of_packets = numPackets;
    for (int i = 0; i < numPackets; i++) {
        u->iso_frame_desc[i].length = static_cast<unsigned>(pktSizes[i]);
    }
    slot->musicBytes = musicBytes;
    slot->epoch = epoch;

    if (ioctl(ctx->fd, USBDEVFS_SUBMITURB, u) < 0) {
        slot->musicBytes = 0;
        slot->epoch = 0;
        LOGE("SUBMITURB FAILED slot=%d ep=0x%02x bytes=%d pkts=%d errno=%d (%s)",
             ctx->submitIdx, ctx->endpointOut, totalBytes, numPackets, errno, strerror(errno));
        return -1;
    }

    ctx->submitIdx = (ctx->submitIdx + 1) % ctx->ringCapacity;
    ctx->urbsInFlight++;
    return 0;
}

static int reapReadyUrbs(UsbAudioContext *ctx) {
    int reapedAudio = 0;
    while (ctx->urbsInFlight > 0 || ctx->feedbackInFlight || anyCaptureInFlight(ctx)) {
        struct usbdevfs_urb *c = nullptr;
        const int ret = ioctl(ctx->fd, USBDEVFS_REAPURBNDELAY, &c);
        if (ret == 0 && c != nullptr) {
            if (c == ctx->feedbackUrb) {
                handleFeedbackCompletion(ctx);
                continue;
            }
            const int capIdx = findCaptureSlot(ctx, c);
            if (capIdx >= 0) {
                handleCaptureCompletion(ctx, capIdx);
                continue;
            }
            recordCompletedUrb(ctx, c);
            ctx->reapIdx = (ctx->reapIdx + 1) % ctx->ringCapacity;
            if (ctx->urbsInFlight > 0) ctx->urbsInFlight--;
            reapedAudio++;
            continue;
        }
        if (ret < 0 && errno == EINTR) continue;
        if (ret < 0 && errno != EAGAIN) {
            LOGE("reapReadyUrbs: error errno=%d (%s)", errno, strerror(errno));
            markStopped(ctx);
            return -1;
        }
        break;
    }
    return reapedAudio;
}

static int reapOldestUrbWithPoll(UsbAudioContext *ctx, int timeoutMs) {
    const int64_t deadlineMs = monotonicMs() + timeoutMs;
    while (true) {
        const int reaped = reapReadyUrbs(ctx);
        if (reaped > 0) return 0;
        if (reaped < 0) return -1;
        const int64_t remainingMs = deadlineMs - monotonicMs();
        if (remainingMs <= 0) return -2;

        struct pollfd pfd{};
        pfd.fd = ctx->fd;
        pfd.events = POLLOUT | POLLERR | POLLHUP;
        const int ret = poll(&pfd, 1, static_cast<int>(remainingMs));
        if (ret < 0) {
            if (errno == EINTR) continue;
            return -1;
        }
        if (ret == 0) return -2;
        if (pfd.revents & (POLLERR | POLLHUP)) return -1;
    }
}

static bool submitAvailableUrbs(UsbAudioContext *ctx) {
    while (ctx->running.load() && !ctx->workerStop.load() && !ctx->paused.load()) {
        const int target = ctx->targetUrbs.load(std::memory_order_relaxed);
        if (ctx->urbsInFlight >= target) break;

        int pktSizes[USB_AUDIO_PACKETS_PER_URB];
        int urbBytes = 0;
        double acc = ctx->frameAccumulator;
        bool oversized = false;

        for (int p = 0; p < USB_AUDIO_PACKETS_PER_URB; ++p) {
            acc += ctx->calibratedFpmf;
            const int frames = static_cast<int>(acc);
            acc -= frames;
            const int b = frames * ctx->bytesPerFrame;
            if (b <= 0 || (ctx->maxPacketSize > 0 && b > ctx->maxPacketSize) ||
                urbBytes + b > ctx->slotBytes) {
                oversized = true;
                break;
            }
            pktSizes[p] = b;
            urbBytes += b;
        }

        if (oversized) {
            ctx->oversizedPackets.fetch_add(1, std::memory_order_relaxed);
            LOGE("Packet exceeds endpoint capacity: bytes=%d max=%d slot=%d rate=%d interval=%d",
                 urbBytes, ctx->maxPacketSize, ctx->slotBytes, ctx->sampleRate, ctx->dataInterval);
            markStopped(ctx);
            return false;
        }

        bool copied = false;
        int copiedBytes = 0;
        uint64_t urbEpoch = 0;
        {
            std::lock_guard<std::mutex> lock(ctx->ioMutex);
            if (ctx->flushPending || ctx->paused.load() || !ctx->running.load()) return true;
            urbEpoch = ctx->flushEpoch.load(std::memory_order_relaxed);
            if (ctx->fifoSize >= static_cast<size_t>(urbBytes)) {
                uint8_t *slotPcm = ctx->ringPcm + ctx->submitIdx * ctx->slotBytes;
                const size_t first = std::min(static_cast<size_t>(urbBytes), ctx->fifoCapacity - ctx->fifoHead);
                memcpy(slotPcm, ctx->pcmFifo + ctx->fifoHead, first);
                if (static_cast<size_t>(urbBytes) > first) {
                    memcpy(slotPcm + first, ctx->pcmFifo, static_cast<size_t>(urbBytes) - first);
                }
                if (ctx->isDop && (ctx->bytesPerSample == 3 || ctx->bytesPerSample == 4) &&
                    urbBytes >= ctx->bytesPerFrame) {
                    const size_t lastMarkerIdx =
                            static_cast<size_t>(urbBytes - ctx->bytesPerFrame + ctx->bytesPerSample - 1);
                    const uint8_t m = slotPcm[lastMarkerIdx];
                    if (m == 0x05 || m == 0xFA) ctx->lastDopMarker = m;
                }
                ctx->fifoHead = (ctx->fifoHead + urbBytes) % ctx->fifoCapacity;
                ctx->fifoSize -= static_cast<size_t>(urbBytes);
                // Mark submitting under ioMutex before fifoSize drops so hasQueuedData never dips false.
                ctx->submittingUrb.store(true, std::memory_order_release);
                copied = true;
                copiedBytes = urbBytes;
            } else if (ctx->eosPending) {
                if (ctx->fifoSize == 0) {
                    ctx->eosPending = false;
                    return true;
                }
                // Pad the final partial transfer to keep a full 8-packet URB
                // while counting only real music frames in framesWritten.
                const size_t tailBytes = ctx->fifoSize;
                uint8_t *slotPcm = ctx->ringPcm + ctx->submitIdx * ctx->slotBytes;
                const size_t first = std::min(tailBytes, ctx->fifoCapacity - ctx->fifoHead);
                memcpy(slotPcm, ctx->pcmFifo + ctx->fifoHead, first);
                if (tailBytes > first) {
                    memcpy(slotPcm + first, ctx->pcmFifo, tailBytes - first);
                }
                if (tailBytes < static_cast<size_t>(urbBytes)) {
                    if (ctx->isDop && (ctx->bytesPerSample == 3 || ctx->bytesPerSample == 4) &&
                        ctx->channelCount > 0) {
                        // Round to whole DoP frames and continue alternating 0x05/0xFA with 0x69 DSD silence.
                        const size_t bpf = static_cast<size_t>(ctx->bytesPerFrame);
                        const size_t wholeBytes = tailBytes - (tailBytes % bpf);
                        uint8_t lastMarker = ctx->lastDopMarker;
                        if (wholeBytes >= bpf) {
                            const size_t lastMarkerIdx =
                                    wholeBytes - bpf + static_cast<size_t>(ctx->bytesPerSample - 1);
                            const uint8_t m = slotPcm[lastMarkerIdx];
                            if (m == 0x05 || m == 0xFA) lastMarker = m;
                        }
                        uint8_t marker = lastMarker == 0x05 ? 0xFA : 0x05;
                        size_t pos = wholeBytes;
                        while (pos + bpf <= static_cast<size_t>(urbBytes)) {
                            for (int ch = 0; ch < ctx->channelCount; ++ch) {
                                if (ctx->bytesPerSample == 3) {
                                    slotPcm[pos] = 0x69;
                                    slotPcm[pos + 1] = 0x69;
                                    slotPcm[pos + 2] = marker;
                                } else {
                                    slotPcm[pos] = 0x00;
                                    slotPcm[pos + 1] = 0x69;
                                    slotPcm[pos + 2] = 0x69;
                                    slotPcm[pos + 3] = marker;
                                }
                                pos += static_cast<size_t>(ctx->bytesPerSample);
                            }
                            ctx->lastDopMarker = marker;
                            marker = marker == 0x05 ? 0xFA : 0x05;
                        }
                        copiedBytes = static_cast<int>(wholeBytes);
                    } else {
                        memset(slotPcm + tailBytes, 0, static_cast<size_t>(urbBytes) - tailBytes);
                        copiedBytes = static_cast<int>(tailBytes);
                    }
                } else {
                    copiedBytes = static_cast<int>(tailBytes);
                }
                ctx->fifoHead = (ctx->fifoHead + tailBytes) % ctx->fifoCapacity;
                ctx->fifoSize = 0;
                ctx->eosPending = false;
                ctx->submittingUrb.store(true, std::memory_order_release);
                copied = true;
            }
        }

        if (!copied) {
            if (ctx->hadSubmittedUrb && ctx->urbsInFlight == 0 && !ctx->starvedLatched) {
                ctx->starvedEvents.fetch_add(1, std::memory_order_relaxed);
                ctx->starvedLatched = true;
            }
            break;
        }

        ctx->spaceCv.notify_all();
        ctx->frameAccumulator = acc;

        const int submitRet = submitRingUrb(
                ctx,
                pktSizes,
                USB_AUDIO_PACKETS_PER_URB,
                urbBytes,
                static_cast<size_t>(copiedBytes),
                urbEpoch);
        ctx->submittingUrb.store(false, std::memory_order_release);
        if (submitRet < 0) {
            LOGE("submitAvailableUrbs: submit failed, stopping stream");
            markStopped(ctx);
            return false;
        }

        const int64_t urbFrames = copiedBytes / ctx->bytesPerFrame;
        const int64_t totalFrames = ctx->framesWritten.fetch_add(urbFrames, std::memory_order_relaxed) + urbFrames;
        ctx->hadSubmittedUrb = true;
        ctx->starvedLatched = false;

        if (ctx->sampleRate > 0 && (totalFrames % ctx->sampleRate) < urbFrames) {
            LOGI("Stream: %lld frames (~%.0f sec) inflight=%d fpmf=%.4f (%.1f Hz)",
                 static_cast<long long>(totalFrames),
                 static_cast<double>(totalFrames) / ctx->sampleRate,
                 ctx->urbsInFlight.load(std::memory_order_relaxed), ctx->calibratedFpmf, ctx->calibratedFpmf * 8000.0);
        }
    }
    return true;
}

static void workerLoop(UsbAudioContext *ctx) {
    // Match Android THREAD_PRIORITY_URGENT_AUDIO (-19) for steady ISO pacing.
    setpriority(PRIO_PROCESS, 0, -19);

    while (ctx->running.load() && !ctx->workerStop.load()) {
        if (reapReadyUrbs(ctx) < 0) break;

        bool needReset = false;
        {
            std::lock_guard<std::mutex> lock(ctx->ioMutex);
            if (ctx->flushPending) {
                ctx->flushPending = false;
                needReset = true;
            }
        }
        if (needReset) {
            ctx->frameAccumulator = 0.0;
            ctx->hadSubmittedUrb = false;
            ctx->starvedLatched = false;
        }

        if (!submitAvailableUrbs(ctx)) break;
        if (!ctx->running.load() || ctx->workerStop.load()) break;

        struct pollfd pfds[2]{};
        pfds[0].fd = ctx->fd;
        pfds[0].events = POLLOUT | POLLERR | POLLHUP;
        pfds[1].fd = ctx->wakeFd;
        pfds[1].events = POLLIN;
        const int nfds = ctx->wakeFd >= 0 ? 2 : 1;
        const int ret = poll(pfds, nfds, 50);
        if (ret < 0) {
            if (errno == EINTR) continue;
            LOGE("workerLoop: poll failed errno=%d (%s)", errno, strerror(errno));
            markStopped(ctx);
            break;
        }
        if (pfds[0].revents & (POLLERR | POLLHUP)) {
            LOGW("workerLoop: USB fd disconnected/error (revents=0x%x)", pfds[0].revents);
            markStopped(ctx);
            break;
        }
        if (nfds == 2 && (pfds[1].revents & POLLIN)) {
            clearWakeFd(ctx);
        }
    }

    markStopped(ctx);
}

static void stopAndJoinWorker(UsbAudioContext *ctx) {
    markStopped(ctx, true);
    if (ctx->workerThread.joinable()) {
        ctx->workerThread.join();
    }
}

static void enqueuePcm(UsbAudioContext *ctx, const uint8_t *data, size_t totalBytes) {
    size_t offset = 0;
    while (offset < totalBytes && ctx->running.load()) {
        size_t copied = 0;
        {
            std::unique_lock<std::mutex> lock(ctx->ioMutex);
            ctx->spaceCv.wait(lock, [ctx]() {
                return !ctx->running.load() || ctx->fifoSize < ctx->fifoCapacity;
            });
            if (!ctx->running.load()) return;
            const size_t freeSpace = ctx->fifoCapacity - ctx->fifoSize;
            copied = std::min(totalBytes - offset, freeSpace);
            const size_t first = std::min(copied, ctx->fifoCapacity - ctx->fifoTail);
            memcpy(ctx->pcmFifo + ctx->fifoTail, data + offset, first);
            if (copied > first) {
                memcpy(ctx->pcmFifo, data + offset + first, copied - first);
            }
            ctx->fifoTail = (ctx->fifoTail + copied) % ctx->fifoCapacity;
            ctx->fifoSize += copied;
            ctx->eosPending = false;
        }
        offset += copied;
        signalWakeFd(ctx);
    }
}

// Worker must already be stopped and joined before draining URBs.
static bool drainAllUrbs(UsbAudioContext *ctx) {
    if (ctx->feedbackInFlight) {
        ioctl(ctx->fd, USBDEVFS_DISCARDURB, ctx->feedbackUrb);
    }
    for (int i = 0; i < UsbAudioContext::kCaptureUrbCount; ++i) {
        if (ctx->captureSlots[i].inFlight && ctx->captureSlots[i].urb) {
            ioctl(ctx->fd, USBDEVFS_DISCARDURB, ctx->captureSlots[i].urb);
        }
    }

    const int64_t reapDeadlineMs = monotonicMs() + 500;
    while (ctx->urbsInFlight > 0) {
        const int64_t remainingMs = reapDeadlineMs - monotonicMs();
        if (remainingMs <= 0) break;
        const int res = reapOldestUrbWithPoll(ctx, static_cast<int>(remainingMs));
        if (res == -2) {
            ctx->reapTimeouts.fetch_add(1, std::memory_order_relaxed);
            break;
        }
        if (res < 0) break;
    }

    for (int i = 0; i < ctx->urbsInFlight; ++i) {
        const int slotIdx = (ctx->reapIdx + i) % ctx->ringCapacity;
        ioctl(ctx->fd, USBDEVFS_DISCARDURB, ctx->ring[slotIdx].urb());
    }

    const int64_t discardDeadlineMs = monotonicMs() + 500;
    while (ctx->urbsInFlight > 0 || ctx->feedbackInFlight || anyCaptureInFlight(ctx)) {
        struct usbdevfs_urb *completed = nullptr;
        const int ret = ioctl(ctx->fd, USBDEVFS_REAPURBNDELAY, &completed);
        if (ret == 0) {
            if (ctx->feedbackInFlight && completed == ctx->feedbackUrb) {
                ctx->feedbackInFlight = false;
                continue;
            }
            const int capIdx = findCaptureSlot(ctx, completed);
            if (capIdx >= 0) {
                ctx->captureSlots[capIdx].inFlight = false;
                continue;
            }
            if (completed && ctx->urbsInFlight > 0) {
                recordCompletedUrb(ctx, completed);
                ctx->reapIdx = (ctx->reapIdx + 1) % ctx->ringCapacity;
                --ctx->urbsInFlight;
                continue;
            }
            continue;
        }
        if (errno == EINTR) continue;
        if (errno != EAGAIN) return false;

        const int64_t remainingMs = discardDeadlineMs - monotonicMs();
        if (remainingMs <= 0) return false;

        struct pollfd pfd{};
        pfd.fd = ctx->fd;
        pfd.events = POLLOUT | POLLERR | POLLHUP;
        const int ready = poll(&pfd, 1, static_cast<int>(remainingMs));
        if (ready < 0 && errno != EINTR) return false;
        if (ready == 0) return false;
        if (pfd.revents & (POLLERR | POLLHUP)) return false;
    }
    return true;
}

// ── Opaque handle registry ──────────────────────────────────────────

static std::mutex g_handlesMutex;
static std::unordered_map<jlong, std::shared_ptr<UsbAudioContext>> g_handles;
static jlong g_nextHandle = 1;

static void destroyContext(UsbAudioContext *ctx) {
    if (!ctx) return;
    stopAndJoinWorker(ctx);
    if (ctx->wakeFd >= 0) {
        close(ctx->wakeFd);
        ctx->wakeFd = -1;
    }
    freeCaptureRing(ctx);
    freeBuffers(ctx);
    free(ctx->feedbackUrb);
    free(ctx->transferBuffer);
    if (ctx->interfaceClaimed) {
        LOGI("Destroy: %lld frames total",
             static_cast<long long>(ctx->framesWritten.load(std::memory_order_relaxed)));
    }
    delete ctx;
}

static jlong registerContext(std::shared_ptr<UsbAudioContext> ctx) {
    std::lock_guard<std::mutex> lock(g_handlesMutex);
    auto nextId = []() {
        jlong id = g_nextHandle++;
        if (id <= 0) {
            id = 1;
            g_nextHandle = 2;
        }
        return id;
    };
    jlong handle = nextId();
    while (g_handles.find(handle) != g_handles.end()) {
        handle = nextId();
    }
    g_handles.emplace(handle, std::move(ctx));
    return handle;
}

static std::shared_ptr<UsbAudioContext> lookupContext(jlong handle) {
    if (handle <= 0) return nullptr;
    std::lock_guard<std::mutex> lock(g_handlesMutex);
    const auto it = g_handles.find(handle);
    return it != g_handles.end() ? it->second : nullptr;
}

static std::shared_ptr<UsbAudioContext> removeContext(jlong handle) {
    if (handle <= 0) return nullptr;
    std::lock_guard<std::mutex> lock(g_handlesMutex);
    const auto it = g_handles.find(handle);
    if (it == g_handles.end()) return nullptr;
    auto ctx = std::move(it->second);
    g_handles.erase(it);
    return ctx;
}

extern "C" {

JNIEXPORT jlong JNICALL
Java_com_decent_usbaudio_UsbAudioStream_nativeUsbAudioCreate(
        JNIEnv *, jobject, jint fd, jint ifId, jint epOut, jint epFb,
        jint rate, jint ch, jint bits, jint maxPkt, jint dataInterval,
        jint feedbackPacketSize, jint feedbackInterval, jboolean continuousFeedback,
        jint bufferMs, jint capEp, jint capMaxPkt, jint capInterval, jint capBpf,
        jboolean isDop) {
    const int usbSpeed = ioctl(fd, USBDEVFS_GET_SPEED, 0);
    if (usbSpeed != USB_SPEED_FULL && usbSpeed != USB_SPEED_HIGH &&
        usbSpeed != USB_SPEED_SUPER && usbSpeed != USB_SPEED_SUPER_PLUS) {
        LOGE("Create: unsupported or unknown USB bus speed=%d; using Android audio output",
             usbSpeed);
        return 0;
    }
    LOGI("Create: fd=%d ep=0x%02x rate=%d ch=%d bits=%d maxPkt=%d",
         fd, epOut, rate, ch, bits, maxPkt);
    auto *raw = new(std::nothrow) UsbAudioContext();
    if (!raw) return 0;
    std::shared_ptr<UsbAudioContext> ctx(raw, destroyContext);
    ctx->fd = fd;
    ctx->wakeFd = eventfd(0, EFD_NONBLOCK | EFD_CLOEXEC);
    ctx->interfaceId = ifId;
    ctx->endpointOut = epOut;
    ctx->endpointFeedback = epFb;
    ctx->sampleRate = rate;
    ctx->channelCount = ch;
    ctx->bitDepth = bits;
    ctx->bytesPerSample = bits / 8;
    ctx->bytesPerFrame = (bits / 8) * ch;
    ctx->maxPacketSize = maxPkt;
    ctx->dataInterval = dataInterval > 0 ? dataInterval : 1;
    ctx->feedbackPacketSize = feedbackPacketSize == 3 || feedbackPacketSize == 4
            ? feedbackPacketSize : 4;
    ctx->feedbackInterval = feedbackInterval > 0 ? feedbackInterval : ctx->dataInterval;
    ctx->usbSpeed = usbSpeed;
    ctx->calibratedFpmf = rate * packetPeriodMicroframes(ctx.get()) / 8000.0;
    ctx->continuousFeedback = continuousFeedback == JNI_TRUE && epFb > 0;
    ctx->captureEndpoint = capEp;
    ctx->captureMaxPacket = capMaxPkt;
    ctx->captureInterval = capInterval > 0 ? capInterval : 1;
    ctx->captureBytesPerFrame = capBpf;
    ctx->isDop = isDop == JNI_TRUE;
    ctx->implicitFeedback = !ctx->continuousFeedback && capEp > 0 && capMaxPkt > 4 && capBpf > 0;

    if (ctx->wakeFd < 0 || !allocBuffers(ctx.get(), bufferMs) || !allocFeedbackUrb(ctx.get())) {
        LOGE("USB buffer/eventfd allocation failed (wakeFd=%d)", ctx->wakeFd);
        return 0;
    }
    if (ctx->implicitFeedback && !allocCaptureRing(ctx.get())) {
        LOGW("Implicit feedback capture ring allocation failed; continuing at nominal rate");
        ctx->implicitFeedback = false;
    }
    ctx->interfaceClaimed = true;

    LOGI("Create descriptors: speed=%d dataInterval=%d feedbackPacket=%d "
         "feedbackInterval=%d maxPacket=%d fifo=%zu implicitFb=%s", ctx->usbSpeed, ctx->dataInterval,
         ctx->feedbackPacketSize, ctx->feedbackInterval, ctx->maxPacketSize, ctx->fifoCapacity,
         ctx->implicitFeedback ? "on" : "off");
    return registerContext(std::move(ctx));
}

JNIEXPORT void JNICALL
Java_com_decent_usbaudio_UsbAudioStream_nativeSetBufferDuration(
        JNIEnv *, jobject, jlong h, jint bufferMs) {
    auto ctx = lookupContext(h);
    if (ctx) setBufferDuration(ctx.get(), bufferMs);
}

JNIEXPORT jboolean JNICALL
Java_com_decent_usbaudio_UsbAudioStream_nativeUsbAudioSetAltSetting(
        JNIEnv *, jobject, jlong h, jint alt) {
    auto ctx = lookupContext(h);
    if (!ctx) return JNI_FALSE;
    struct usbdevfs_setinterface si{};
    si.interface = static_cast<unsigned>(ctx->interfaceId);
    si.altsetting = static_cast<unsigned>(alt);
    const int r = ioctl(ctx->fd, USBDEVFS_SETINTERFACE, &si);
    LOGI("setAlt(%d,%d): ret=%d errno=%d", ctx->interfaceId, alt, r, errno);
    return r >= 0 ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_decent_usbaudio_UsbAudioStream_nativeUsbAudioSetSampleRate(
        JNIEnv *, jobject, jlong h, jint rate, jint csId) {
    (void)csId;
    auto ctx = lookupContext(h);
    if (!ctx) return JNI_FALSE;
    ctx->sampleRate = rate;
    return JNI_TRUE;
}

JNIEXPORT jboolean JNICALL
Java_com_decent_usbaudio_UsbAudioStream_nativeUsbAudioStart(
        JNIEnv *, jobject, jlong h) {
    auto ctx = lookupContext(h);
    if (!ctx || ctx->workerThread.joinable() || ctx->urbsInFlight > 0 ||
        ctx->feedbackInFlight || anyCaptureInFlight(ctx.get())) {
        return JNI_FALSE;
    }
    {
        std::lock_guard<std::mutex> lock(ctx->ioMutex);
        ctx->fifoHead = 0;
        ctx->fifoTail = 0;
        ctx->fifoSize = 0;
        ctx->flushPending = false;
        ctx->eosPending = false;
        ctx->paused.store(false);
        ctx->workerStop.store(false);
        ctx->running.store(true);
    }
    clearWakeFd(ctx.get());
    ctx->framesWritten.store(0, std::memory_order_relaxed);
    ctx->acceptedMusicBytes.store(0, std::memory_order_relaxed);
    ctx->flushEpoch.store(0, std::memory_order_relaxed);
    ctx->shortPackets.store(0, std::memory_order_relaxed);
    ctx->failedUrbs.store(0, std::memory_order_relaxed);
    ctx->reapTimeouts.store(0, std::memory_order_relaxed);
    ctx->oversizedPackets.store(0, std::memory_order_relaxed);
    ctx->starvedEvents.store(0, std::memory_order_relaxed);
    ctx->submitIdx = 0;
    ctx->reapIdx = 0;
    ctx->urbsInFlight = 0;
    ctx->hadSubmittedUrb = false;
    ctx->starvedLatched = false;
    ctx->lastDopMarker = 0xFA;
    ctx->submittingUrb.store(false, std::memory_order_release);
    ctx->feedbackErrors = 0;
    ctx->captureErrors = 0;
    ctx->captureWindowFrames = 0;
    ctx->captureWindowPackets = 0;
    ctx->frameAccumulator = 0.0;
    ctx->calibratedFpmf = ctx->sampleRate * packetPeriodMicroframes(ctx.get()) / 8000.0;

    submitFeedbackUrb(ctx.get());
    if (ctx->implicitFeedback) {
        for (int i = 0; i < UsbAudioContext::kCaptureUrbCount; ++i) {
            if (!submitCaptureUrb(ctx.get(), i)) break;
        }
    }
    ctx->workerThread = std::thread(workerLoop, ctx.get());

    LOGI("Start: rate=%d ch=%d bits=%d ring=%d slots×%dpkt fpmf=%.4f feedback=%s worker=poll",
         ctx->sampleRate, ctx->channelCount, ctx->bitDepth,
         ctx->targetUrbs.load(std::memory_order_relaxed), USB_AUDIO_PACKETS_PER_URB,
         ctx->calibratedFpmf,
         ctx->feedbackInFlight ? "continuous" : (anyCaptureInFlight(ctx.get()) ? "implicit" : "off"));
    return JNI_TRUE;
}

JNIEXPORT void JNICALL
Java_com_decent_usbaudio_UsbAudioStream_nativeUsbAudioWrite(
        JNIEnv *env, jobject, jlong h, jfloatArray pcm) {
    auto ctx = lookupContext(h);
    if (!ctx || !ctx->running.load()) return;

    const jint totalSamples = env->GetArrayLength(pcm);
    if (totalSamples <= 0 || ctx->channelCount <= 0) return;
    const int totalBytes = totalSamples * ctx->bytesPerSample;

    if (!ctx->transferBuffer || ctx->transferBufferCapacity < totalBytes) {
        free(ctx->transferBuffer);
        ctx->transferBuffer = static_cast<uint8_t *>(malloc(totalBytes));
        ctx->transferBufferCapacity = totalBytes;
    }
    if (!ctx->transferBuffer) return;

    jfloat *f = env->GetFloatArrayElements(pcm, nullptr);
    if (!f) return;
    switch (ctx->bitDepth) {
        case 16: convertFloatToInt16(f, ctx->transferBuffer, totalSamples); break;
        case 24: convertFloatToInt24(f, ctx->transferBuffer, totalSamples); break;
        case 32: convertFloatToInt32(f, ctx->transferBuffer, totalSamples); break;
        default: env->ReleaseFloatArrayElements(pcm, f, JNI_ABORT); return;
    }
    env->ReleaseFloatArrayElements(pcm, f, JNI_ABORT);

    enqueuePcm(ctx.get(), ctx->transferBuffer, static_cast<size_t>(totalBytes));
}

JNIEXPORT void JNICALL
Java_com_decent_usbaudio_UsbAudioStream_nativeUsbAudioWriteRaw(
        JNIEnv *env, jobject, jlong h, jbyteArray pcm, jint inputBitDepth) {
    auto ctx = lookupContext(h);
    if (!ctx || !ctx->running.load()) return;

    const jint inputBytes = env->GetArrayLength(pcm);
    if (inputBytes <= 0 || inputBitDepth <= 0) return;

    const int inputBps = inputBitDepth / 8;
    if (inputBps <= 0) return;
    const int totalSamples = inputBytes / inputBps;
    const int outputBytes = totalSamples * ctx->bytesPerSample;

    if (!ctx->transferBuffer || ctx->transferBufferCapacity < outputBytes) {
        free(ctx->transferBuffer);
        ctx->transferBuffer = static_cast<uint8_t *>(malloc(outputBytes));
        ctx->transferBufferCapacity = outputBytes;
    }
    if (!ctx->transferBuffer) return;

    jbyte *rawData = env->GetByteArrayElements(pcm, nullptr);
    if (!rawData) return;

    if (inputBitDepth == ctx->bitDepth) {
        memcpy(ctx->transferBuffer, rawData, static_cast<size_t>(outputBytes));
    } else if (inputBitDepth == 16 && ctx->bitDepth == 24) {
        padInt16ToInt24(reinterpret_cast<uint8_t *>(rawData), ctx->transferBuffer, totalSamples);
    } else if (inputBitDepth == 16 && ctx->bitDepth == 32) {
        padInt16ToInt32(reinterpret_cast<uint8_t *>(rawData), ctx->transferBuffer, totalSamples);
    } else if (inputBitDepth == 24 && ctx->bitDepth == 32) {
        padInt24ToInt32(reinterpret_cast<uint8_t *>(rawData), ctx->transferBuffer, totalSamples);
    } else if (inputBitDepth == 32 && ctx->bitDepth == 24) {
        packInt32ToInt24(reinterpret_cast<uint8_t *>(rawData), ctx->transferBuffer, totalSamples);
    } else if (inputBitDepth == 24 && ctx->bitDepth == 16) {
        packInt24ToInt16(reinterpret_cast<uint8_t *>(rawData), ctx->transferBuffer, totalSamples);
    } else if (inputBitDepth == 32 && ctx->bitDepth == 16) {
        packInt32ToInt16(reinterpret_cast<uint8_t *>(rawData), ctx->transferBuffer, totalSamples);
    } else {
        LOGE("WriteRaw: unsupported bit-depth conversion %d -> %d", inputBitDepth, ctx->bitDepth);
        env->ReleaseByteArrayElements(pcm, rawData, JNI_ABORT);
        return;
    }
    env->ReleaseByteArrayElements(pcm, rawData, JNI_ABORT);

    enqueuePcm(ctx.get(), ctx->transferBuffer, static_cast<size_t>(outputBytes));
}

JNIEXPORT void JNICALL
Java_com_decent_usbaudio_UsbAudioStream_nativeSetPaused(
        JNIEnv *, jobject, jlong h, jboolean paused) {
    auto ctx = lookupContext(h);
    if (!ctx) return;
    {
        std::lock_guard<std::mutex> lock(ctx->ioMutex);
        ctx->paused.store(paused == JNI_TRUE);
    }
    ctx->spaceCv.notify_all();
    signalWakeFd(ctx.get());
}

JNIEXPORT void JNICALL
Java_com_decent_usbaudio_UsbAudioStream_nativeUsbAudioStop(
        JNIEnv *, jobject, jlong h) {
    auto ctx = lookupContext(h);
    if (!ctx) return;
    markStopped(ctx.get(), true);
    LOGI("Stop: %lld frames", static_cast<long long>(ctx->framesWritten.load(std::memory_order_relaxed)));
}

JNIEXPORT void JNICALL
Java_com_decent_usbaudio_UsbAudioStream_nativePump(
        JNIEnv *, jobject, jlong h) {
    auto ctx = lookupContext(h);
    if (ctx && ctx->running.load()) signalWakeFd(ctx.get());
}

JNIEXPORT void JNICALL
Java_com_decent_usbaudio_UsbAudioStream_nativeFlush(
        JNIEnv *, jobject, jlong h) {
    auto ctx = lookupContext(h);
    if (!ctx) return;
    {
        std::lock_guard<std::mutex> lock(ctx->ioMutex);
        ctx->fifoHead = 0;
        ctx->fifoTail = 0;
        ctx->fifoSize = 0;
        ctx->flushPending = true;
        ctx->eosPending = false;
        ctx->flushEpoch.fetch_add(1, std::memory_order_acq_rel);
    }
    ctx->spaceCv.notify_all();
    signalWakeFd(ctx.get());
    LOGI("Flush: FIFO reset requested (framesWritten=%lld)",
         static_cast<long long>(ctx->framesWritten.load(std::memory_order_relaxed)));
}

JNIEXPORT void JNICALL
Java_com_decent_usbaudio_UsbAudioStream_nativeDrainTail(
        JNIEnv *, jobject, jlong h) {
    auto ctx = lookupContext(h);
    if (!ctx) return;
    {
        std::lock_guard<std::mutex> lock(ctx->ioMutex);
        ctx->eosPending = true;
    }
    signalWakeFd(ctx.get());
}

JNIEXPORT jboolean JNICALL
Java_com_decent_usbaudio_UsbAudioStream_nativeDrainUrbs(
        JNIEnv *, jobject, jlong h) {
    auto ctx = lookupContext(h);
    if (!ctx) return JNI_TRUE;
    stopAndJoinWorker(ctx.get());
    return drainAllUrbs(ctx.get()) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_decent_usbaudio_UsbAudioStream_nativeUsbAudioDestroy(
        JNIEnv *, jobject, jlong h) {
    // Erase under g_handlesMutex; drop the last shared_ptr outside the lock so
    // concurrent JNI calls finish cleanly before the context is freed.
    auto ctx = removeContext(h);
    if (ctx) markStopped(ctx.get(), true);
}

JNIEXPORT jboolean JNICALL
Java_com_decent_usbaudio_UsbAudioStream_nativeIsRunning(
        JNIEnv *, jobject, jlong h) {
    auto ctx = lookupContext(h);
    if (!ctx) return JNI_FALSE;
    return ctx->running.load() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jlong JNICALL
Java_com_decent_usbaudio_UsbAudioStream_nativeGetFramesWritten(
        JNIEnv *, jobject, jlong h) {
    auto ctx = lookupContext(h);
    if (!ctx || ctx->bytesPerFrame <= 0) return 0;
    return static_cast<jlong>(
            ctx->acceptedMusicBytes.load(std::memory_order_relaxed) /
            static_cast<uint64_t>(ctx->bytesPerFrame));
}

JNIEXPORT jboolean JNICALL
Java_com_decent_usbaudio_UsbAudioStream_nativeHasQueuedData(
        JNIEnv *, jobject, jlong h) {
    auto ctx = lookupContext(h);
    if (!ctx) return JNI_FALSE;
    std::lock_guard<std::mutex> lock(ctx->ioMutex);
    return (ctx->fifoSize > 0 || ctx->submittingUrb.load(std::memory_order_acquire) ||
            ctx->urbsInFlight.load(std::memory_order_acquire) > 0)
            ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jlongArray JNICALL
Java_com_decent_usbaudio_UsbAudioStream_nativeGetPacketStats(
        JNIEnv *env, jobject, jlong h) {
    auto ctx = lookupContext(h);
    jlong values[5] = {0, 0, 0, 0, 0};
    if (ctx) {
        values[0] = static_cast<jlong>(ctx->shortPackets.load(std::memory_order_relaxed));
        values[1] = static_cast<jlong>(ctx->failedUrbs.load(std::memory_order_relaxed));
        values[2] = static_cast<jlong>(ctx->reapTimeouts.load(std::memory_order_relaxed));
        values[3] = static_cast<jlong>(ctx->oversizedPackets.load(std::memory_order_relaxed));
        values[4] = static_cast<jlong>(ctx->starvedEvents.load(std::memory_order_relaxed));
    }
    jlongArray out = env->NewLongArray(5);
    if (out) env->SetLongArrayRegion(out, 0, 5, values);
    return out;
}

JNIEXPORT jint JNICALL
Java_com_decent_usbaudio_UsbAudioStream_nativeUsbSpeed(
        JNIEnv *, jclass, jint fd) {
    return ioctl(fd, USBDEVFS_GET_SPEED, 0);
}

JNIEXPORT jint JNICALL
Java_com_decent_usbaudio_UsbAudioStream_nativeUsbAttachKernelDriver(
        JNIEnv *, jclass, jint fd, jint interfaceNum) {
    LOGI("USBDEVFS_CONNECT fd=%d iface=%d", fd, interfaceNum);
    struct usbdevfs_ioctl ctrl{};
    ctrl.ifno = interfaceNum;
    ctrl.ioctl_code = USBDEVFS_CONNECT;
    ctrl.data = nullptr;
    const int ret = ioctl(fd, USBDEVFS_IOCTL, &ctrl);
    if (ret < 0 && errno != EBUSY) {
        LOGW("USBDEVFS_CONNECT failed iface=%d errno=%d", interfaceNum, errno);
        return ret;
    }
    LOGI("USBDEVFS_CONNECT OK iface=%d (ret=%d errno=%d)", interfaceNum, ret, errno);
    return 0;
}

JNIEXPORT jint JNICALL
Java_com_decent_usbaudio_UsbAudioStream_nativeUsbReset(
        JNIEnv *, jclass, jint fd) {
    LOGI("USBDEVFS_RESET fd=%d", fd);
    const int ret = ioctl(fd, USBDEVFS_RESET, 0);
    if (ret < 0) {
        LOGE("RESET FAILED errno=%d", errno);
        return ret;
    }
    LOGI("RESET OK");
    return 0;
}

} // extern "C"

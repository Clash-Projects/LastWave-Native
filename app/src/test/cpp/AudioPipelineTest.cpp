// Run by CI: g++ -std=c++20 -pthread with ASan/UBSan, no Android needed.
#include <algorithm>
#include <atomic>
#include <chrono>
#include <cmath>
#include <cstdint>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <limits>
#include <thread>
#include <vector>

#include "AudioLimiter.h"
#include "DspProcessor.h"
#include "LockFreeRingBuffer.h"
#include "ParametricEq.h"
#include "PcmConverter.h"
#include "dsd/DsdDecimator.h"

using lastwave::audio::DspProcessor;
using lastwave::audio::LockFreeRingBuffer;
using lastwave::audio::ParametricEq;
using lastwave::audio::PcmConverter;
using lastwave::audio::PcmFormat;
using lastwave::audio::softLimitOboe;
using lastwave::dsd::DsdDecimator;

namespace {

int failures = 0;

void check(bool ok, const char* what) {
    if (ok) return;
    std::fprintf(stderr, "FAILED: %s\n", what);
    if (++failures >= 40) std::exit(1);
}

void testSoftLimiter() {
    check(softLimitOboe(0.0F) == 0.0F, "limiter zero");
    check(softLimitOboe(0.85F) == 0.85F, "limiter exact +threshold");
    check(softLimitOboe(-0.85F) == -0.85F, "limiter exact -threshold");

    const float justBelow = softLimitOboe(0.8499F);
    const float justAbove = softLimitOboe(0.8501F);
    check(std::abs(justAbove - justBelow) < 0.001F, "limiter continuous at +0.85");
    check(std::abs(softLimitOboe(-0.8501F) - softLimitOboe(-0.8499F)) < 0.001F, "limiter continuous at -0.85");

    float prev = -1.0F;
    for (int i = -200; i <= 200; ++i) {
        const float x = static_cast<float>(i) * 0.02F;
        const float y = softLimitOboe(x);
        check(std::isfinite(y) && std::abs(y) <= 0.98F, "limiter bounded in [-0.98, 0.98]");
        check(y >= prev, "limiter monotonic");
        prev = y;
    }
    check(softLimitOboe(std::numeric_limits<float>::quiet_NaN()) == 0.0F, "limiter NaN -> 0");
    check(softLimitOboe(std::numeric_limits<float>::infinity()) == 0.0F, "limiter +Inf -> 0");
    check(softLimitOboe(-std::numeric_limits<float>::infinity()) == 0.0F, "limiter -Inf -> 0");
}

void testRingBuffer() {
    LockFreeRingBuffer<std::uint8_t> ring(16);
    check(ring.availableToRead() == 0, "ring starts empty");
    check(ring.availableToWrite() == 16, "ring starts full capacity");

    std::uint8_t in[20]{};
    for (std::uint8_t i = 0; i < 20; ++i) in[i] = static_cast<std::uint8_t>(i + 1);
    check(ring.write(in, 20) == 16, "ring clamps write to capacity");
    check(ring.availableToWrite() == 0, "ring full after fill");

    std::uint8_t peeked[6]{};
    check(ring.peek(peeked, 6) == 6 && peeked[0] == 1 && peeked[5] == 6, "ring peek");
    check(ring.discard(4) == 4 && ring.availableToRead() == 12, "ring discard");

    std::uint8_t wrapIn[4]{101, 102, 103, 104};
    check(ring.write(wrapIn, 4) == 4, "ring wrap write");
    std::uint8_t out[16]{};
    check(ring.read(out, 16) == 16, "ring wrap read");
    check(out[0] == 5 && out[11] == 16 && out[12] == 101 && out[15] == 104, "ring wrap order");

    check(ring.write(in, 5) == 5, "ring refill before clear");
    ring.clear();
    check(ring.availableToRead() == 0 && ring.availableToWrite() == 16, "ring clear");

    // Concurrent SPSC integrity under ASan/UBSan.
    LockFreeRingBuffer<std::uint32_t> spsc(1024);
    constexpr std::uint32_t kTotal = 200000;
    std::atomic<bool> ok{true};
    std::atomic<bool> stop{false};
    std::thread producer([&]() {
        std::uint32_t chunk[37]{};
        std::uint32_t sent = 0;
        const auto deadline = std::chrono::steady_clock::now() + std::chrono::seconds(5);
        while (sent < kTotal && !stop.load(std::memory_order_acquire)) {
            if (std::chrono::steady_clock::now() > deadline) {
                ok.store(false, std::memory_order_release);
                stop.store(true, std::memory_order_release);
                return;
            }
            const std::size_t n = std::min<std::size_t>(37, kTotal - sent);
            for (std::size_t i = 0; i < n; ++i) chunk[i] = sent + static_cast<std::uint32_t>(i);
            const std::size_t w = spsc.write(chunk, n);
            sent += static_cast<std::uint32_t>(w);
            if (w == 0) std::this_thread::yield();
        }
    });
    std::thread consumer([&]() {
        std::uint32_t chunk[29]{};
        std::uint32_t got = 0;
        const auto deadline = std::chrono::steady_clock::now() + std::chrono::seconds(5);
        while (got < kTotal && !stop.load(std::memory_order_acquire)) {
            if (std::chrono::steady_clock::now() > deadline) {
                ok.store(false, std::memory_order_release);
                stop.store(true, std::memory_order_release);
                return;
            }
            const std::size_t r = spsc.read(chunk, 29);
            for (std::size_t i = 0; i < r; ++i) {
                if (chunk[i] != got + static_cast<std::uint32_t>(i)) {
                    ok.store(false, std::memory_order_release);
                    stop.store(true, std::memory_order_release);
                    return;
                }
            }
            got += static_cast<std::uint32_t>(r);
            if (r == 0) std::this_thread::yield();
        }
    });
    producer.join();
    consumer.join();
    check(ok.load(std::memory_order_acquire), "ring SPSC concurrent FIFO integrity");
}

void testPcmConverter() {
    float out[4]{};
    check(!PcmConverter::toFloat(nullptr, 2, PcmFormat::Int16, out), "converter rejects null input");
    check(!PcmConverter::toFloat(out, 2, PcmFormat::Float32, nullptr), "converter rejects null output");

    // Unaligned Int16
    std::uint8_t raw16[5]{0x00, 0x00, 0x80, 0xFF, 0x7F};
    check(PcmConverter::toFloat(raw16 + 1, 2, PcmFormat::Int16, out), "converter unaligned i16");
    check(std::abs(out[0] - (-1.0F)) < 1.0e-6F, "converter i16 min");
    check(out[1] > 0.9999F && out[1] < 1.0F, "converter i16 max");

    // Packed Int24 (min -8388608, max +8388607)
    std::uint8_t raw24[6]{0x00, 0x00, 0x80, 0xFF, 0xFF, 0x7F};
    check(PcmConverter::toFloat(raw24, 2, PcmFormat::PackedInt24, out), "converter i24");
    check(std::abs(out[0] - (-1.0F)) < 1.0e-6F, "converter i24 min");
    check(out[1] > 0.9999F && out[1] < 1.0F, "converter i24 max");

    // Unaligned Int32
    std::uint8_t raw32[9]{0xAA, 0x00, 0x00, 0x00, 0x80, 0xFF, 0xFF, 0xFF, 0x7F};
    check(PcmConverter::toFloat(raw32 + 1, 2, PcmFormat::Int32, out), "converter unaligned i32");
    check(std::abs(out[0] - (-1.0F)) < 1.0e-6F, "converter i32 min");
    check(std::abs(out[1] - 1.0F) < 1.0e-5F, "converter i32 max");

    // In-place Float32 NaN/Inf/clamp
    float f32[4]{
        std::numeric_limits<float>::quiet_NaN(),
        std::numeric_limits<float>::infinity(),
        -2.5F,
        0.25F,
    };
    check(PcmConverter::toFloat(f32, 4, PcmFormat::Float32, f32), "converter inplace float32");
    check(f32[0] == 0.0F && f32[1] == 0.0F && f32[2] == -1.0F && f32[3] == 0.25F, "converter float32 sanitized");
}

void testParametricEq() {
    ParametricEq::publish(false, 0.0F, nullptr, nullptr, nullptr, nullptr, nullptr, 0);
    check(!ParametricEq::isEngaged(), "peq disabled");

    const std::int32_t types[1]{ParametricEq::kPeaking};
    const float freqs[1]{1000.0F};
    const float gains[1]{6.0F};
    const float qs[1]{1.0F};
    const std::uint8_t on[1]{1};
    ParametricEq::publish(true, -6.0F, types, freqs, gains, qs, on, 1);
    check(ParametricEq::isEngaged(), "peq engaged");
    const double peakDb = ParametricEq::responseDb(48000.0, 1000.0);
    const double dcDb = ParametricEq::responseDb(48000.0, 20.0);
    check(std::abs(peakDb) < 0.25, "peq +6 dB peak with -6 dB preamp ~ 0 dB");
    check(std::abs(dcDb - (-6.0)) < 0.25, "peq far from peak ~ -6 dB");

    ParametricEq eq;
    eq.configure(48000.0, 2);
    std::vector<float> buf(960, 0.1F);
    buf[10] = std::numeric_limits<float>::quiet_NaN();
    check(eq.process(buf.data(), 480, 2), "peq float process applied");
    for (float s : buf) check(std::isfinite(s), "peq float finite after NaN");

    std::vector<std::uint8_t> pcm16(480 * 4, 0);
    for (std::size_t i = 0; i < 480; ++i) {
        const auto v = static_cast<std::int16_t>(10000.0 * std::sin(2.0 * 3.14159265 * 1000.0 * static_cast<double>(i) / 48000.0));
        std::memcpy(pcm16.data() + i * 4, &v, 2);
        std::memcpy(pcm16.data() + i * 4 + 2, &v, 2);
    }
    check(eq.processPcm(pcm16.data(), pcm16.size(), ParametricEq::kPcm16), "peq pcm16 applied");

    std::vector<std::uint8_t> pcm24(480 * 6, 0x10);
    check(eq.processPcm(pcm24.data(), pcm24.size(), ParametricEq::kPcm24Packed), "peq pcm24 applied");

    std::vector<std::uint8_t> pcm32(480 * 8, 0x01);
    check(eq.processPcm(pcm32.data(), pcm32.size(), ParametricEq::kPcm32), "peq pcm32 applied");

    std::vector<float> pcmF(480 * 2, 0.2F);
    check(eq.processPcm(reinterpret_cast<std::uint8_t*>(pcmF.data()), pcmF.size() * sizeof(float), ParametricEq::kPcmFloat), "peq pcmFloat applied");

    ParametricEq::publish(false, 0.0F, nullptr, nullptr, nullptr, nullptr, nullptr, 0);
    check(!ParametricEq::isEngaged(), "peq reset disabled");
}

void testClarityBypassClearsAllFilters() {
    DspProcessor dsp;
    dsp.setPeakProtectionEnabled(true);
    dsp.setStudioMasterClarity(true);
    dsp.configure(48000.0);

    // Excite all clarity filters including monoBassFilter_ and airExciterFilter_.
    std::vector<float> hot(4096 * 2);
    for (std::size_t i = 0; i < 4096; ++i) {
        const double t = static_cast<double>(i) / 48000.0;
        const float lowSide = static_cast<float>(0.6 * std::sin(2.0 * 3.14159265 * 80.0 * t));
        const float air = static_cast<float>(0.4 * std::sin(2.0 * 3.14159265 * 12000.0 * t));
        hot[i * 2] = lowSide + air;
        hot[i * 2 + 1] = -lowSide + air;
    }
    dsp.process(hot.data(), 4096, 2);

    // Disable clarity and advance 2399 frames so currentWet_ is 1 step above zero.
    dsp.setStudioMasterClarity(false);
    std::vector<float> rampDown(2399 * 2, 0.0F);
    dsp.process(rampDown.data(), 2399, 2);

    // Inject a loud side impulse on the exact frame where currentWet_ reaches 0 and cleanup runs.
    float impulse[2]{1.0F, -1.0F};
    dsp.process(impulse, 1, 2);

    // Re-enable clarity on silence: stale monoBassFilter_ state leaks ~0.03 into frame 63,
    // whereas after clearing only the ~0.0013 DC-blocker tail remains.
    dsp.setStudioMasterClarity(true);
    std::vector<float> silence(64 * 2, 0.0F);
    dsp.process(silence.data(), 64, 2);

    float maxAbs = 0.0F;
    for (float s : silence) maxAbs = std::max(maxAbs, std::abs(s));
    check(maxAbs < 0.005F, "clarity bypass clears monoBassFilter_ and airExciterFilter_");
}

void testDsdDecimator() {
    DsdDecimator interleaved(2, 16, /*lsbFirst=*/true);
    DsdDecimator planar(2, 16, /*lsbFirst=*/true);

    constexpr std::size_t kFrames = 128;
    std::vector<std::uint8_t> left(kFrames);
    std::vector<std::uint8_t> right(kFrames);
    std::vector<std::uint8_t> inter(kFrames * 2);
    for (std::size_t i = 0; i < kFrames; ++i) {
        left[i] = static_cast<std::uint8_t>((i * 37U + 0x55U) & 0xFFU);
        right[i] = static_cast<std::uint8_t>((i * 73U + 0xAAU) & 0xFFU);
        inter[i * 2] = left[i];
        inter[i * 2 + 1] = right[i];
    }

    const std::size_t maxI = interleaved.maxOutputFrames(kFrames);
    std::vector<float> outI(maxI * 2, 0.0F);
    std::vector<float> outP(planar.maxOutputFrames(kFrames) * 2, 0.0F);
    const std::uint8_t* planes[2]{left.data(), right.data()};
    const std::size_t gotI = interleaved.processInterleaved(inter.data(), kFrames, outI.data());
    const std::size_t gotP = planar.processPlanar(planes, kFrames, outP.data());
    check(gotI == gotP && gotI <= maxI, "dsd interleaved and planar frame count match");
    for (std::size_t i = 0; i < gotI * 2; ++i) {
        check(std::isfinite(outI[i]) && std::abs(outI[i]) <= 1.0F, "dsd output bounded");
        check(outI[i] == outP[i], "dsd interleaved == planar");
    }

    // Odd chunk sizes exercise nonzero bytePhase_ against maxOutputFrames().
    interleaved.reset();
    const std::size_t chunks[]{1, 3, 5, 7, 13, 1, 9, 25};
    std::size_t pos = 0;
    for (std::size_t chunk : chunks) {
        const std::size_t cap = interleaved.maxOutputFrames(chunk);
        std::vector<float> chunkOut(std::max<std::size_t>(cap, 1) * 2, 0.0F);
        const std::size_t produced = interleaved.processInterleaved(inter.data() + pos * 2, chunk, chunkOut.data());
        check(produced <= cap, "dsd chunk produced <= maxOutputFrames");
        pos += chunk;
    }

    // Alternating 0x55/0xAA represents near-zero DC.
    interleaved.reset();
    std::vector<std::uint8_t> dsdSilence(256 * 2, 0x55U);
    std::vector<float> pcmSilence(interleaved.maxOutputFrames(256) * 2, 0.0F);
    const std::size_t silFrames = interleaved.processInterleaved(dsdSilence.data(), 256, pcmSilence.data());
    check(silFrames > 0, "dsd silence produced frames");
    for (std::size_t i = 0; i < silFrames * 2; ++i) {
        check(std::abs(pcmSilence[i]) < 0.02F, "dsd 0x55 silence near zero DC");
    }
}

}  // namespace

int main() {
    testSoftLimiter();
    testRingBuffer();
    testPcmConverter();
    testParametricEq();
    testClarityBypassClearsAllFilters();
    testDsdDecimator();
    if (failures != 0) return 1;
    std::puts("audio pipeline ok");
    return 0;
}

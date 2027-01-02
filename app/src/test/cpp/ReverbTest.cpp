// Run by CI: g++ with DspProcessor.cpp and ParametricEq.cpp, no Android needed.
#include <cmath>
#include <cstdio>
#include <cstdlib>
#include <limits>
#include <vector>

#include "DspProcessor.h"

using lastwave::audio::DspProcessor;
using lastwave::audio::Reverb;

namespace {

void check(bool ok, const char* what) {
    if (ok) return;
    std::fprintf(stderr, "FAILED: %s\n", what);
    std::exit(1);
}

std::vector<float> noise(std::size_t frames, float level) {
    std::vector<float> samples(frames * 2);
    unsigned state = 1;
    for (auto& sample : samples) {
        state = state * 1664525U + 1013904223U;
        sample = level * (static_cast<float>(state >> 8U) / 8388608.0F - 1.0F);
    }
    return samples;
}

double energy(const std::vector<float>& samples, std::size_t fromFrame, std::size_t toFrame) {
    double sum = 0.0;
    for (std::size_t i = fromFrame * 2; i < toFrame * 2; ++i) sum += static_cast<double>(samples[i]) * samples[i];
    return sum / static_cast<double>(toFrame - fromFrame);
}

void run(DspProcessor& dsp, std::vector<float>& samples) {
    for (std::size_t at = 0; at < samples.size(); at += 960) {
        dsp.process(samples.data() + at, static_cast<int>(std::min<std::size_t>(960, samples.size() - at) / 2));
    }
}

}  // namespace

int main() {
    for (const int rate : {44100, 48000, 192000}) {
        const auto second = static_cast<std::size_t>(rate);
        double previousTail = 0.0;
        for (const int type : {Reverb::kRoom, Reverb::kPlate, Reverb::kHall}) {
            DspProcessor dsp;
            dsp.setPeakProtectionEnabled(true);
            dsp.setReverb(type, 1.0F);
            dsp.configure(rate);
            auto loud = noise(second, 0.2F);
            const double before = energy(loud, second / 2, second);
            run(dsp, loud);
            const double after = energy(loud, second / 2, second);
            check(after > before * 0.3 && after < before * 2.5, "about as loud as the song");
            std::vector<float> silence(second * 2 * 8, 0.0F);
            run(dsp, silence);
            const double tail = energy(silence, second / 4, second / 2);
            check(tail > previousTail, "room, plate and hall ring longer in that order");
            previousTail = tail;
            check(energy(silence, second * 7, second * 8) < 1.0e-10, "the tail dies out");
        }
    }

    DspProcessor dsp;
    dsp.setPeakProtectionEnabled(true);
    dsp.configure(48000);
    const auto song = noise(48000, 0.5F);
    auto played = song;
    run(dsp, played);
    check(played == song, "off leaves the sound untouched");

    dsp.setReverb(Reverb::kHall, 0.5F);
    run(dsp, played);
    check(played != song, "on changes it");
    dsp.setReverb(Reverb::kRoom, 0.5F);
    std::vector<float> steady(48000 * 2, 0.0F);
    steady[100] = std::numeric_limits<float>::quiet_NaN();
    run(dsp, steady);
    auto next = noise(48000, 0.9F);
    run(dsp, next);
    for (const float sample : next) check(std::isfinite(sample) && std::abs(sample) <= 1.0F, "stays in range after a bad sample");

    dsp.setReverb(Reverb::kRoom, 0.0F);
    std::vector<float> fade(48000 * 4, 0.0F);
    run(dsp, fade);
    played = song;
    run(dsp, played);
    check(played == song, "untouched again after switching off");

    dsp.setReverb(Reverb::kHall, 1.0F);
    dsp.setBitPerfect(true);
    run(dsp, played);
    check(played == song, "bit-perfect wins");
    std::puts("reverb ok");
    return 0;
}

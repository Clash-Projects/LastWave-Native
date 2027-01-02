#pragma once

#include <cmath>

namespace lastwave::audio {

// Continuous C1 soft-knee limiter for the shared Oboe output path.
// Identity up to 0.85, asymptotically bounded below 0.98.
inline float softLimitOboe(float sample) noexcept {
    constexpr float kThreshold = 0.85F;
    constexpr float kCeiling = 0.98F;
    constexpr float kRange = kCeiling - kThreshold;
    if (!std::isfinite(sample)) return 0.0F;
    const float mag = std::abs(sample);
    if (mag <= kThreshold) return sample;
    return std::copysign(
        kThreshold + kRange * std::tanh((mag - kThreshold) / kRange),
        sample);
}

}  // namespace lastwave::audio

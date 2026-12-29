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

#pragma once

#include <algorithm>
#include <array>
#include <atomic>
#include <cmath>
#include <cstddef>
#include <vector>

namespace lastwave::audio {

/**
 * Stereo reverb: four allpass diffusers per side into eight delay lines that
 * feed back through a Householder matrix. The matrix keeps energy and every
 * line loses some per pass, so the tail always dies out.
 *
 * setTarget() may be called from any thread. Everything else belongs to the
 * audio thread, and only configure() allocates.
 */
class Reverb final {
public:
    static constexpr int kRoom = 0;
    static constexpr int kHall = 1;
    static constexpr int kPlate = 2;

    /** amount is 0..1; zero is off. */
    void setTarget(int type, float amount) noexcept {
        targetType_.store(std::clamp(type, kRoom, kPlate), std::memory_order_relaxed);
        targetAmount_.store(
            std::isfinite(amount) ? std::clamp(amount, 0.0F, 1.0F) : 0.0F,
            std::memory_order_release);
    }

    void configure(double sampleRate) {
        sampleRate_ = sampleRate;
        // 50 ms from silent to full, like the other effects.
        rampPerFrame_ = static_cast<float>(1.0 / (sampleRate * 0.050));
        for (auto& side : predelay_) side.allocate(frames(kMaxPredelayMs));
        for (std::size_t side = 0; side < 2; ++side) {
            for (std::size_t i = 0; i < kDiffusers; ++i) {
                // The right side is slightly longer, which is what makes the tail wide.
                diffusers_[side][i].allocate(frames(kDiffuserMs[i] + (side == 0 ? 0.0 : 0.53)));
            }
        }
        for (std::size_t i = 0; i < kLines; ++i) lines_[i].allocate(frames(kLineMs[i]));
        lowCut_ = onePole(150.0);
        blockAmount_ = targetAmount_.load(std::memory_order_acquire);
        applyType(targetType_.load(std::memory_order_relaxed));
        wet_ = blockAmount_;
    }

    /** Forgets the tail, e.g. after a seek. */
    void clear() noexcept {
        for (auto& side : predelay_) side.clear();
        for (auto& side : diffusers_) for (auto& diffuser : side) diffuser.clear();
        for (auto& line : lines_) line.clear();
        damped_.fill(0.0F);
        low_.fill(0.0F);
        dirty_ = false;
    }

    /** Reads the settings for the next block. Returns whether process() has work to do. */
    bool beginBlock() noexcept {
        blockAmount_ = targetAmount_.load(std::memory_order_acquire);
        blockType_ = targetType_.load(std::memory_order_relaxed);
        const bool active = isOn() || wet_ > 0.0F;
        if (!active && dirty_) clear();
        return active;
    }

    [[nodiscard]] bool isOn() const noexcept { return blockAmount_ > 0.0F; }

    void process(float& left, float& right) noexcept {
        // A new type changes the delay lengths, so it waits until the old one has faded out.
        const float target = blockType_ == type_ ? blockAmount_ : 0.0F;
        if (wet_ < target) {
            wet_ = std::min(target, wet_ + rampPerFrame_);
        } else if (wet_ > target) {
            wet_ = std::max(target, wet_ - rampPerFrame_);
        }
        if (wet_ == 0.0F && blockType_ != type_) applyType(blockType_);
        dirty_ = true;

        const std::array<float, 2> input{left, right};
        std::array<float, 2> diffused{};
        for (std::size_t side = 0; side < 2; ++side) {
            // One bad sample would otherwise go round forever.
            const float safe = std::isfinite(input[side]) ? input[side] : 0.0F;
            low_[side] += (safe - low_[side]) * lowCut_;
            float value = predelay_[side].tick(safe - low_[side]);
            for (auto& diffuser : diffusers_[side]) {
                const float delayed = diffuser.peek();
                const float in = value - kDiffusion * delayed;
                diffuser.push(in);
                value = delayed + kDiffusion * in;
            }
            diffused[side] = value * 0.5F;
        }

        std::array<float, kLines> out{};
        float sum = 0.0F;
        for (std::size_t i = 0; i < kLines; ++i) {
            damped_[i] += (lines_[i].peek() - damped_[i]) * damping_;
            out[i] = damped_[i] * decay_[i];
            sum += out[i];
        }
        const float shared = sum * (2.0F / static_cast<float>(kLines));
        for (std::size_t i = 0; i < kLines; ++i) lines_[i].push(diffused[i % 2] + out[i] - shared);

        const float wetLeft = (out[0] - out[2] + out[4] - out[6]) * outputGain_;
        const float wetRight = (out[1] - out[3] + out[5] - out[7]) * outputGain_;
        const float dry = 1.0F - 0.4F * wet_;
        left = left * dry + wetLeft * wet_;
        right = right * dry + wetRight * wet_;
    }

private:
    static constexpr std::size_t kLines = 8;
    static constexpr std::size_t kDiffusers = 4;
    static constexpr double kMaxPredelayMs = 24.0;
    static constexpr float kDiffusion = 0.62F;
    // Lengths without common factors, so the echoes do not line up into a ring.
    static constexpr std::array<double, kLines> kLineMs{31.1, 37.3, 41.9, 46.3, 52.7, 58.1, 63.7, 70.9};
    static constexpr std::array<double, kDiffusers> kDiffuserMs{3.59, 4.77, 9.31, 12.73};

    struct Type final {
        double size;
        double decaySeconds;
        double dampingHz;
        double predelayMs;
    };
    static constexpr std::array<Type, 3> kTypes{{
        {0.45, 0.6, 5000.0, 4.0},
        {1.00, 2.6, 4200.0, kMaxPredelayMs},
        {0.62, 1.7, 9000.0, 0.0},
    }};

    struct Delay final {
        std::vector<float> data = std::vector<float>(1, 0.0F);
        std::size_t length{1};
        std::size_t position{0};

        void allocate(std::size_t size) {
            data.assign(size, 0.0F);
            length = size;
            position = 0;
        }
        void setLength(std::size_t size) noexcept {
            length = std::clamp<std::size_t>(size, 1, data.size());
            position = 0;
        }
        void clear() noexcept { std::fill(data.begin(), data.end(), 0.0F); }
        [[nodiscard]] float peek() const noexcept { return data[position]; }
        void push(float value) noexcept {
            // Denormals at the end of a tail are slow on some CPUs.
            data[position] = std::abs(value) < 1.0e-15F ? 0.0F : value;
            if (++position >= length) position = 0;
        }
        float tick(float value) noexcept {
            const float delayed = peek();
            push(value);
            return delayed;
        }
    };

    [[nodiscard]] std::size_t frames(double milliseconds) const noexcept {
        return static_cast<std::size_t>(std::max(1.0, std::round(milliseconds * 0.001 * sampleRate_)));
    }

    [[nodiscard]] float onePole(double frequency) const noexcept {
        const double safe = std::min(frequency, sampleRate_ * 0.45);
        return static_cast<float>(1.0 - std::exp(-2.0 * 3.14159265358979323846 * safe / sampleRate_));
    }

    void applyType(int type) noexcept {
        type_ = type;
        blockType_ = type;
        const Type& shape = kTypes[static_cast<std::size_t>(type)];
        for (auto& side : predelay_) side.setLength(frames(shape.predelayMs));
        double kept = 0.0;
        for (std::size_t i = 0; i < kLines; ++i) {
            lines_[i].setLength(frames(kLineMs[i] * shape.size));
            // Down 60 dB after decaySeconds, whatever the length of the line.
            const double seconds = static_cast<double>(lines_[i].length) / sampleRate_;
            const double gain = std::pow(10.0, -3.0 * seconds / shape.decaySeconds);
            decay_[i] = static_cast<float>(gain);
            kept += gain * gain / static_cast<double>(kLines);
        }
        damping_ = onePole(shape.dampingHz);
        // Longer tails pile up more energy; this keeps every type about as loud as the song.
        outputGain_ = static_cast<float>(std::sqrt(1.0 - kept));
        clear();
    }

    std::atomic<int> targetType_{kRoom};
    std::atomic<float> targetAmount_{0.0F};
    int type_{kRoom};
    int blockType_{kRoom};
    float blockAmount_{0.0F};
    float wet_{0.0F};
    bool dirty_{false};
    double sampleRate_{48000.0};
    float rampPerFrame_{1.0F / 2400.0F};
    float lowCut_{0.0F};
    float damping_{1.0F};
    float outputGain_{0.0F};
    std::array<Delay, 2> predelay_{};
    std::array<std::array<Delay, kDiffusers>, 2> diffusers_{};
    std::array<Delay, kLines> lines_{};
    std::array<float, kLines> decay_{};
    std::array<float, kLines> damped_{};
    std::array<float, 2> low_{};
};

}  // namespace lastwave::audio

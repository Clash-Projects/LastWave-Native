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
#include "SoundGraph.h"

#include <algorithm>
#include <cmath>
#include <ctime>
#include <utility>

namespace lastwave::audio {
namespace {

constexpr float kPi = 3.14159265358979323846F;
// Far above any song, low enough that a runaway wiring cannot overflow.
constexpr float kRail = 8.0F;
constexpr float kFadeMs = 50.0F;
constexpr float kPitchWindowMs = 60.0F;
// How long sound takes to cross half an average head.
constexpr float kHeadSeconds = 0.0875F / 343.0F;
constexpr float kSpaceMs = 1.0F;
constexpr std::size_t kTankLines = 8;
// No common factors, so the echoes never pile up on one pitch.
constexpr std::array<float, kTankLines> kTankMs{31.7F, 37.3F, 41.9F, 47.3F, 53.9F, 61.1F, 67.9F, 73.3F};
constexpr std::array<float, 4> kSmearMs{5.3F, 7.9F, 11.7F, 13.1F};
constexpr float kTankMotionMs = 0.6F;
constexpr float kMaxSize = 2.0F;
constexpr float kChorusMs = 70.0F;

struct Range final {
    float low{0.0F};
    float high{0.0F};
};

struct BlockInfo final {
    int cost;
    std::array<Range, SoundNode::kMixParam> ranges;
};

// Order matches SoundBlock. A cost of 1 is about one filter.
constexpr std::array<BlockInfo, static_cast<std::size_t>(SoundBlock::kCount)> kBlocks{{
    {1, {{{-4.0F, 4.0F}, {-4.0F, 4.0F}}}},
    {1, {{{0.0F, 4.0F}}}},
    {1, {{{0.0F, 6.0F}, {20.0F, 20000.0F}, {0.1F, 12.0F}, {-24.0F, 24.0F}}}},
    {3, {{{0.0F, 36.0F}, {0.0F, 4.0F}, {-1.0F, 1.0F}}}},
    {1, {{{2.0F, 16.0F}, {500.0F, 192000.0F}}}},
    {2, {{{0.1F, 2000.0F}, {0.0F, 0.95F}, {200.0F, 20000.0F}, {0.0F, 1.0F}, {0.0F, 100.0F}}}},
    {3, {{{50.0F, 8000.0F}, {0.0F, 0.9F}}}},
    {1, {{{-1.0F, 1.0F}}}},
    {1, {{{0.0F, 4.0F}, {0.0F, 4.0F}}}},
    {2, {{{-60.0F, 0.0F}, {1.0F, 20.0F}, {0.1F, 200.0F}, {5.0F, 2000.0F}, {0.0F, 24.0F}, {0.0F, 24.0F}}}},
    {12, {{{0.0F, 2.0F}, {0.0F, 1.0F}}}},
    {4, {{{-12.0F, 12.0F}}}},
    {1, {{{0.0F, 1.0F}, {0.0F, 2.0F}}}},
    {1, {{{0.0F, 1.0F}, {0.0F, 100.0F}}}},
    {4, {{{-3600.0F, 3600.0F}, {-90.0F, 90.0F}, {0.3F, 20.0F}, {0.0F, 180.0F}}}},
    {1, {{{-1.0e6F, 1.0e6F}, {-1.0e6F, 1.0e6F}, {-1.0e6F, 1.0e6F}, {-1.0e6F, 1.0e6F}, {-1.0e6F, 1.0e6F}, {-1.0e6F, 1.0e6F}}}},
    {2, {{{-80.0F, 0.0F}, {0.0F, 80.0F}, {0.1F, 200.0F}, {5.0F, 2000.0F}}}},
    {2, {{{-24.0F, 24.0F}, {-24.0F, 24.0F}}}},
    {2, {{{0.0F, 3.0F}, {1.0F, 16000.0F}, {0.0F, 1.0F}, {-100.0F, 100.0F}}}},
    {14, {{{0.2F, kMaxSize}, {0.1F, 30.0F}, {0.0F, 250.0F}, {200.0F, 20000.0F}, {20.0F, 1000.0F}, {0.0F, 1.0F}, {0.0F, 1.0F}}}},
    {5, {{{1.0F, 6.0F}, {0.0F, 10.0F}, {0.0F, 15.0F}, {1.0F, 50.0F}, {0.0F, 1.0F}}}},
    {2, {{{0.0F, 1.0F}, {10.0F, 2000.0F}, {0.0F, 1.0F}}}},
}};

bool finite(const SoundParam& param) noexcept {
    return std::isfinite(param.base) && std::isfinite(param.depth);
}

/** The most a setting asks for. Movers give 0..1; one driven by kMath or kFormula can ask for more and is cut there. */
float longest(const SoundParam& param, Range range) noexcept {
    return std::clamp(param.mover >= 0 ? std::max(param.base, param.base + param.depth) : param.base, range.low, range.high);
}

/** How much of the song a block has to remember for a setting of the maker's. */
float memoryMs(const SoundNode& node) noexcept {
    const auto& ranges = kBlocks[static_cast<std::size_t>(node.block)].ranges;
    switch (static_cast<SoundBlock>(node.block)) {
        case SoundBlock::kDelay: return longest(node.params[0], ranges[0]) + longest(node.params[4], ranges[4]);
        case SoundBlock::kStutter: return longest(node.params[1], ranges[1]);
        default: return 0.0F;
    }
}

/** A choice, as a number. Rounded: one that glides to 2 only ever gets very near it. */
int chosen(float value) noexcept { return static_cast<int>(std::lround(value)); }

float shaped(SoundShape shape, float x) noexcept {
    switch (shape) {
        case SoundShape::kTube: return x > 0.0F ? std::tanh(x) : x / (1.0F - x);
        case SoundShape::kTape: return std::atan(x * kPi * 0.5F) * 2.0F / kPi;
        case SoundShape::kClip: return std::clamp(x, -1.0F, 1.0F);
        case SoundShape::kFold: return std::sin(x * kPi * 0.5F);
        case SoundShape::kSoft:
        default: return std::tanh(x);
    }
}

/** Rounds off the jump of a saw or square, which would whistle otherwise. */
float corner(float phase, float advance) noexcept {
    if (phase < advance) {
        const float t = phase / advance;
        return t + t - t * t - 1.0F;
    }
    if (phase > 1.0F - advance) {
        const float t = (phase - 1.0F) / advance;
        return t * t + t + t + 1.0F;
    }
    return 0.0F;
}

float decibels(float value) noexcept { return std::pow(10.0F, value / 20.0F); }

float railed(float value) noexcept {
    return std::isfinite(value) ? std::clamp(value, -kRail, kRail) : 0.0F;
}

double threadSeconds() noexcept {
    timespec now{};
    clock_gettime(CLOCK_THREAD_CPUTIME_ID, &now);
    return static_cast<double>(now.tv_sec) + static_cast<double>(now.tv_nsec) * 1.0e-9;
}

/** How many numbers a step takes off the stack; every step but kStore puts one back. */
int taken(SoundOp op) noexcept {
    switch (op) {
        case SoundOp::kNumber:
        case SoundOp::kLoad:
        case SoundOp::kRandom:
            return 0;
        case SoundOp::kAdd:
        case SoundOp::kSubtract:
        case SoundOp::kMultiply:
        case SoundOp::kDivide:
        case SoundOp::kMin:
        case SoundOp::kMax:
        case SoundOp::kPower:
        case SoundOp::kModulo:
        case SoundOp::kLess:
        case SoundOp::kGreater:
            return 2;
        case SoundOp::kChoose:
            return 3;
        default:
            return 1;
    }
}

}  // namespace

const char* SoundFormula::problem() const noexcept {
    if (steps.empty()) return "the formula is empty";
    if (steps.size() > kMaxSteps) return "the formula is too long";
    int depth = 0;
    for (const SoundStep& step : steps) {
        if (step.op < 0 || step.op >= static_cast<std::int32_t>(SoundOp::kCount)) return "unknown step in the formula";
        if (!std::isfinite(step.value)) return "a number in the formula is not one";
        const auto op = static_cast<SoundOp>(step.op);
        if (op == SoundOp::kLoad || op == SoundOp::kStore) {
            const auto first = static_cast<float>(op == SoundOp::kStore ? kFirstMemory : 0);
            if (step.value < first || step.value >= static_cast<float>(kVariables)) return "unknown variable in the formula";
        }
        depth -= taken(op);
        if (depth < 0) return "the formula misses a value";
        if (op != SoundOp::kStore) ++depth;
        if (depth > static_cast<int>(kStack)) return "the formula is nested too deeply";
    }
    return depth == 1 ? nullptr : "the formula must give one value";
}

int SoundFormula::cost() const noexcept {
    int quarters = 0;
    for (const SoundStep& step : steps) {
        const auto op = static_cast<SoundOp>(step.op);
        const bool slow = op == SoundOp::kSin || op == SoundOp::kCos || op == SoundOp::kTanh || op == SoundOp::kExp ||
            op == SoundOp::kLog || op == SoundOp::kPower || op == SoundOp::kModulo;
        quarters += slow ? 4 : 1;
    }
    return quarters / 4;
}

const char* SoundProgram::decode(const float* data, std::size_t size, SoundProgram& out) {
    constexpr const char* kBroken = "the program is damaged or too big";
    std::size_t at = 0;
    bool whole = true;
    const auto number = [&]() -> float {
        if (at < size && std::isfinite(data[at])) return data[at++];
        whole = false;
        return 0.0F;
    };
    // Out-of-range counts and indexes become -2, which no rule accepts.
    const auto integer = [&]() -> std::int32_t {
        const float value = number();
        return value >= -1.0F && value <= 4096.0F ? static_cast<std::int32_t>(value) : -2;
    };
    const auto params = [&](auto& target) {
        for (SoundParam& param : target) {
            param.base = number();
            param.mover = integer();
            param.depth = number();
        }
    };
    const auto formula = [&](SoundFormula& target) {
        const std::int32_t steps = integer();
        if (steps < 0 || steps > static_cast<std::int32_t>(SoundFormula::kMaxSteps)) return false;
        target.steps.resize(static_cast<std::size_t>(steps));
        for (SoundStep& step : target.steps) {
            step.op = integer();
            step.value = number();
        }
        return true;
    };
    const std::int32_t nodeCount = integer();
    const std::int32_t moverCount = integer();
    const std::int32_t knobCount = integer();
    if (!whole || nodeCount < 0 || moverCount < 0 || knobCount < 0 ||
        nodeCount > static_cast<std::int32_t>(kMaxNodes) ||
        moverCount > static_cast<std::int32_t>(kMaxMovers) ||
        knobCount > static_cast<std::int32_t>(kMaxKnobs)) {
        return kBroken;
    }
    SoundProgram program;
    program.nodes.resize(static_cast<std::size_t>(nodeCount));
    program.movers.resize(static_cast<std::size_t>(moverCount));
    program.knobs.resize(static_cast<std::size_t>(knobCount));
    for (SoundNode& node : program.nodes) {
        node.block = integer();
        node.a = integer();
        node.b = integer();
        params(node.params);
        if (!formula(node.formula)) return kBroken;
    }
    for (SoundMove& mover : program.movers) {
        mover.mover = integer();
        mover.source = integer();
        params(mover.params);
        if (!formula(mover.formula)) return kBroken;
        const std::int32_t points = integer();
        if (points < 0 || points > static_cast<std::int32_t>(SoundMove::kMaxPoints)) return kBroken;
        mover.points.resize(static_cast<std::size_t>(points));
        for (float& point : mover.points) point = number();
    }
    for (float& knob : program.knobs) knob = number();
    if (!whole || at != size) return kBroken;
    if (const char* wrong = program.problem(); wrong != nullptr) return wrong;
    out = std::move(program);
    return nullptr;
}

int SoundProgram::cost() const noexcept {
    int total = 0;
    for (const SoundNode& node : nodes) total += kBlocks[static_cast<std::size_t>(node.block)].cost + node.formula.cost();
    return total;
}

const char* SoundProgram::problem() const noexcept {
    if (nodes.size() > kMaxNodes) return "too many blocks";
    if (movers.size() > kMaxMovers) return "too many movers";
    if (knobs.size() > kMaxKnobs) return "too many knobs";
    double delaySeconds = 0.0;
    for (std::size_t i = 0; i < nodes.size(); ++i) {
        const SoundNode& node = nodes[i];
        const auto self = static_cast<std::int32_t>(i) + 1;
        if (node.block < 0 || node.block >= static_cast<std::int32_t>(SoundBlock::kCount)) return "unknown block";
        if (node.a < 0 || node.a >= self || node.b < -1 || node.b >= self) return "a block may only listen to earlier ones";
        for (const SoundParam& param : node.params) {
            if (!finite(param)) return "a setting is not a number";
            if (param.mover < -1 || param.mover >= static_cast<std::int32_t>(movers.size())) return "unknown mover";
        }
        if (node.block == static_cast<std::int32_t>(SoundBlock::kFormula)) {
            if (const char* wrong = node.formula.problem(); wrong != nullptr) return wrong;
        } else if (!node.formula.steps.empty()) {
            return "only a formula block has a formula";
        }
        delaySeconds += static_cast<double>(memoryMs(node)) * 0.001;
    }
    for (std::size_t i = 0; i < movers.size(); ++i) {
        const SoundMove& mover = movers[i];
        if (mover.mover < 0 || mover.mover >= static_cast<std::int32_t>(SoundMover::kCount)) return "unknown mover";
        if (mover.source < 0 || mover.source > static_cast<std::int32_t>(nodes.size())) return "a mover follows an unknown block";
        for (const SoundParam& param : mover.params) {
            if (!finite(param)) return "a setting is not a number";
            if (param.mover < -1 || param.mover >= static_cast<std::int32_t>(i)) return "a mover may only follow earlier ones";
        }
        if (mover.mover == static_cast<std::int32_t>(SoundMover::kKnob)) {
            const float index = mover.params[0].base;
            if (index < 0.0F || index >= static_cast<float>(knobs.size())) return "unknown knob";
        }
        if (mover.mover == static_cast<std::int32_t>(SoundMover::kFormula)) {
            if (const char* wrong = mover.formula.problem(); wrong != nullptr) return wrong;
        } else if (!mover.formula.steps.empty()) {
            return "only a formula mover has a formula";
        }
        if ((mover.mover == static_cast<std::int32_t>(SoundMover::kMap)) == mover.points.empty()) return "a map needs points, and only a map";
        for (const float point : mover.points) {
            if (!(point >= 0.0F && point <= 1.0F)) return "the points of a map go from 0 to 1";
        }
    }
    for (const float knob : knobs) {
        if (!std::isfinite(knob)) return "a knob is not a number";
    }
    if (delaySeconds > kMaxDelaySeconds) return "too much delay";
    if (cost() > kMaxCost) return "too heavy";
    return nullptr;
}

void SoundGraph::Line::allocate(double frames) {
    std::size_t size = 4;
    while (static_cast<double>(size) < frames + 4.0) size *= 2;
    data.assign(size, 0.0F);
    mask = size - 1;
    next = 0;
}

void SoundGraph::Line::push(float value) noexcept {
    // Denormals at the end of a tail are slow on some CPUs.
    data[next] = std::abs(value) < 1.0e-15F ? 0.0F : railed(value);
    next = (next + 1) & mask;
}

float SoundGraph::Line::at(float frames) const noexcept {
    const float safe = std::clamp(frames, 0.0F, static_cast<float>(mask - 1));
    const auto whole = static_cast<std::size_t>(safe);
    const float part = safe - static_cast<float>(whole);
    const float newer = data[(next - 1 - whole) & mask];
    const float older = data[(next - 2 - whole) & mask];
    return newer + (older - newer) * part;
}

SoundGraph::SoundGraph(const SoundProgram& program, double sampleRate) : sampleRate_(sampleRate) {
    for (std::size_t i = 0; i < knobs_.size(); ++i) {
        knobs_[i].store(i < program.knobs.size() ? program.knobs[i] : 0.0F, std::memory_order_relaxed);
    }
    nodes_.resize(program.nodes.size());
    for (std::size_t i = 0; i < nodes_.size(); ++i) {
        Node& node = nodes_[i];
        node.spec = program.nodes[i];
        switch (static_cast<SoundBlock>(node.spec.block)) {
            case SoundBlock::kDelay:
            case SoundBlock::kStutter:
                for (Line& line : node.lines) line.allocate(static_cast<double>(memoryMs(node.spec)) * 0.001 * sampleRate_);
                break;
            case SoundBlock::kChorus:
                for (Line& line : node.lines) line.allocate(static_cast<double>(kChorusMs) * 0.001 * sampleRate_);
                break;
            case SoundBlock::kAmbience:
                for (Line& line : node.lines) line.allocate(0.25 * sampleRate_);
                node.tank.resize(kTankLines + kSmearMs.size());
                for (std::size_t line = 0; line < node.tank.size(); ++line) {
                    const float ms = line < kTankLines ? kTankMs[line] * kMaxSize + kTankMotionMs : kSmearMs[line - kTankLines];
                    node.tank[line].allocate(static_cast<double>(ms) * 0.001 * sampleRate_);
                }
                break;
            case SoundBlock::kPitch:
                for (Line& line : node.lines) line.allocate(static_cast<double>(kPitchWindowMs) * 0.001 * sampleRate_);
                break;
            case SoundBlock::kSpace:
                for (Line& line : node.lines) line.allocate(static_cast<double>(kSpaceMs) * 0.001 * sampleRate_);
                break;
            case SoundBlock::kReverb:
                node.reverb = std::make_unique<Reverb>();
                node.reverb->configure(sampleRate_);
                break;
            default:
                break;
        }
    }
    movers_.resize(program.movers.size());
    for (std::size_t i = 0; i < movers_.size(); ++i) movers_[i].spec = program.movers[i];
    clear();
}

void SoundGraph::setKnob(std::size_t index, float value) noexcept {
    if (index < knobs_.size() && std::isfinite(value)) knobs_[index].store(value, std::memory_order_relaxed);
}

void SoundGraph::setBlend(float leaving, float arriving) noexcept {
    blend_[0].store(leaving, std::memory_order_relaxed);
    blend_[1].store(arriving, std::memory_order_relaxed);
}

void SoundGraph::clear() noexcept {
    for (Node& node : nodes_) {
        node.state.fill(0.0F);
        for (Line& line : node.lines) std::fill(line.data.begin(), line.data.end(), 0.0F);
        for (Line& line : node.tank) std::fill(line.data.begin(), line.data.end(), 0.0F);
        if (node.reverb) node.reverb->clear();
        for (auto& side : node.out) side.fill(0.0F);
    }
    for (Mover& mover : movers_) {
        mover.state.fill(0.0F);
        mover.phase = 0.0;
        mover.value = 0.0F;
    }
    fresh_ = true;
}

float SoundGraph::read(const SoundParam& param) const noexcept {
    return param.mover < 0
        ? param.base
        : param.base + param.depth * movers_[static_cast<std::size_t>(param.mover)].value;
}

const SoundGraph::Buffer& SoundGraph::outputOf(std::int32_t index) const noexcept {
    return index <= 0 ? input_ : nodes_[static_cast<std::size_t>(index) - 1].out;
}

float SoundGraph::easing(float milliseconds, std::size_t frames) const noexcept {
    const float length = std::max(milliseconds, 0.01F) * 0.001F * static_cast<float>(sampleRate_);
    return 1.0F - std::exp(-static_cast<float>(frames) / length);
}

float SoundGraph::random() noexcept {
    seed_ ^= seed_ << 13U;
    seed_ ^= seed_ >> 17U;
    seed_ ^= seed_ << 5U;
    return static_cast<float>(seed_ >> 8U) / 16777216.0F;
}

void SoundGraph::move(Mover& mover, std::size_t frames) noexcept {
    const float x = read(mover.spec.params[0]);
    const float y = read(mover.spec.params[1]);
    const float z = read(mover.spec.params[2]);
    const double seconds = static_cast<double>(frames) / sampleRate_;
    switch (static_cast<SoundMover>(mover.spec.mover)) {
        case SoundMover::kKnob: {
            const float knob = knobs_[static_cast<std::size_t>(mover.spec.params[0].base)].load(std::memory_order_relaxed);
            mover.value = fresh_ ? knob : mover.value + (knob - mover.value) * easing(20.0F, frames);
            break;
        }
        case SoundMover::kWave: {
            mover.phase += static_cast<double>(std::clamp(y, 0.0F, 30.0F)) * seconds;
            mover.phase -= std::floor(mover.phase);
            const float shifted = static_cast<float>(mover.phase) + z;
            const float turn = shifted - std::floor(shifted);
            const int shape = chosen(std::clamp(x, 0.0F, 3.0F));
            if (shape == 0) {
                mover.value = 0.5F + 0.5F * std::sin(2.0F * kPi * turn);
            } else if (shape == 1) {
                mover.value = turn < 0.5F ? turn * 2.0F : 2.0F - turn * 2.0F;
            } else if (shape == 2) {
                // Not eased: the wrap is what carries a full circle on.
                mover.value = turn;
            } else {
                mover.value += ((turn < 0.5F ? 1.0F : 0.0F) - mover.value) * easing(4.0F, frames);
            }
            break;
        }
        case SoundMover::kDrift: {
            if (fresh_) mover.state = {random(), random()};
            mover.phase += static_cast<double>(std::clamp(x, 0.0F, 30.0F)) * seconds;
            if (mover.phase >= 1.0) {
                mover.phase -= std::floor(mover.phase);
                mover.state[0] = mover.state[1];
                mover.state[1] = random();
            }
            const auto part = static_cast<float>(mover.phase);
            const float smooth = part * part * (3.0F - 2.0F * part);
            mover.value = mover.state[0] + (mover.state[1] - mover.state[0]) * smooth;
            break;
        }
        case SoundMover::kLevel: {
            // The source plays after the movers, so this is its last chunk: under a millisecond late.
            const Buffer& source = outputOf(mover.spec.source);
            float peak = 0.0F;
            for (const auto& side : source) {
                for (std::size_t i = 0; i < frames; ++i) peak = std::max(peak, std::abs(side[i]));
            }
            float& level = mover.state[0];
            level += (peak - level) * easing(peak > level ? x : y, frames);
            mover.value = std::clamp(level * z, 0.0F, 1.0F);
            break;
        }
        case SoundMover::kBeat: {
            const Buffer& source = outputOf(mover.spec.source);
            float& low = mover.state[0];
            float& fast = mover.state[1];
            float& slow = mover.state[2];
            float& wait = mover.state[3];
            const float cut = 1.0F - std::exp(-2.0F * kPi * 120.0F / static_cast<float>(sampleRate_));
            float peak = 0.0F;
            for (std::size_t i = 0; i < frames; ++i) {
                low += ((source[0][i] + source[1][i]) * 0.5F - low) * cut;
                peak = std::max(peak, std::abs(low));
            }
            fast += (peak - fast) * easing(peak > fast ? 3.0F : 60.0F, frames);
            slow += (peak - slow) * easing(400.0F, frames);
            wait = std::max(0.0F, wait - static_cast<float>(seconds));
            mover.value -= mover.value * easing(std::clamp(x, 5.0F, 5000.0F), frames);
            if (wait == 0.0F && fast > 0.01F && fast > slow * 1.6F) {
                mover.value = 1.0F;
                wait = 0.2F;
            }
            break;
        }
        case SoundMover::kBlend: {
            // The host only says where the blend is about every 60 ms.
            const float now = blend_[mover.spec.params[0].base >= 1.0F ? 1 : 0].load(std::memory_order_relaxed);
            mover.value = fresh_ ? now : mover.value + (now - mover.value) * easing(60.0F, frames);
            break;
        }
        case SoundMover::kMap: {
            const std::vector<float>& points = mover.spec.points;
            const float at = std::clamp(x, 0.0F, 1.0F);
            const std::size_t last = points.size() - 1;
            if (y >= 0.5F) {
                const float place = at * static_cast<float>(last);
                const std::size_t before = std::min(static_cast<std::size_t>(place), last);
                const std::size_t after = std::min(before + 1, last);
                mover.value = points[before] + (points[after] - points[before]) * (place - static_cast<float>(before));
            } else {
                const float point = points[std::min(static_cast<std::size_t>(at * static_cast<float>(points.size())), last)];
                mover.value = fresh_ ? point : mover.value + (point - mover.value) * easing(4.0F, frames);
            }
            break;
        }
        case SoundMover::kFormula: {
            std::array<float, SoundFormula::kVariables> variables{};
            for (const auto& side : outputOf(mover.spec.source)) {
                for (std::size_t i = 0; i < frames; ++i) variables[0] = std::max(variables[0], std::abs(side[i]));
            }
            variables[3] = static_cast<float>(1.0 / seconds);
            for (std::size_t i = 0; i < SoundFormula::kSettings; ++i) variables[SoundFormula::kFirstSetting + i] = read(mover.spec.params[i]);
            std::copy(mover.state.begin(), mover.state.end(), variables.begin() + SoundFormula::kFirstMemory);
            mover.value = evaluate(mover.spec.formula, variables);
            std::copy_n(variables.begin() + SoundFormula::kFirstMemory, SoundFormula::kMemory, mover.state.begin());
            break;
        }
        case SoundMover::kMath:
        default:
            mover.value = x * y + z;
            break;
    }
    mover.value = std::isfinite(mover.value) ? std::clamp(mover.value, -1.0e6F, 1.0e6F) : 0.0F;
}

const SoundGraph::Buffer& SoundGraph::run(std::size_t frames) noexcept {
    for (Mover& mover : movers_) move(mover, frames);
    for (Node& node : nodes_) play(node, frames);
    fresh_ = false;
    return nodes_.empty() ? input_ : nodes_.back().out;
}

void SoundGraph::play(Node& node, std::size_t frames) noexcept {
    const BlockInfo& info = kBlocks[static_cast<std::size_t>(node.spec.block)];
    node.before = node.now;
    for (std::size_t i = 0; i < SoundNode::kMixParam; ++i) {
        node.now[i] = std::clamp(read(node.spec.params[i]), info.ranges[i].low, info.ranges[i].high);
    }
    node.now[SoundNode::kMixParam] = std::clamp(read(node.spec.params[SoundNode::kMixParam]), 0.0F, 1.0F);
    if (fresh_) node.before = node.now;

    const Buffer& in = outputOf(node.spec.a);
    Buffer& out = node.out;
    const float step = 1.0F / static_cast<float>(frames);
    // Settings glide across the chunk, so a moving one does not step.
    const auto glide = [&](std::size_t param, std::size_t frame) noexcept {
        return node.before[param] +
            (node.now[param] - node.before[param]) * static_cast<float>(frame + 1) * step;
    };

    switch (static_cast<SoundBlock>(node.spec.block)) {
        case SoundBlock::kMix: {
            const Buffer* other = node.spec.b < 0 ? nullptr : &outputOf(node.spec.b);
            for (std::size_t side = 0; side < 2; ++side) {
                for (std::size_t i = 0; i < frames; ++i) {
                    out[side][i] = in[side][i] * glide(0, i) + (other ? (*other)[side][i] * glide(1, i) : 0.0F);
                }
            }
            break;
        }
        case SoundBlock::kGain:
            for (std::size_t side = 0; side < 2; ++side) {
                for (std::size_t i = 0; i < frames; ++i) out[side][i] = in[side][i] * glide(0, i);
            }
            break;
        case SoundBlock::kFilter:
            filter(node, in, frames);
            break;
        case SoundBlock::kDrive:
            drive(node, in, frames);
            break;
        case SoundBlock::kCrush:
            crush(node, in, frames);
            break;
        case SoundBlock::kDelay:
            delay(node, in, frames);
            break;
        case SoundBlock::kPhaser:
            phaser(node, in, frames);
            break;
        case SoundBlock::kPan:
            for (std::size_t i = 0; i < frames; ++i) {
                // The far side moves over instead of vanishing, so nothing in the song is lost.
                const float pan = glide(0, i);
                const float left = in[0][i];
                const float right = in[1][i];
                out[0][i] = pan > 0.0F ? left * (1.0F - pan) : left + right * -pan * 0.7071F;
                out[1][i] = pan > 0.0F ? right + left * pan * 0.7071F : right * (1.0F + pan);
            }
            break;
        case SoundBlock::kMidSide:
            for (std::size_t i = 0; i < frames; ++i) {
                const float middle = (in[0][i] + in[1][i]) * 0.5F * glide(0, i);
                const float sides = (in[0][i] - in[1][i]) * 0.5F * glide(1, i);
                out[0][i] = middle + sides;
                out[1][i] = middle - sides;
            }
            break;
        case SoundBlock::kCompressor:
            compressor(node, in, frames);
            break;
        case SoundBlock::kReverb:
            node.reverb->setTarget(chosen(node.now[0]), node.now[1]);
            if (node.reverb->beginBlock()) {
                for (std::size_t i = 0; i < frames; ++i) {
                    float left = in[0][i];
                    float right = in[1][i];
                    node.reverb->process(left, right);
                    out[0][i] = left;
                    out[1][i] = right;
                }
            } else {
                out = in;
            }
            break;
        case SoundBlock::kPitch:
            pitch(node, in, frames);
            break;
        case SoundBlock::kSpace:
            space(node, in, frames);
            break;
        case SoundBlock::kFormula:
            formula(node, in, frames);
            break;
        case SoundBlock::kNoise:
            noise(node, frames);
            break;
        case SoundBlock::kGate:
            gate(node, in, frames);
            break;
        case SoundBlock::kPunch:
            punch(node, in, frames);
            break;
        case SoundBlock::kTone:
            tone(node, frames);
            break;
        case SoundBlock::kAmbience:
            ambience(node, in, frames);
            break;
        case SoundBlock::kChorus:
            chorus(node, in, frames);
            break;
        case SoundBlock::kStutter:
            stutter(node, in, frames);
            break;
        case SoundBlock::kCrackle:
        default: {
            const float chance = node.now[1] / static_cast<float>(sampleRate_);
            const float fall = std::exp(-1.0F / (0.0006F * static_cast<float>(sampleRate_)));
            for (std::size_t i = 0; i < frames; ++i) {
                for (std::size_t side = 0; side < 2; ++side) {
                    float& click = node.state[side];
                    click *= fall;
                    if (random() < chance) click = random() * 2.0F - 1.0F;
                    if (std::abs(click) < 1.0e-6F) click = 0.0F;
                    out[side][i] = click * glide(0, i);
                }
            }
            break;
        }
    }

    for (std::size_t side = 0; side < 2; ++side) {
        for (std::size_t i = 0; i < frames; ++i) {
            const float mix = glide(SoundNode::kMixParam, i);
            const float value = mix == 1.0F ? out[side][i] : in[side][i] + (out[side][i] - in[side][i]) * mix;
            out[side][i] = railed(value);
        }
    }
    for (float& value : node.state) {
        if (!std::isfinite(value) || std::abs(value) < 1.0e-15F) value = 0.0F;
    }
}

// Zero-delay state variable filter: stays stable however fast its frequency moves.
void SoundGraph::filter(Node& node, const Buffer& in, std::size_t frames) noexcept {
    const auto shape = static_cast<SoundFilter>(chosen(node.now[0]));
    const float frequency = std::min(node.now[1], static_cast<float>(sampleRate_) * 0.45F);
    const float q = node.now[2];
    const float amp = std::pow(10.0F, node.now[3] / 40.0F);
    float g = std::tan(kPi * frequency / static_cast<float>(sampleRate_));
    float k = 1.0F / q;
    float m0 = 0.0F;
    float m1 = 0.0F;
    float m2 = 0.0F;
    switch (shape) {
        case SoundFilter::kLowPass: m2 = 1.0F; break;
        case SoundFilter::kHighPass: m0 = 1.0F; m1 = -k; m2 = -1.0F; break;
        case SoundFilter::kBandPass: m1 = k; break;
        case SoundFilter::kNotch: m0 = 1.0F; m1 = -k; break;
        case SoundFilter::kPeak: k = 1.0F / (q * amp); m0 = 1.0F; m1 = k * (amp * amp - 1.0F); break;
        case SoundFilter::kLowShelf: g /= std::sqrt(amp); m0 = 1.0F; m1 = k * (amp - 1.0F); m2 = amp * amp - 1.0F; break;
        case SoundFilter::kHighShelf:
        default: g *= std::sqrt(amp); m0 = amp * amp; m1 = k * (1.0F - amp) * amp; m2 = 1.0F - amp * amp; break;
    }
    const float a1 = 1.0F / (1.0F + g * (g + k));
    const float a2 = g * a1;
    const float a3 = g * a2;
    for (std::size_t side = 0; side < 2; ++side) {
        float& first = node.state[side * 2];
        float& second = node.state[side * 2 + 1];
        for (std::size_t i = 0; i < frames; ++i) {
            const float v0 = in[side][i];
            const float v3 = v0 - second;
            const float v1 = a1 * first + a2 * v3;
            const float v2 = second + a2 * first + a3 * v3;
            first = 2.0F * v1 - first;
            second = 2.0F * v2 - second;
            node.out[side][i] = m0 * v0 + m1 * v1 + m2 * v2;
        }
    }
}

void SoundGraph::crush(Node& node, const Buffer& in, std::size_t frames) noexcept {
    const float levels = std::exp2(node.now[0] - 1.0F);
    const float advance = std::min(1.0F, node.now[1] / static_cast<float>(sampleRate_));
    float& phase = node.state[2];
    for (std::size_t i = 0; i < frames; ++i) {
        phase += advance;
        if (phase >= 1.0F) {
            phase -= 1.0F;
            for (std::size_t side = 0; side < 2; ++side) node.state[side] = std::round(in[side][i] * levels) / levels;
        }
        for (std::size_t side = 0; side < 2; ++side) node.out[side][i] = node.state[side];
    }
}

void SoundGraph::delay(Node& node, const Buffer& in, std::size_t frames) noexcept {
    const float perMs = static_cast<float>(sampleRate_) * 0.001F;
    const float from = node.before[0] * perMs;
    const float to = node.now[0] * perMs;
    const float feedback = node.now[1];
    const float cut = std::min(node.now[2], static_cast<float>(sampleRate_) * 0.45F);
    const float damping = 1.0F - std::exp(-2.0F * kPi * cut / static_cast<float>(sampleRate_));
    const float cross = node.now[3];
    const float laterFrom = node.before[4] * perMs;
    const float laterTo = node.now[4] * perMs;
    for (std::size_t i = 0; i < frames; ++i) {
        const float part = static_cast<float>(i + 1) / static_cast<float>(frames);
        const float time = from + (to - from) * part;
        const float later = laterFrom + (laterTo - laterFrom) * part;
        std::array<float, 2> echo{};
        for (std::size_t side = 0; side < 2; ++side) {
            echo[side] = node.lines[side].at(time - 1.0F + (side == 0 ? 0.0F : later));
            node.out[side][i] = echo[side];
            node.state[side] += (echo[side] - node.state[side]) * damping;
        }
        for (std::size_t side = 0; side < 2; ++side) {
            const float back = node.state[side] + (node.state[1 - side] - node.state[side]) * cross;
            node.lines[side].push(in[side][i] + back * feedback);
        }
    }
}

void SoundGraph::phaser(Node& node, const Buffer& in, std::size_t frames) noexcept {
    constexpr std::size_t kStages = 6;
    const float frequency = std::min(node.now[0], static_cast<float>(sampleRate_) * 0.45F);
    const float tangent = std::tan(kPi * frequency / static_cast<float>(sampleRate_));
    const float turn = (tangent - 1.0F) / (tangent + 1.0F);
    const float feedback = node.now[1];
    for (std::size_t side = 0; side < 2; ++side) {
        float* stages = node.state.data() + side * (kStages + 1);
        float& last = stages[kStages];
        for (std::size_t i = 0; i < frames; ++i) {
            float value = in[side][i] + last * feedback;
            for (std::size_t stage = 0; stage < kStages; ++stage) {
                const float shifted = turn * value + stages[stage];
                stages[stage] = value - turn * shifted;
                value = shifted;
            }
            last = value;
            node.out[side][i] = (in[side][i] + value) * 0.5F;
        }
    }
}

void SoundGraph::compressor(Node& node, const Buffer& in, std::size_t frames) noexcept {
    const Buffer& key = node.spec.b < 0 ? in : outputOf(node.spec.b);
    float peak = 0.0F;
    for (const auto& side : key) {
        for (std::size_t i = 0; i < frames; ++i) peak = std::max(peak, std::abs(side[i]));
    }
    float& level = node.state[0];
    // Kept as distance from 1, so a cleared state means "not turned down".
    float& gain = node.state[1];
    level += (peak - level) * easing(peak > level ? node.now[2] : node.now[3], frames);
    const float above = 20.0F * std::log10(std::max(level, 1.0e-6F)) - node.now[0];
    const float knee = node.now[5];
    const float into = above + knee * 0.5F;
    const float over = knee > 0.0F && into > 0.0F && into < knee ? into * into / (2.0F * knee) : std::max(0.0F, above);
    const float wanted = std::pow(10.0F, (node.now[4] - over * (1.0F - 1.0F / node.now[1])) / 20.0F) - 1.0F;
    const float from = fresh_ ? wanted : gain;
    gain = wanted;
    for (std::size_t side = 0; side < 2; ++side) {
        for (std::size_t i = 0; i < frames; ++i) {
            const float part = static_cast<float>(i + 1) / static_cast<float>(frames);
            node.out[side][i] = in[side][i] * (1.0F + from + (wanted - from) * part);
        }
    }
}

// Two taps slide through a short window half a turn apart; each is silent when it jumps back.
void SoundGraph::pitch(Node& node, const Buffer& in, std::size_t frames) noexcept {
    const float window = kPitchWindowMs * 0.001F * static_cast<float>(sampleRate_);
    const float ratio = std::exp2(node.now[0] / 12.0F);
    float& phase = node.state[0];
    float slide = (1.0F - ratio) / window;
    if (std::abs(ratio - 1.0F) < 1.0e-4F) {
        // Untuned: settle where one tap carries everything, or the two would comb.
        const float rest = std::round(phase * 2.0F) * 0.5F;
        const float most = 0.1F / static_cast<float>(sampleRate_);
        slide = std::clamp((rest - phase) / static_cast<float>(frames), -most, most);
    }
    for (std::size_t i = 0; i < frames; ++i) {
        phase += slide;
        phase -= std::floor(phase);
        const float other = phase < 0.5F ? phase + 0.5F : phase - 0.5F;
        const float wave = std::sin(kPi * phase);
        const float share = wave * wave;
        for (std::size_t side = 0; side < 2; ++side) {
            node.lines[side].push(in[side][i]);
            node.out[side][i] = node.lines[side].at(phase * window) * share +
                node.lines[side].at(other * window) * (1.0F - share);
        }
    }
}

/**
 * The song's left and right as two loudspeakers placed around the head. Each
 * ear hears each of them later and duller the further it is turned away, plus
 * one echo off the outer ear, whose timing is what tells height.
 */
void SoundGraph::space(Node& node, const Buffer& in, std::size_t frames) noexcept {
    constexpr float kEarEcho = 0.45F;
    const auto rate = static_cast<float>(sampleRate_);
    const float up = node.now[1] * kPi / 180.0F;
    const float distance = node.now[2];
    const float level = 0.6F * (distance < 1.0F ? 1.5F - 0.5F * distance : 1.0F / distance);
    if (speaker_.load(std::memory_order_relaxed)) {
        const float to = std::cos(up) * std::sin(node.now[0] * kPi / 180.0F) * 0.7F;
        float& pan = node.state[22];
        const float from = fresh_ ? to : pan;
        pan = to;
        for (std::size_t i = 0; i < frames; ++i) {
            const float part = static_cast<float>(i + 1) / static_cast<float>(frames);
            const float side = from + (to - from) * part;
            const float volume = (node.before[2] < 1.0F ? 1.0F : 1.0F / node.before[2]) * (1.0F - part) +
                (distance < 1.0F ? 1.0F : 1.0F / distance) * part;
            node.out[0][i] = in[0][i] * volume * std::min(1.0F, 1.0F - side);
            node.out[1][i] = in[1][i] * volume * std::min(1.0F, 1.0F + side);
        }
        return;
    }
    const float height = std::sin(up);
    const float echoFrames = (0.000067F - 0.000022F * height) * rate;
    const float k = kHeadSeconds * rate;
    const float pole = (1.0F - k) / (1.0F + k);
    const float dullCut = 1.0F - std::exp(-2.0F * kPi * std::min(4000.0F, rate * 0.45F) / rate);

    for (auto& side : node.out) side.fill(0.0F);
    for (std::size_t source = 0; source < 2; ++source) {
        const float turn = (node.now[0] + node.now[3] * (source == 0 ? -0.5F : 0.5F)) * kPi / 180.0F;
        const float right = std::cos(up) * std::sin(turn);
        const float front = std::cos(up) * std::cos(turn);
        // Behind you and far away both sound duller.
        const float dullness = std::clamp(std::max(-front * 0.6F, (distance - 1.0F) * 0.04F), 0.0F, 0.8F);
        // Per source: 0 dulling filter, 1 dullness, 2 level. Per ear from 3: delay, tilt, last in, last out.
        float* memory = node.state.data() + source * 11;
        Line& line = node.lines[source];
        std::array<float, 2> delayTo{};
        std::array<float, 2> tiltTo{};
        for (std::size_t ear = 0; ear < 2; ++ear) {
            const float toward = std::clamp(ear == 0 ? -right : right, -1.0F, 1.0F);
            const float angle = std::acos(toward);
            delayTo[ear] = kHeadSeconds * rate * (toward > 0.0F ? 1.0F - toward : 1.0F + angle - kPi * 0.5F);
            tiltTo[ear] = 1.05F + 0.95F * std::cos(angle * 1.2F);
        }
        if (fresh_) {
            memory[1] = dullness;
            memory[2] = level;
            for (std::size_t ear = 0; ear < 2; ++ear) {
                memory[3 + ear * 4] = delayTo[ear];
                memory[4 + ear * 4] = tiltTo[ear];
            }
        }
        const float dullFrom = memory[1];
        const float levelFrom = memory[2];
        const std::array<float, 2> delayFrom{memory[3], memory[7]};
        const std::array<float, 2> tiltFrom{memory[4], memory[8]};
        for (std::size_t i = 0; i < frames; ++i) {
            const float part = static_cast<float>(i + 1) / static_cast<float>(frames);
            const float sample = in[source][i];
            memory[0] += (sample - memory[0]) * dullCut;
            const float dull = dullFrom + (dullness - dullFrom) * part;
            line.push((sample + (memory[0] - sample) * dull) * (levelFrom + (level - levelFrom) * part));
            for (std::size_t ear = 0; ear < 2; ++ear) {
                const float time = delayFrom[ear] + (delayTo[ear] - delayFrom[ear]) * part;
                const float tilt = (tiltFrom[ear] + (tiltTo[ear] - tiltFrom[ear]) * part) * k;
                const float heard = (line.at(time) + line.at(time + echoFrames) * kEarEcho) / (1.0F + kEarEcho);
                float& lastIn = memory[5 + ear * 4];
                float& lastOut = memory[6 + ear * 4];
                const float value = ((1.0F + tilt) * heard + (1.0F - tilt) * lastIn) / (1.0F + k) - pole * lastOut;
                lastIn = heard;
                lastOut = value;
                node.out[ear][i] += value;
            }
        }
        memory[1] = dullness;
        memory[2] = level;
        for (std::size_t ear = 0; ear < 2; ++ear) {
            memory[3 + ear * 4] = delayTo[ear];
            memory[4 + ear * 4] = tiltTo[ear];
        }
    }
}

float SoundGraph::evaluate(const SoundFormula& formula, std::array<float, SoundFormula::kVariables>& variables) noexcept {
    // problem() has checked that the stack can neither run out nor overflow. One spare slot below it.
    std::array<float, SoundFormula::kStack + 1> stack{};
    std::size_t top = 0;
    for (const SoundStep& step : formula.steps) {
        float& x = stack[top];
        switch (static_cast<SoundOp>(step.op)) {
            case SoundOp::kNumber: stack[++top] = step.value; break;
            case SoundOp::kLoad: stack[++top] = variables[static_cast<std::size_t>(step.value)]; break;
            case SoundOp::kStore:
                variables[static_cast<std::size_t>(step.value)] = std::isfinite(x) ? std::clamp(x, -1.0e6F, 1.0e6F) : 0.0F;
                --top;
                break;
            case SoundOp::kAdd: --top; stack[top] += x; break;
            case SoundOp::kSubtract: --top; stack[top] -= x; break;
            case SoundOp::kMultiply: --top; stack[top] *= x; break;
            case SoundOp::kDivide: --top; stack[top] = x == 0.0F ? 0.0F : stack[top] / x; break;
            case SoundOp::kNegate: x = -x; break;
            case SoundOp::kSin: x = std::sin(x); break;
            case SoundOp::kCos: x = std::cos(x); break;
            case SoundOp::kTanh: x = std::tanh(x); break;
            case SoundOp::kExp: x = std::exp(x); break;
            case SoundOp::kLog: x = x > 0.0F ? std::log(x) : 0.0F; break;
            case SoundOp::kSqrt: x = x > 0.0F ? std::sqrt(x) : 0.0F; break;
            case SoundOp::kAbs: x = std::abs(x); break;
            case SoundOp::kFloor: x = std::floor(x); break;
            case SoundOp::kRound: x = std::round(x); break;
            case SoundOp::kMin: --top; stack[top] = std::min(stack[top], x); break;
            case SoundOp::kMax: --top; stack[top] = std::max(stack[top], x); break;
            case SoundOp::kPower: --top; stack[top] = std::pow(stack[top], x); break;
            case SoundOp::kModulo: --top; stack[top] = x == 0.0F ? 0.0F : stack[top] - x * std::floor(stack[top] / x); break;
            case SoundOp::kLess: --top; stack[top] = stack[top] < x ? 1.0F : 0.0F; break;
            case SoundOp::kGreater: --top; stack[top] = stack[top] > x ? 1.0F : 0.0F; break;
            case SoundOp::kChoose: top -= 2; stack[top] = stack[top] != 0.0F ? stack[top + 1] : x; break;
            case SoundOp::kRandom:
            default: stack[++top] = random(); break;
        }
    }
    return stack[top];
}

void SoundGraph::formula(Node& node, const Buffer& in, std::size_t frames) noexcept {
    std::array<float, SoundFormula::kVariables> variables{};
    variables[3] = static_cast<float>(sampleRate_);
    for (std::size_t side = 0; side < 2; ++side) {
        float* memory = node.state.data() + side * SoundFormula::kMemory;
        std::copy_n(memory, SoundFormula::kMemory, variables.begin() + SoundFormula::kFirstMemory);
        variables[2] = side == 0 ? -1.0F : 1.0F;
        for (std::size_t i = 0; i < frames; ++i) {
            variables[0] = in[side][i];
            variables[1] = in[1 - side][i];
            const float part = static_cast<float>(i + 1) / static_cast<float>(frames);
            for (std::size_t setting = 0; setting < SoundFormula::kSettings; ++setting) {
                variables[SoundFormula::kFirstSetting + setting] =
                    node.before[setting] + (node.now[setting] - node.before[setting]) * part;
            }
            node.out[side][i] = evaluate(node.spec.formula, variables);
        }
        std::copy_n(variables.begin() + SoundFormula::kFirstMemory, SoundFormula::kMemory, memory);
    }
}

void SoundGraph::drive(Node& node, const Buffer& in, std::size_t frames) noexcept {
    // shortcut: no oversampling, so heavy drive aliases a little; add it if listeners hear harshness.
    const float from = decibels(node.before[0]);
    const float to = decibels(node.now[0]);
    const auto shape = static_cast<SoundShape>(chosen(node.now[1]));
    // Full scale stays full scale. Clip and fold get there by themselves.
    const float level = shape == SoundShape::kClip || shape == SoundShape::kFold ? 1.0F : 1.0F / shaped(shape, to);
    // A lopsided shape leaves an offset behind; this takes it out again.
    const float settle = 1.0F - std::exp(-2.0F * kPi * 5.0F / static_cast<float>(sampleRate_));
    for (std::size_t side = 0; side < 2; ++side) {
        float& offset = node.state[side];
        for (std::size_t i = 0; i < frames; ++i) {
            const float part = static_cast<float>(i + 1) / static_cast<float>(frames);
            const float bias = node.before[2] + (node.now[2] - node.before[2]) * part;
            const float value = shaped(shape, in[side][i] * (from + (to - from) * part) + bias) * level;
            offset += (value - offset) * settle;
            node.out[side][i] = value - offset;
        }
    }
}

void SoundGraph::noise(Node& node, std::size_t frames) noexcept {
    const int colour = chosen(node.now[1]);
    for (std::size_t side = 0; side < 2; ++side) {
        float* memory = node.state.data() + side * 3;
        for (std::size_t i = 0; i < frames; ++i) {
            const float white = random() * 2.0F - 1.0F;
            float value = white;
            if (colour == 1) {
                // Paul Kellet's economy pink filter.
                memory[0] = 0.99765F * memory[0] + white * 0.0990460F;
                memory[1] = 0.96300F * memory[1] + white * 0.2965164F;
                memory[2] = 0.57000F * memory[2] + white * 1.0526913F;
                value = (memory[0] + memory[1] + memory[2] + white * 0.1848F) * 0.25F;
            } else if (colour == 2) {
                memory[0] = 0.996F * memory[0] + white * 0.05F;
                value = memory[0];
            }
            const float part = static_cast<float>(i + 1) / static_cast<float>(frames);
            node.out[side][i] = value * (node.before[0] + (node.now[0] - node.before[0]) * part);
        }
    }
}

void SoundGraph::gate(Node& node, const Buffer& in, std::size_t frames) noexcept {
    float peak = 0.0F;
    for (const auto& side : node.spec.b < 0 ? in : outputOf(node.spec.b)) {
        for (std::size_t i = 0; i < frames; ++i) peak = std::max(peak, std::abs(side[i]));
    }
    float& level = node.state[0];
    float& open = node.state[1];
    level += (peak - level) * easing(peak > level ? 0.5F : 20.0F, frames);
    const float wanted = 20.0F * std::log10(std::max(level, 1.0e-6F)) >= node.now[0] ? 1.0F : 0.0F;
    const float from = fresh_ ? wanted : open;
    open = from + (wanted - from) * easing(wanted > from ? node.now[2] : node.now[3], frames);
    const float shut = decibels(-node.now[1]);
    for (std::size_t side = 0; side < 2; ++side) {
        for (std::size_t i = 0; i < frames; ++i) {
            const float part = static_cast<float>(i + 1) / static_cast<float>(frames);
            node.out[side][i] = in[side][i] * (shut + (1.0F - shut) * (from + (open - from) * part));
        }
    }
}

// Three followers that part ways on a hit: how far apart they are says where in the hit we are, however loud it is.
void SoundGraph::punch(Node& node, const Buffer& in, std::size_t frames) noexcept {
    float peak = 0.0F;
    for (const auto& side : in) {
        for (std::size_t i = 0; i < frames; ++i) peak = std::max(peak, std::abs(side[i]));
    }
    float& quick = node.state[0];
    float& late = node.state[1];
    float& lasting = node.state[2];
    // Kept as distance from 1, so a cleared state means "as it was".
    float& gain = node.state[3];
    quick += (peak - quick) * easing(peak > quick ? 1.0F : 60.0F, frames);
    // Falls slower than the quick one, so that one drops below it and the start is over.
    late += (peak - late) * easing(peak > late ? 30.0F : 200.0F, frames);
    lasting += (peak - lasting) * easing(peak > lasting ? 1.0F : 600.0F, frames);
    const float start = quick > 1.0e-5F ? std::clamp(1.0F - late / quick, 0.0F, 1.0F) : 0.0F;
    const float rest = lasting > 1.0e-5F ? std::clamp(1.0F - quick / lasting, 0.0F, 1.0F) : 0.0F;
    const float from = gain;
    gain = decibels(node.now[0] * start + node.now[1] * rest) - 1.0F;
    for (std::size_t side = 0; side < 2; ++side) {
        for (std::size_t i = 0; i < frames; ++i) {
            const float part = static_cast<float>(i + 1) / static_cast<float>(frames);
            node.out[side][i] = in[side][i] * (1.0F + from + (gain - from) * part);
        }
    }
}

void SoundGraph::tone(Node& node, std::size_t frames) noexcept {
    const int shape = chosen(node.now[0]);
    for (std::size_t side = 0; side < 2; ++side) {
        const float hertz = node.now[1] + (side == 0 ? 0.0F : node.now[3]);
        const float advance = std::clamp(hertz / static_cast<float>(sampleRate_), 1.0e-6F, 0.45F);
        float& phase = node.state[side];
        for (std::size_t i = 0; i < frames; ++i) {
            phase += advance;
            phase -= std::floor(phase);
            float value = 0.0F;
            if (shape == 0) {
                value = std::sin(2.0F * kPi * phase);
            } else if (shape == 1) {
                value = phase < 0.5F ? 4.0F * phase - 1.0F : 3.0F - 4.0F * phase;
            } else if (shape == 2) {
                value = 2.0F * phase - 1.0F - corner(phase, advance);
            } else {
                const float half = phase < 0.5F ? phase + 0.5F : phase - 0.5F;
                value = (phase < 0.5F ? 1.0F : -1.0F) + corner(phase, advance) - corner(half, advance);
            }
            const float part = static_cast<float>(i + 1) / static_cast<float>(frames);
            node.out[side][i] = value * (node.before[2] + (node.now[2] - node.before[2]) * part);
        }
    }
}

/** Eight echoes that feed each other through a matrix which neither adds nor loses energy; only the fade and the damping do. */
void SoundGraph::ambience(Node& node, const Buffer& in, std::size_t frames) noexcept {
    const auto rate = static_cast<float>(sampleRate_);
    const float perMs = rate * 0.001F;
    // state: 0-7 damping, 8-9 low cut, 10 motion phase, 11 size
    float* dull = node.state.data();
    float& phase = node.state[10];
    float& size = node.state[11];
    const float sizeFrom = fresh_ ? node.now[0] : size;
    // Slow, or a moving size would chirp.
    size = sizeFrom + (node.now[0] - sizeFrom) * easing(150.0F, frames);
    const float phaseFrom = phase;
    phase += 0.7F * static_cast<float>(frames) / rate;
    phase -= std::floor(phase);
    const float damping = 1.0F - std::exp(-2.0F * kPi * std::min(node.now[3], rate * 0.45F) / rate);
    const float lowCut = 1.0F - std::exp(-2.0F * kPi * node.now[4] / rate);
    std::array<float, kTankLines> from{};
    std::array<float, kTankLines> to{};
    std::array<float, kTankLines> keep{};
    for (std::size_t line = 0; line < kTankLines; ++line) {
        const float turn = static_cast<float>(line) / static_cast<float>(kTankLines);
        const auto place = [&](float scale, float motion, float at) noexcept {
            return (kTankMs[line] * scale + kTankMotionMs * motion * (0.5F + 0.5F * std::sin(2.0F * kPi * (at + turn)))) * perMs;
        };
        from[line] = place(sizeFrom, node.before[5], phaseFrom);
        to[line] = place(size, node.now[5], phase);
        keep[line] = std::pow(10.0F, -3.0F * kTankMs[line] * size * 0.001F / node.now[1]);
    }
    for (std::size_t i = 0; i < frames; ++i) {
        const float part = static_cast<float>(i + 1) / static_cast<float>(frames);
        const float wait = (node.before[2] + (node.now[2] - node.before[2]) * part) * perMs;
        std::array<float, 2> fed{};
        for (std::size_t side = 0; side < 2; ++side) {
            node.lines[side].push(in[side][i]);
            fed[side] = node.lines[side].at(wait);
            for (std::size_t smear = 0; smear < 2; ++smear) {
                const std::size_t index = side + smear * 2;
                Line& line = node.tank[kTankLines + index];
                const float late = line.at(kSmearMs[index] * perMs - 1.0F);
                const float now = fed[side] - 0.6F * late;
                line.push(now);
                fed[side] = late + 0.6F * now;
            }
        }
        std::array<float, kTankLines> echo{};
        for (std::size_t line = 0; line < kTankLines; ++line) {
            const float heard = node.tank[line].at(from[line] + (to[line] - from[line]) * part - 1.0F);
            dull[line] += (heard - dull[line]) * damping;
            echo[line] = dull[line] * keep[line];
        }
        std::array<float, 2> wet{echo[0] - echo[2] + echo[4] - echo[6], echo[1] - echo[3] + echo[5] - echo[7]};
        for (std::size_t span = 1; span < kTankLines; span *= 2) {
            for (std::size_t line = 0; line < kTankLines; ++line) {
                if ((line & span) != 0) continue;
                const float a = echo[line];
                const float b = echo[line + span];
                echo[line] = a + b;
                echo[line + span] = a - b;
            }
        }
        for (std::size_t line = 0; line < kTankLines; ++line) {
            node.tank[line].push(fed[line & 1U] * 0.5F + echo[line] * 0.35355339F);
        }
        for (std::size_t side = 0; side < 2; ++side) {
            float& low = node.state[8 + side];
            low += (wet[side] - low) * lowCut;
            wet[side] = (wet[side] - low) * 0.7F;
        }
        const float middle = (wet[0] + wet[1]) * 0.5F;
        const float width = node.before[6] + (node.now[6] - node.before[6]) * part;
        node.out[0][i] = middle + (wet[0] - middle) * width;
        node.out[1][i] = middle + (wet[1] - middle) * width;
    }
}

void SoundGraph::chorus(Node& node, const Buffer& in, std::size_t frames) noexcept {
    const float perMs = static_cast<float>(sampleRate_) * 0.001F;
    const auto voices = static_cast<std::size_t>(chosen(node.now[0]));
    const float level = 1.0F / std::sqrt(static_cast<float>(voices));
    float& phase = node.state[0];
    const float phaseFrom = phase;
    phase += node.now[1] * static_cast<float>(frames) / static_cast<float>(sampleRate_);
    phase -= std::floor(phase);
    for (std::size_t side = 0; side < 2; ++side) {
        for (std::size_t i = 0; i < frames; ++i) node.out[side][i] = 0.0F;
        const auto place = [&](const std::array<float, SoundNode::kParams>& set, float at, std::size_t voice) noexcept {
            // The right side's voices sit between the left's; a whole step further they would be the same ones again.
            const float turn = at + (static_cast<float>(voice) + (side == 0 ? 0.0F : 0.5F * set[4])) / static_cast<float>(voices);
            return (set[3] + set[2] * (0.5F + 0.5F * std::sin(2.0F * kPi * turn))) * perMs;
        };
        std::array<float, 6> from{};
        std::array<float, 6> to{};
        for (std::size_t voice = 0; voice < voices; ++voice) {
            from[voice] = place(node.before, phaseFrom, voice);
            to[voice] = place(node.now, phase, voice);
        }
        for (std::size_t i = 0; i < frames; ++i) {
            const float part = static_cast<float>(i + 1) / static_cast<float>(frames);
            node.lines[side].push(in[side][i]);
            for (std::size_t voice = 0; voice < voices; ++voice) {
                node.out[side][i] += node.lines[side].at(from[voice] + (to[voice] - from[voice]) * part) * level;
            }
        }
    }
}

void SoundGraph::stutter(Node& node, const Buffer& in, std::size_t frames) noexcept {
    const auto rate = static_cast<float>(sampleRate_);
    const bool repeating = node.now[0] >= 0.5F;
    const bool backwards = node.now[2] >= 0.5F;
    const float length = std::max(node.now[1] * 0.001F * rate, 8.0F);
    const float soft = std::min(0.003F * rate, length * 0.25F);
    float& at = node.state[0];
    float& wet = node.state[1];
    if (repeating && wet == 0.0F) at = 0.0F;
    for (std::size_t i = 0; i < frames; ++i) {
        wet = repeating ? std::min(1.0F, wet + 1.0F / soft) : std::max(0.0F, wet - 1.0F / soft);
        if (at >= length) at = 0.0F;
        const float edge = std::clamp(std::min(at, length - at) / soft, 0.0F, 1.0F);
        for (std::size_t side = 0; side < 2; ++side) {
            // While it repeats nothing new is remembered, so the moment stays.
            if (!repeating) node.lines[side].push(in[side][i]);
            const float heard = wet == 0.0F ? 0.0F : node.lines[side].at(backwards ? at : length - 1.0F - at) * edge;
            node.out[side][i] = in[side][i] + (heard - in[side][i]) * wet;
        }
        at += 1.0F;
    }
}

SoundModule::~SoundModule() {
    delete pending_.load(std::memory_order_acquire);
    freeRetired();
}

void SoundModule::freeRetired() noexcept {
    SoundGraph* graph = retired_.exchange(nullptr, std::memory_order_acquire);
    while (graph != nullptr) {
        SoundGraph* next = graph->nextRetired;
        delete graph;
        graph = next;
    }
}

std::unique_ptr<SoundGraph> SoundModule::build() {
    auto graph = std::make_unique<SoundGraph>(program_, sampleRate_);
    graph->setBlend(blend_[0], blend_[1]);
    graph->setSpeaker(speaker_);
    latest_ = graph.get();
    return graph;
}

void SoundModule::setBlend(float leaving, float arriving) {
    if (!std::isfinite(leaving) || !std::isfinite(arriving)) return;
    std::lock_guard<std::mutex> lock(control_);
    blend_ = {std::clamp(leaving, 0.0F, 1.0F), std::clamp(arriving, 0.0F, 1.0F)};
    if (latest_ != nullptr) latest_->setBlend(blend_[0], blend_[1]);
}

void SoundModule::setSpeaker(bool speaker) {
    std::lock_guard<std::mutex> lock(control_);
    speaker_ = speaker;
    if (latest_ != nullptr) latest_->setSpeaker(speaker);
}

bool SoundModule::set(SoundProgram program) {
    if (program.problem() != nullptr) return false;
    std::lock_guard<std::mutex> lock(control_);
    program_ = std::move(program);
    // Before the stream opens there is no sample rate yet; configure() builds it then.
    if (sampleRate_ <= 0.0) return true;
    delete pending_.exchange(build().release(), std::memory_order_acq_rel);
    // shortcut: a replaced module keeps its memory until the next change; free it on a timer if that ever matters.
    freeRetired();
    return true;
}

void SoundModule::setKnob(std::size_t index, float value) {
    std::lock_guard<std::mutex> lock(control_);
    if (index >= program_.knobs.size() || !std::isfinite(value)) return;
    program_.knobs[index] = value;
    // Only set() and configure() free the newest graph, and both hold the lock.
    if (latest_ != nullptr) latest_->setKnob(index, value);
}

void SoundModule::configure(double sampleRate) {
    std::lock_guard<std::mutex> lock(control_);
    sampleRate_ = sampleRate;
    delete pending_.exchange(nullptr, std::memory_order_acq_rel);
    freeRetired();
    current_ = build();
    overloaded_.store(false, std::memory_order_relaxed);
    target_ = current_->empty() ? 0.0F : 1.0F;
    wet_ = target_;
    load_ = 0.0F;
    songPower_ = 0.0F;
    songHeld_ = 0.0F;
    modulePower_ = 0.0F;
    held_ = 1.0F;
}

void SoundModule::clear() noexcept {
    if (current_ && !current_->empty()) current_->clear();
}

bool SoundModule::beginBlock() noexcept {
    if (wet_ == 0.0F && pending_.load(std::memory_order_acquire) != nullptr) {
        SoundGraph* next = pending_.exchange(nullptr, std::memory_order_acq_rel);
        if (next != nullptr) {
            SoundGraph* old = current_.release();
            current_.reset(next);
            if (old != nullptr) {
                old->nextRetired = retired_.load(std::memory_order_relaxed);
                while (!retired_.compare_exchange_weak(
                    old->nextRetired, old, std::memory_order_release, std::memory_order_relaxed)) {
                }
            }
            overloaded_.store(false, std::memory_order_relaxed);
            load_ = 0.0F;
            songPower_ = 0.0F;
            songHeld_ = 0.0F;
            modulePower_ = 0.0F;
            held_ = 1.0F;
        }
    }
    const bool on = current_ && !current_->empty() && !overloaded() &&
        pending_.load(std::memory_order_acquire) == nullptr;
    target_ = on ? 1.0F : 0.0F;
    return on || wet_ > 0.0F;
}

/** Keeps a module within twice the song's loudness, so no module can surprise anyone's ears. */
void SoundModule::hold(const SoundGraph::Buffer& in, const SoundGraph::Buffer& out, std::size_t frames) noexcept {
    float song = 0.0F;
    float module = 0.0F;
    for (std::size_t side = 0; side < 2; ++side) {
        for (std::size_t i = 0; i < frames; ++i) {
            song += in[side][i] * in[side][i];
            module += out[side][i] * out[side][i];
        }
    }
    const float count = static_cast<float>(frames * 2);
    const float length = static_cast<float>(frames) / static_cast<float>(sampleRate_);
    song /= count;
    module /= count;
    songPower_ += (song - songPower_) * std::min(1.0F, length / 0.05F);
    // Falls slowly, so echoes may ring on after the song stops.
    songHeld_ = std::max(songPower_, songHeld_ - songHeld_ * std::min(1.0F, length / 3.0F));
    modulePower_ += (module - modulePower_) * std::min(1.0F, length / 0.05F);
    const float allowed = std::max(songHeld_ * 4.0F, 0.01F);
    const float wanted = modulePower_ > allowed ? std::sqrt(allowed / modulePower_) : 1.0F;
    held_ += (wanted - held_) * std::min(1.0F, length / (wanted < held_ ? 0.01F : 0.3F));
}

void SoundModule::process(float* samples, std::int32_t frameCount, std::int32_t channelCount) noexcept {
    if (!current_ || current_->empty() || frameCount <= 0) return;
    const double started = threadSeconds();
    const float ramp = 1000.0F / (kFadeMs * static_cast<float>(sampleRate_));
    const auto channels = static_cast<std::size_t>(channelCount);
    const auto total = static_cast<std::size_t>(frameCount);
    SoundGraph::Buffer& in = current_->input();
    for (std::size_t at = 0; at < total; at += SoundGraph::kChunk) {
        const std::size_t frames = std::min(SoundGraph::kChunk, total - at);
        float* chunk = samples + at * channels;
        for (std::size_t i = 0; i < frames; ++i) {
            in[0][i] = railed(chunk[i * channels]);
            in[1][i] = railed(chunk[i * channels + channels - 1]);
        }
        const SoundGraph::Buffer& out = current_->run(frames);
        const float heldBefore = held_;
        hold(in, out, frames);
        for (std::size_t i = 0; i < frames; ++i) {
            wet_ = wet_ < target_ ? std::min(target_, wet_ + ramp) : std::max(target_, wet_ - ramp);
            const float gain = heldBefore + (held_ - heldBefore) * static_cast<float>(i + 1) / static_cast<float>(frames);
            const float left = in[0][i] + (out[0][i] * gain - in[0][i]) * wet_;
            const float right = in[1][i] + (out[1][i] * gain - in[1][i]) * wet_;
            if (channels == 1) {
                chunk[i] = (left + right) * 0.5F;
            } else {
                chunk[i * 2] = left;
                chunk[i * 2 + 1] = right;
            }
        }
    }
    // More than half of real time, averaged over a second, would soon stutter.
    const double length = static_cast<double>(total) / sampleRate_;
    const auto used = static_cast<float>((threadSeconds() - started) / length);
    load_ += (used - load_) * static_cast<float>(std::min(1.0, length));
    if (load_ > 0.5F) overloaded_.store(true, std::memory_order_relaxed);
}

}  // namespace lastwave::audio

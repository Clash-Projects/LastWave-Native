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

#include <array>
#include <atomic>
#include <cstddef>
#include <cstdint>
#include <memory>
#include <mutex>
#include <vector>

#include "Reverb.h"

namespace lastwave::audio {

/** The blocks a sound module is wired from. The numbers are part of the program format: only add at the end. */
enum class SoundBlock : std::int32_t {
    kMix = 0,         // level of a, level of b
    kGain = 1,        // level
    kFilter = 2,      // shape (SoundFilter), Hz, q, dB
    kDrive = 3,       // dB, shape (SoundShape), bias
    kCrush = 4,       // bits, Hz
    kDelay = 5,       // ms, feedback, damping Hz, cross, how many ms later on the right; a moving time makes chorus, flanger and wobble
    kPhaser = 6,      // Hz, feedback
    kPan = 7,         // -1 left .. 1 right
    kMidSide = 8,     // level of the centre, level of the sides
    kCompressor = 9,  // threshold dB, ratio, attack ms, release ms, makeup dB, knee dB; listens to b when wired
    kReverb = 10,     // type (Reverb), amount
    kPitch = 11,      // semitones
    kNoise = 12,      // level, colour (white, pink, brown)
    kCrackle = 13,    // level, clicks per second
    kSpace = 14,      // degrees around you (90 is right), degrees up, distance, degrees between left and right; headphones only
    kFormula = 15,    // the maker's own maths; its six settings are the formula's a..f
    kGate = 16,       // threshold dB, how far down in dB, attack ms, release ms; listens to b when wired
    kPunch = 17,      // dB on the start of a hit, dB on what follows it
    kTone = 18,       // shape (sine, triangle, saw, square), Hz, level, Hz more on the right
    kAmbience = 19,   // size, seconds to fade, ms before it starts, damping Hz, low cut Hz, motion, width; only the reverb
    kChorus = 20,     // voices, Hz, depth ms, ms behind, how different the sides are; only the voices
    kStutter = 21,    // 1 repeats the last moment, ms of it, 1 plays it backwards
    kCount = 22,
};

enum class SoundFilter : std::int32_t { kLowPass, kHighPass, kBandPass, kNotch, kPeak, kLowShelf, kHighShelf };

enum class SoundShape : std::int32_t { kSoft, kTube, kTape, kClip, kFold };

/** What moves a setting. Every mover but kMath and kFormula gives 0..1. Same rule for the numbers. */
enum class SoundMover : std::int32_t {
    kKnob = 0,   // number of the knob
    kWave = 1,   // shape (sine, triangle, saw, square), Hz, phase 0..1
    kDrift = 2,  // Hz
    kLevel = 3,  // attack ms, release ms, gain; how loud its source block is
    kBeat = 4,   // release ms; jumps to 1 on a hit in its source block
    kMath = 5,   // x, y, z: x * y + z
    kBlend = 6,  // 0: how far this song has faded out; 1: how far it still has to come in. Both are 0 between blends.
    kMap = 7,    // x, 1 for a line between the points instead of steps; x in 0..1 looks up the mover's own points
    kFormula = 8,  // a..f; runs once per chunk, "in" is how loud its source block is, "rate" is chunks per second
    kCount = 9,
};

/** One step of a formula, on a small stack. Same rule for the numbers. */
enum class SoundOp : std::int32_t {
    kNumber, kLoad, kStore, kAdd, kSubtract, kMultiply, kDivide, kNegate,
    kSin, kCos, kTanh, kExp, kLog, kSqrt, kAbs, kFloor, kRound,
    kMin, kMax, kPower, kModulo, kLess, kGreater, kChoose, kRandom,
    kCount,
};

struct SoundStep final {
    std::int32_t op{0};
    /** The number itself, or which variable to load or store. */
    float value{0.0F};
};

/**
 * In a block a formula runs once per sample for each side and must leave one number, the
 * new sample. It can reach these variables and nothing else.
 */
struct SoundFormula final {
    static constexpr std::size_t kMaxSteps = 256;
    static constexpr std::size_t kStack = 16;
    static constexpr std::size_t kSettings = 6;
    /** Remembered from one sample to the next, one set per side. The only ones that can be stored. */
    static constexpr std::size_t kMemory = 16;
    // in, the other side's in, side (-1 left, 1 right), sample rate, settings, memory
    static constexpr std::size_t kFirstSetting = 4;
    static constexpr std::size_t kFirstMemory = kFirstSetting + kSettings;
    static constexpr std::size_t kVariables = kFirstMemory + kMemory;

    std::vector<SoundStep> steps;

    [[nodiscard]] const char* problem() const noexcept;
    [[nodiscard]] int cost() const noexcept;
};

/** A setting: base + depth * mover. */
struct SoundParam final {
    float base{0.0F};
    std::int32_t mover{-1};
    float depth{0.0F};
};

struct SoundNode final {
    static constexpr std::size_t kParams = 8;
    /** Every block has it: 0 passes a through, 1 is only the block. */
    static constexpr std::size_t kMixParam = 7;

    std::int32_t block{0};
    /** The blocks it listens to, always earlier ones; 0 is the song, and -1 is nothing. */
    std::int32_t a{0};
    std::int32_t b{-1};
    std::array<SoundParam, kParams> params{};
    /** Only for kFormula. */
    SoundFormula formula;
};

struct SoundMove final {
    static constexpr std::size_t kParams = SoundFormula::kSettings;
    static constexpr std::size_t kMaxPoints = 64;

    std::int32_t mover{0};
    std::int32_t source{0};
    /** May only follow earlier movers. */
    std::array<SoundParam, kParams> params{};
    /** Only for kFormula. */
    SoundFormula formula;
    /** Only for kMap, each 0..1. */
    std::vector<float> points;
};

/** A module as the engine plays it. Block n is nodes[n - 1]; the last one is what is heard. */
struct SoundProgram final {
    static constexpr std::size_t kMaxNodes = 96;
    static constexpr std::size_t kMaxMovers = 160;
    static constexpr std::size_t kMaxKnobs = 48;
    static constexpr int kMaxCost = 160;
    static constexpr double kMaxDelaySeconds = 10.0;

    std::vector<SoundNode> nodes;
    std::vector<SoundMove> movers;
    std::vector<float> knobs;

    /** Reads the flat form that crosses JNI. Returns why it cannot be played, or null once it is in [out]. */
    static const char* decode(const float* data, std::size_t size, SoundProgram& out);
    /** Why it cannot be played, or null. */
    [[nodiscard]] const char* problem() const noexcept;
    [[nodiscard]] int cost() const noexcept;
};

/** One playing copy of a program at one sample rate. The constructor allocates; nothing else does. */
class SoundGraph final {
public:
    static constexpr std::size_t kChunk = 32;
    using Buffer = std::array<std::array<float, kChunk>, 2>;

    SoundGraph(const SoundProgram& program, double sampleRate);

    [[nodiscard]] bool empty() const noexcept { return nodes_.empty(); }
    /** Any thread. */
    void setKnob(std::size_t index, float value) noexcept;
    void setBlend(float leaving, float arriving) noexcept;
    /** Any thread. On the phone's own speaker kSpace only pans: its tricks need one sound per ear. */
    void setSpeaker(bool speaker) noexcept { speaker_.store(speaker, std::memory_order_relaxed); }
    void clear() noexcept;
    [[nodiscard]] Buffer& input() noexcept { return input_; }
    /** Plays [frames] (at most kChunk) of input() and returns the result. */
    const Buffer& run(std::size_t frames) noexcept;

    SoundGraph* nextRetired{nullptr};

private:
    struct Line final {
        std::vector<float> data;
        std::size_t mask{0};
        std::size_t next{0};

        void allocate(double frames);
        void push(float value) noexcept;
        /** The sample pushed [frames] before the newest one. */
        [[nodiscard]] float at(float frames) const noexcept;
    };

    struct Node final {
        SoundNode spec;
        std::array<float, SoundNode::kParams> now{};
        std::array<float, SoundNode::kParams> before{};
        std::array<float, 32> state{};
        std::array<Line, 2> lines{};
        std::unique_ptr<Reverb> reverb;
        /** kAmbience: its eight lines, then two smearing filters per side. */
        std::vector<Line> tank;
        Buffer out{};
    };

    struct Mover final {
        SoundMove spec;
        float value{0.0F};
        double phase{0.0};
        std::array<float, SoundFormula::kMemory> state{};
    };

    [[nodiscard]] float read(const SoundParam& param) const noexcept;
    [[nodiscard]] const Buffer& outputOf(std::int32_t index) const noexcept;
    [[nodiscard]] float easing(float milliseconds, std::size_t frames) const noexcept;
    float random() noexcept;
    void move(Mover& mover, std::size_t frames) noexcept;
    void play(Node& node, std::size_t frames) noexcept;
    void filter(Node& node, const Buffer& in, std::size_t frames) noexcept;
    void crush(Node& node, const Buffer& in, std::size_t frames) noexcept;
    void delay(Node& node, const Buffer& in, std::size_t frames) noexcept;
    void phaser(Node& node, const Buffer& in, std::size_t frames) noexcept;
    void compressor(Node& node, const Buffer& in, std::size_t frames) noexcept;
    void pitch(Node& node, const Buffer& in, std::size_t frames) noexcept;
    void space(Node& node, const Buffer& in, std::size_t frames) noexcept;
    void formula(Node& node, const Buffer& in, std::size_t frames) noexcept;
    void drive(Node& node, const Buffer& in, std::size_t frames) noexcept;
    void noise(Node& node, std::size_t frames) noexcept;
    void gate(Node& node, const Buffer& in, std::size_t frames) noexcept;
    void punch(Node& node, const Buffer& in, std::size_t frames) noexcept;
    void tone(Node& node, std::size_t frames) noexcept;
    void ambience(Node& node, const Buffer& in, std::size_t frames) noexcept;
    void chorus(Node& node, const Buffer& in, std::size_t frames) noexcept;
    void stutter(Node& node, const Buffer& in, std::size_t frames) noexcept;
    float evaluate(const SoundFormula& formula, std::array<float, SoundFormula::kVariables>& variables) noexcept;

    double sampleRate_;
    std::vector<Node> nodes_;
    std::vector<Mover> movers_;
    std::array<std::atomic<float>, SoundProgram::kMaxKnobs> knobs_{};
    std::array<std::atomic<float>, 2> blend_{};
    std::atomic<bool> speaker_{false};
    Buffer input_{};
    std::uint32_t seed_{0x9E3779B9U};
    bool fresh_{true};
};

/**
 * The module slot of one DSP chain. set() and setKnob() may be called from any
 * thread and never make the audio thread wait; configure() must not run while
 * audio is processed, like the rest of the chain. Changes fade out and in
 * through the untouched song, so nothing clicks.
 */
class SoundModule final {
public:
    ~SoundModule();

    /** An empty program switches the module off. False when the program cannot be played: nothing changes then. */
    bool set(SoundProgram program);
    void setKnob(std::size_t index, float value);
    /** Where this chain's song is in a crossfade, see SoundMover::kBlend. */
    void setBlend(float leaving, float arriving);
    void setSpeaker(bool speaker);
    void configure(double sampleRate);
    void clear() noexcept;

    /** Picks up changes. Returns whether process() has work to do. */
    bool beginBlock() noexcept;
    [[nodiscard]] bool isOn() const noexcept { return target_ > 0.0F; }
    void process(float* interleaved, std::int32_t frameCount, std::int32_t channelCount) noexcept;
    /** The phone could not keep up, so the module switched itself off until the next set(). */
    [[nodiscard]] bool overloaded() const noexcept { return overloaded_.load(std::memory_order_relaxed); }

private:
    void freeRetired() noexcept;
    void hold(const SoundGraph::Buffer& in, const SoundGraph::Buffer& out, std::size_t frames) noexcept;

    std::mutex control_;
    SoundProgram program_;
    double sampleRate_{0.0};
    SoundGraph* latest_{nullptr};
    std::array<float, 2> blend_{};
    bool speaker_{false};

    /** The newest graph, told what the host said before it existed. Needs the lock. */
    std::unique_ptr<SoundGraph> build();

    std::atomic<SoundGraph*> pending_{nullptr};
    std::atomic<SoundGraph*> retired_{nullptr};
    std::atomic<bool> overloaded_{false};

    std::unique_ptr<SoundGraph> current_;
    float target_{0.0F};
    float wet_{0.0F};
    float load_{0.0F};
    float songPower_{0.0F};
    float songHeld_{0.0F};
    float modulePower_{0.0F};
    float held_{1.0F};
};

}  // namespace lastwave::audio

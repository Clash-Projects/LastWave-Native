// Run by CI: g++ with SoundGraph.cpp, DspProcessor.cpp and ParametricEq.cpp, no Android needed.
#include <algorithm>
#include <cmath>
#include <cstdio>
#include <cstdlib>
#include <ctime>
#include <fstream>
#include <string>
#include <functional>
#include <limits>
#include <vector>

#include "DspProcessor.h"
#include "SoundGraph.h"

using namespace lastwave::audio;

namespace {

constexpr int kRate = 48000;
constexpr std::size_t kSecond = kRate;

int failures = 0;

/** Goes on after a failure, so one run tells everything. */
void check(bool ok, const char* what) {
    if (ok) return;
    std::fprintf(stderr, "FAILED: %s\n", what);
    if (++failures == 40) std::exit(1);
}

using Side = std::vector<float>;
struct Sound final {
    Side left;
    Side right;
};

Side sine(double hz, std::size_t frames, double level = 0.25) {
    Side side(frames);
    for (std::size_t i = 0; i < frames; ++i) {
        side[i] = static_cast<float>(level * std::sin(2.0 * 3.14159265358979 * hz * static_cast<double>(i) / kRate));
    }
    return side;
}

double rms(const Side& side, std::size_t from, std::size_t to) {
    double sum = 0.0;
    for (std::size_t i = from; i < to; ++i) sum += static_cast<double>(side[i]) * side[i];
    return std::sqrt(sum / static_cast<double>(to - from));
}

SoundNode node(SoundBlock block, std::vector<SoundParam> params, int a = 0, int b = -1) {
    SoundNode made;
    made.block = static_cast<int>(block);
    made.a = a;
    made.b = b;
    std::copy(params.begin(), params.end(), made.params.begin());
    made.params[SoundNode::kMixParam].base = 1.0F;
    return made;
}

SoundMove mover(SoundMover kind, std::vector<SoundParam> params, int source = 0) {
    SoundMove made;
    made.mover = static_cast<int>(kind);
    made.source = source;
    std::copy(params.begin(), params.end(), made.params.begin());
    return made;
}

/** [blend] 1 lets the song leave over its length, 2 lets it arrive. */
Sound play(SoundGraph& graph, const Sound& song, int blend = 0) {
    Sound out{Side(song.left.size()), Side(song.left.size())};
    for (std::size_t at = 0; at < song.left.size(); at += SoundGraph::kChunk) {
        const std::size_t frames = std::min(SoundGraph::kChunk, song.left.size() - at);
        const float along = static_cast<float>(at) / static_cast<float>(song.left.size());
        if (blend != 0) graph.setBlend(blend == 1 ? along : 0.0F, blend == 2 ? 1.0F - along : 0.0F);
        for (std::size_t i = 0; i < frames; ++i) {
            graph.input()[0][i] = song.left[at + i];
            graph.input()[1][i] = song.right[at + i];
        }
        const auto& result = graph.run(frames);
        for (std::size_t i = 0; i < frames; ++i) {
            out.left[at + i] = result[0][i];
            out.right[at + i] = result[1][i];
        }
    }
    return out;
}

Sound play(const SoundProgram& program, const Side& left, const Side& right) {
    check(program.problem() == nullptr, "the test's own program is playable");
    SoundGraph graph(program, kRate);
    return play(graph, {left, right});
}

float biggestStep(const std::vector<float>& interleaved) {
    float most = 0.0F;
    for (std::size_t i = 2; i < interleaved.size(); ++i) most = std::max(most, std::abs(interleaved[i] - interleaved[i - 2]));
    return most;
}

void blocks() {
    const Side low = sine(100.0, kSecond);
    const Side high = sine(5000.0, kSecond);
    Side both(kSecond);
    for (std::size_t i = 0; i < kSecond; ++i) both[i] = low[i] + high[i];
    const std::size_t half = kSecond / 2;

    // Lows, and "everything minus the lows", put together again are the song.
    SoundProgram split;
    split.nodes = {
        node(SoundBlock::kFilter, {{0.0F}, {500.0F}, {0.7F}}),
        node(SoundBlock::kMix, {{1.0F}, {-1.0F}}, 0, 1),
        node(SoundBlock::kMix, {{1.0F}, {1.0F}}, 1, 2),
    };
    const Sound joined = play(split, both, high);
    for (std::size_t i = 0; i < kSecond; ++i) {
        check(std::abs(joined.left[i] - both[i]) < 1.0e-5F && std::abs(joined.right[i] - high[i]) < 1.0e-5F, "split bands add up");
    }

    SoundProgram filter;
    filter.nodes = {node(SoundBlock::kFilter, {{0.0F}, {500.0F}, {0.7F}})};
    const Sound dull = play(filter, low, high);
    check(rms(dull.left, half, kSecond) > 0.95 * rms(low, half, kSecond), "low-pass keeps the lows");
    check(rms(dull.right, half, kSecond) < 0.05 * rms(high, half, kSecond), "low-pass drops the highs");
    filter.nodes = {node(SoundBlock::kFilter, {{4.0F}, {100.0F}, {1.0F}, {6.0F}})};
    check(std::abs(rms(play(filter, low, low).left, half, kSecond) / rms(low, half, kSecond) - 1.995) < 0.03, "a 6 dB peak is 6 dB");
    filter.nodes = {node(SoundBlock::kFilter, {{5.0F}, {2000.0F}, {0.7F}, {-12.0F}})};
    check(std::abs(rms(play(filter, low, low).left, half, kSecond) / rms(low, half, kSecond) - 0.251) < 0.01, "a low shelf cuts the lows");

    Side click(kSecond, 0.0F);
    click[0] = 0.5F;
    SoundProgram echo;
    echo.nodes = {node(SoundBlock::kDelay, {{100.0F}, {0.5F}, {20000.0F}, {1.0F}})};
    const Sound echoed = play(echo, click, Side(kSecond, 0.0F));
    check(std::abs(echoed.left[4800] - 0.5F) < 1.0e-3F, "the echo comes after its time");
    check(rms(echoed.right, 9500, 9700) > 10.0 * rms(echoed.left, 9500, 9700), "and crosses to the other side");

    SoundProgram centre;
    centre.nodes = {node(SoundBlock::kMidSide, {{0.0F}, {1.0F}})};
    check(rms(play(centre, low, low).left, 0, kSecond) < 1.0e-6, "the centre can be taken out");

    SoundProgram up;
    up.nodes = {node(SoundBlock::kPitch, {{12.0F}})};
    const Sound octave = play(up, sine(441.0, kSecond), sine(441.0, kSecond));
    int crossings = 0;
    for (std::size_t i = half + 1; i < kSecond; ++i) crossings += octave.left[i - 1] < 0.0F && octave.left[i] >= 0.0F;
    check(std::abs(crossings - 441) < 25, "an octave up is twice as high");

    SoundProgram squash;
    squash.nodes = {node(SoundBlock::kCompressor, {{-24.0F}, {4.0F}, {5.0F}, {200.0F}, {0.0F}})};
    const double loud = rms(play(squash, sine(1000.0, kSecond, 0.8), low).left, half, kSecond) / rms(sine(1000.0, kSecond, 0.8), half, kSecond);
    const double quiet = rms(play(squash, sine(1000.0, kSecond, 0.02), sine(1000.0, kSecond, 0.02)).left, half, kSecond) /
        rms(sine(1000.0, kSecond, 0.02), half, kSecond);
    check(loud < 0.3 && quiet > 0.99, "the compressor only turns down what is loud");
}

SoundNode formula(std::vector<SoundStep> steps, std::vector<SoundParam> settings = {}) {
    SoundNode made = node(SoundBlock::kFormula, settings);
    made.formula.steps = std::move(steps);
    return made;
}

SoundStep step(SoundOp op, float value = 0.0F) { return {static_cast<int>(op), value}; }

/** memory = memory + (in - memory) * a; memory: a low-pass, as a maker would write it. */
std::vector<SoundStep> ownLowPass() {
    return {step(SoundOp::kLoad, 10), step(SoundOp::kLoad, 0), step(SoundOp::kLoad, 10), step(SoundOp::kSubtract),
        step(SoundOp::kLoad, 4), step(SoundOp::kMultiply), step(SoundOp::kAdd), step(SoundOp::kStore, 10), step(SoundOp::kLoad, 10)};
}

void spaceAndFormula() {
    Side click(4800, 0.0F);
    click[0] = 0.5F;
    const auto firstHeard = [](const Side& side) {
        return std::find_if(side.begin(), side.end(), [](float sample) { return std::abs(sample) > 0.01F; }) - side.begin();
    };
    const Side tone = sine(4000.0, kSecond);
    const auto placed = [](float around, float up, float distance, const Side& song) {
        SoundProgram program;
        program.nodes = {node(SoundBlock::kSpace, {{around}, {up}, {distance}, {0.0F}})};
        return play(program, song, song);
    };
    const Sound rightClick = placed(90.0F, 0.0F, 1.0F, click);
    const auto late = firstHeard(rightClick.left) - firstHeard(rightClick.right);
    check(late > 24 && late < 40, "from the right, the left ear hears it about 0.65 ms later");
    const Sound right = placed(90.0F, 0.0F, 1.0F, tone);
    check(rms(right.right, 0, kSecond) > 3.0 * rms(right.left, 0, kSecond), "and duller");
    const Sound left = placed(-90.0F, 0.0F, 1.0F, tone);
    check(std::abs(rms(left.left, 0, kSecond) - rms(right.right, 0, kSecond)) < 1.0e-4, "left mirrors right");
    const Sound front = placed(0.0F, 0.0F, 1.0F, tone);
    check(std::abs(rms(front.left, 0, kSecond) - rms(front.right, 0, kSecond)) < 1.0e-5, "in front is even");
    check(rms(placed(180.0F, 0.0F, 1.0F, tone).left, 0, kSecond) < 0.9 * rms(front.left, 0, kSecond), "behind is duller");
    check(rms(placed(0.0F, 0.0F, 4.0F, tone).left, 0, kSecond) < 0.3 * rms(front.left, 0, kSecond), "far is quieter");
    const Side bright = sine(9000.0, kSecond);
    check(std::abs(rms(placed(0.0F, 90.0F, 1.0F, bright).left, 0, kSecond) / rms(placed(0.0F, -45.0F, 1.0F, bright).left, 0, kSecond) - 1.0) > 0.1,
        "height changes the highs");

    SoundProgram beside;
    beside.nodes = {node(SoundBlock::kSpace, {{90.0F}, {0.0F}, {1.0F}, {60.0F}})};
    SoundGraph speaker(beside, kRate);
    speaker.setSpeaker(true);
    const Sound panned = play(speaker, {tone, tone});
    check(std::abs(rms(panned.right, 0, kSecond) / rms(tone, 0, kSecond) - 1.0) < 1.0e-4 && std::abs(rms(panned.left, 0, kSecond) / rms(tone, 0, kSecond) - 0.3) < 0.01, "a speaker only gets the pan");

    // 8D: once around per second without a step where the circle closes.
    SoundProgram circle;
    circle.movers = {mover(SoundMover::kWave, {{2.0F}, {1.0F}})};
    circle.nodes = {node(SoundBlock::kSpace, {{0.0F, 0, 360.0F}, {0.0F}, {1.0F}, {60.0F}})};
    const Side low = sine(200.0, kSecond * 2);
    const Sound around = play(circle, low, low);
    float most = 0.0F;
    for (std::size_t i = 1; i < around.left.size(); ++i) most = std::max(most, std::abs(around.left[i] - around.left[i - 1]));
    check(most < 0.015F, "a full circle has no click");

    SoundProgram own;
    own.nodes = {formula(ownLowPass(), {{0.05F}})};
    check(rms(play(own, bright, low).left, 0, kSecond) < 0.1 * rms(bright, 0, kSecond), "a maker's own filter works");
    own.nodes = {formula({step(SoundOp::kLoad, 2), step(SoundOp::kNumber, 0), step(SoundOp::kGreater),
        step(SoundOp::kNumber, 0.5F), step(SoundOp::kLoad, 0), step(SoundOp::kChoose)})};
    const Sound chosen = play(own, tone, tone);
    check(chosen.left == tone && chosen.right[100] == 0.5F, "a choice by side");

    const auto refused = [](std::vector<SoundStep> steps) { return formula(std::move(steps)).formula.problem() != nullptr; };
    check(refused({}), "an empty formula");
    check(refused({step(SoundOp::kAdd)}), "a formula missing values");
    check(refused({step(SoundOp::kNumber), step(SoundOp::kNumber)}), "two results");
    check(refused({step(SoundOp::kLoad, 26)}), "a variable that is not there");
    check(refused({step(SoundOp::kNumber), step(SoundOp::kStore, 0), step(SoundOp::kNumber)}), "storing over the song");
    check(refused(std::vector<SoundStep>(17, step(SoundOp::kNumber))), "too deep");
    check(refused(std::vector<SoundStep>(257, step(SoundOp::kNumber))), "too long");
}

void movers() {
    // Once around per second: right half of the time, left the other half.
    SoundProgram around;
    around.movers = {mover(SoundMover::kWave, {{0.0F}, {1.0F}, {0.0F}})};
    around.nodes = {node(SoundBlock::kPan, {{-1.0F, 0, 2.0F}})};
    const Side tone = sine(1000.0, kSecond);
    const Sound moved = play(around, tone, tone);
    check(rms(moved.right, 9600, 14400) > 5.0 * rms(moved.left, 9600, 14400), "a wave moves the sound right");
    check(rms(moved.left, 33600, 38400) > 5.0 * rms(moved.right, 33600, 38400), "and then left");

    SoundProgram knob;
    knob.knobs = {1.0F};
    knob.movers = {mover(SoundMover::kKnob, {{0.0F}}), mover(SoundMover::kMath, {{0.0F, 0, 1.0F}, {0.5F}, {0.0F}})};
    knob.nodes = {node(SoundBlock::kGain, {{0.0F, 1, 1.0F}})};
    SoundGraph graph(knob, kRate);
    check(std::abs(rms(play(graph, {tone, tone}).left, 0, kSecond) / rms(tone, 0, kSecond) - 0.5) < 1.0e-3, "knob times a half");
    graph.setKnob(0, 0.0F);
    check(rms(play(graph, {tone, tone}).left, kSecond / 2, kSecond) < 1.0e-4, "turning the knob down");

    // The song turns down as it leaves, and is untouched between blends.
    SoundProgram leaving;
    leaving.movers = {mover(SoundMover::kBlend, {{0.0F}}), mover(SoundMover::kBlend, {{1.0F}})};
    leaving.nodes = {node(SoundBlock::kGain, {{1.0F, 0, -1.0F}}), node(SoundBlock::kGain, {{1.0F, 1, -1.0F}}, 1)};
    SoundGraph blend(leaving, kRate);
    check(play(blend, {tone, tone}).left == tone, "nothing happens between blends");
    blend.setBlend(1.0F, 0.0F);
    check(rms(play(blend, {tone, tone}).left, kSecond / 2, kSecond) < 1.0e-3, "a leaving song");
    blend.setBlend(0.0F, 1.0F);
    check(rms(play(blend, {tone, tone}).left, kSecond / 2, kSecond) < 1.0e-3, "an arriving song");

    // Four kicks in two seconds, each opening a gate that shuts again.
    Side kicks(kSecond * 2, 0.0F);
    const Side thump = sine(60.0, 4800, 0.8);
    for (std::size_t kick = 0; kick < 4; ++kick) std::copy(thump.begin(), thump.end(), kicks.begin() + static_cast<long>(kick * 24000));
    SoundProgram beat;
    beat.movers = {mover(SoundMover::kBeat, {{50.0F}})};
    beat.nodes = {node(SoundBlock::kNoise, {{0.0F, 0, 1.0F}})};
    const Sound hits = play(beat, kicks, kicks);
    for (std::size_t kick = 0; kick < 4; ++kick) {
        const std::size_t at = kick * 24000;
        check(rms(hits.left, at, at + 4800) > 0.1, "a beat is felt");
        check(rms(hits.left, at + 16000, at + 23000) < 0.02, "and passes");
    }
}

void refusals() {
    const auto refused = [](const std::function<void(SoundProgram&)>& spoil) {
        SoundProgram program;
        program.knobs = {0.5F};
        program.movers = {mover(SoundMover::kKnob, {{0.0F}})};
        program.nodes = {node(SoundBlock::kGain, {{1.0F}})};
        check(program.problem() == nullptr, "fine before it is spoiled");
        spoil(program);
        return program.problem() != nullptr && !SoundModule().set(program);
    };
    const float nan = std::numeric_limits<float>::quiet_NaN();
    check(refused([](auto& p) { p.nodes[0].a = 1; }), "a block cannot listen to itself");
    check(refused([](auto& p) { p.nodes[0].b = 7; }), "or to one that is not there");
    check(refused([](auto& p) { p.nodes[0].block = 99; }), "unknown block");
    check(refused([](auto& p) { p.nodes[0].params[0].mover = 1; }), "unknown mover");
    check(refused([](auto& p) { p.movers[0].params[1].mover = 0; }), "a mover cannot follow itself");
    check(refused([](auto& p) { p.movers[0].params[0].base = 1.0F; }), "unknown knob");
    check(refused([&](auto& p) { p.nodes[0].params[2].base = nan; }), "not a number");
    check(refused([](auto& p) { p.nodes.resize(SoundProgram::kMaxNodes + 1, p.nodes[0]); }), "too many blocks");
    check(refused([](auto& p) { p.nodes.assign(14, node(SoundBlock::kReverb, {{1.0F}, {1.0F}})); }), "too heavy");
    check(refused([](auto& p) { p.nodes.assign(6, node(SoundBlock::kDelay, {{2000.0F}})); }), "too much delay");

    check(refused([](auto& p) { p.movers.push_back(mover(SoundMover::kMap, {{0.5F}})); }), "a map without points");
    check(refused([](auto& p) { p.movers[0].points = {0.5F}; }), "points without a map");
    check(refused([](auto& p) { p.movers.push_back(mover(SoundMover::kMap, {{0.5F}})); p.movers[1].points = {2.0F}; }), "a point out of range");
    check(refused([](auto& p) { p.movers.push_back(mover(SoundMover::kFormula, {{0.5F}})); }), "a formula mover without one");

    // One gain block, no movers, one knob.
    std::vector<float> flat{1, 0, 1, 1, 0, -1};
    for (std::size_t i = 0; i < SoundNode::kParams; ++i) flat.insert(flat.end(), {i == 0 ? 0.5F : 1.0F, -1.0F, 0.0F});
    flat.push_back(0.0F);
    flat.push_back(0.25F);
    SoundProgram read;
    check(SoundProgram::decode(flat.data(), flat.size(), read) == nullptr, "the flat form reads");
    check(read.nodes.size() == 1 && read.nodes[0].params[0].base == 0.5F && read.knobs[0] == 0.25F, "and says the same");
    for (std::size_t size = 0; size < flat.size(); ++size) {
        check(SoundProgram::decode(flat.data(), size, read) != nullptr, "cut short");
    }
    flat.push_back(0.0F);
    check(SoundProgram::decode(flat.data(), flat.size(), read) != nullptr, "something left over");
}

void detail() {
    const Side tone = sine(1000.0, kSecond);
    const Side silence(kSecond, 0.0F);
    const std::size_t half = kSecond / 2;
    const auto crossings = [](const Side& side, std::size_t from) {
        int count = 0;
        for (std::size_t i = from + 1; i < side.size(); ++i) count += side[i - 1] < 0.0F && side[i] >= 0.0F;
        return count;
    };
    const auto average = [&](const Side& side) {
        double sum = 0.0;
        for (std::size_t i = half; i < side.size(); ++i) sum += side[i];
        return sum / static_cast<double>(side.size() - half);
    };

    for (int shape = 0; shape < 5; ++shape) {
        SoundProgram drive;
        drive.nodes = {node(SoundBlock::kDrive, {{12.0F}, {static_cast<float>(shape)}, {0.3F}})};
        const Side driven = play(drive, tone, tone).left;
        check(rms(driven, half, kSecond) > 1.2 * rms(tone, half, kSecond), "every drive shape is heard");
        check(std::abs(average(driven)) < 0.02, "and leaves no offset");
    }

    SoundProgram gate;
    gate.nodes = {node(SoundBlock::kGate, {{-30.0F}, {60.0F}, {1.0F}, {20.0F}})};
    check(rms(play(gate, tone, tone).left, half, kSecond) > 0.99 * rms(tone, half, kSecond), "a gate lets the song through");
    const Side hiss = sine(1000.0, kSecond, 0.005);
    check(rms(play(gate, hiss, hiss).left, half, kSecond) < 0.01 * rms(hiss, half, kSecond), "and shuts out the hiss");

    Side hits(kSecond, 0.0F);
    for (std::size_t i = 0; i < kSecond; ++i) hits[i] = tone[i] * std::exp(-static_cast<float>(i % 12000) / 3000.0F);
    const auto punched = [&](float start, float rest) {
        SoundProgram punch;
        punch.nodes = {node(SoundBlock::kPunch, {{start}, {rest}})};
        return play(punch, hits, hits).left;
    };
    check(rms(punched(12.0F, 0.0F), 12000, 12200) > 1.5 * rms(hits, 12000, 12200), "punch lifts the start of a hit");
    check(rms(punched(12.0F, 0.0F), 20000, 23000) < 1.2 * rms(hits, 20000, 23000), "not the rest");
    check(rms(punched(0.0F, 12.0F), 18000, 23000) > 1.5 * rms(hits, 18000, 23000), "or the rest");

    for (int shape = 0; shape < 4; ++shape) {
        SoundProgram beats;
        beats.nodes = {node(SoundBlock::kTone, {{static_cast<float>(shape)}, {200.0F}, {0.5F}, {10.0F}})};
        const Sound made = play(beats, silence, silence);
        check(std::abs(crossings(made.left, 0) - 200) <= 2 && std::abs(crossings(made.right, 0) - 210) <= 2, "a tone, and another in the other ear");
    }

    // The tail of a 2 second reverb loses 60 dB in two seconds.
    Side click(kSecond * 3, 0.0F);
    click[0] = 1.0F;
    SoundProgram ambience;
    ambience.nodes = {node(SoundBlock::kAmbience, {{1.0F}, {2.0F}, {50.0F}, {20000.0F}, {20.0F}, {0.0F}, {1.0F}})};
    const Sound tail = play(ambience, click, click);
    check(rms(tail.left, 0, 2400) == 0.0, "nothing before its start");
    const double fall = 20.0 * std::log10(rms(tail.left, kSecond / 2, kSecond) / rms(tail.left, kSecond * 3 / 2, kSecond * 2));
    check(fall > 22.0 && fall < 38.0, "it fades as long as it was told to");
    check(rms(tail.left, kSecond / 4, kSecond / 2) > 1.0e-4, "and is there");

    SoundProgram chorus;
    chorus.nodes = {node(SoundBlock::kChorus, {{4.0F}, {0.8F}, {4.0F}, {12.0F}, {1.0F}})};
    const Sound voices = play(chorus, tone, tone);
    Side apart(kSecond);
    for (std::size_t i = 0; i < kSecond; ++i) apart[i] = voices.left[i] - voices.right[i];
    check(rms(voices.left, half, kSecond) > 0.2 * rms(tone, half, kSecond) && rms(apart, half, kSecond) > 0.1 * rms(tone, half, kSecond), "chorus is wide");

    // A tone, then silence: what repeats is the tone.
    SoundProgram stutter;
    stutter.knobs = {0.0F};
    stutter.movers = {mover(SoundMover::kKnob, {{0.0F}})};
    stutter.nodes = {node(SoundBlock::kStutter, {{0.0F, 0, 1.0F}, {125.0F}})};
    SoundGraph loop(stutter, kRate);
    check(play(loop, {tone, tone}).left == tone, "a stutter waits");
    loop.setKnob(0, 1.0F);
    check(rms(play(loop, {silence, silence}).left, half, kSecond) > 0.85 * rms(tone, half, kSecond), "and then repeats");

    // Four steps a second, and a formula that turns the third one down.
    SoundProgram steps;
    steps.movers = {mover(SoundMover::kWave, {{2.0F}, {1.0F}}), mover(SoundMover::kMap, {{0.0F, 0, 1.0F}, {0.0F}}),
        mover(SoundMover::kFormula, {{0.0F, 1, 1.0F}})};
    steps.movers[1].points = {1.0F, 0.0F, 1.0F, 0.0F};
    steps.movers[2].formula.steps = {step(SoundOp::kLoad, 4), step(SoundOp::kNumber, 0.5F), step(SoundOp::kMultiply)};
    steps.nodes = {node(SoundBlock::kGain, {{0.0F, 2, 1.0F}})};
    const Side stepped = play(steps, tone, tone).left;
    check(std::abs(rms(stepped, 2400, 11000) / rms(tone, 2400, 11000) - 0.5) < 0.02, "a step that is on, halved");
    check(rms(stepped, 14400, 23000) < 0.02 * rms(tone, 14400, 23000), "a step that is off");
}

/** Every block at its extremes, moved as fast as it goes, on a bad signal. */
void torture() {
    unsigned state = 7;
    const auto dice = [&](float low, float high) {
        state = state * 1664525U + 1013904223U;
        return low + (high - low) * static_cast<float>(state >> 8U) / 16777216.0F;
    };
    for (int round = 0; round < 150; ++round) {
        SoundProgram program;
        program.knobs = {dice(-1.0F, 1.0F)};
        for (int i = 0; i < static_cast<int>(SoundMover::kCount); ++i) {
            program.movers.push_back(mover(static_cast<SoundMover>(i), {{0.0F}, {dice(0.0F, 30.0F)}, {dice(-1.0F, 1.0F)}}, i % 3));
            if (i == static_cast<int>(SoundMover::kMap)) program.movers.back().points = {dice(0.0F, 1.0F), dice(0.0F, 1.0F), 1.0F};
            if (i == static_cast<int>(SoundMover::kFormula)) {
                program.movers.back().formula.steps = {step(SoundOp::kLoad, 25), step(SoundOp::kLoad, 5), step(SoundOp::kAdd), step(SoundOp::kExp),
                    step(SoundOp::kStore, 25), step(SoundOp::kLoad, 25)};
            }
        }
        const int count = static_cast<int>(SoundBlock::kCount);
        for (int i = 0; i < 5; ++i) {
            SoundNode made = node(static_cast<SoundBlock>((round + i * 3) % count), {},
                static_cast<int>(dice(0.0F, static_cast<float>(i) + 0.99F)), static_cast<int>(dice(0.0F, static_cast<float>(i) + 0.99F)));
            for (auto& param : made.params) {
                const float size = std::pow(10.0F, dice(-1.0F, 4.5F));
                param = {dice(-size, size), static_cast<int>(dice(0.0F, static_cast<float>(SoundMover::kCount) - 0.01F)), dice(-size, size)};
            }
            if (made.block == static_cast<int>(SoundBlock::kDelay)) made.params[0] = {dice(0.0F, 900.0F), 1, dice(-900.0F, 100.0F)};
            if (made.block == static_cast<int>(SoundBlock::kFormula)) {
                made.formula.steps = {step(SoundOp::kLoad, 4), step(SoundOp::kLoad, 10), step(SoundOp::kPower), step(SoundOp::kExp),
                    step(SoundOp::kLoad, 0), step(SoundOp::kModulo), step(SoundOp::kStore, 10), step(SoundOp::kLoad, 10), step(SoundOp::kLog),
                    step(SoundOp::kRandom), step(SoundOp::kDivide)};
            }
            program.nodes.push_back(made);
        }
        check(program.problem() == nullptr, "the torture program is playable");
        SoundGraph graph(program, round % 2 == 0 ? 8000.0 : 192000.0);
        for (int chunk = 0; chunk < 400; ++chunk) {
            const std::size_t frames = 1 + static_cast<std::size_t>(dice(0.0F, 31.9F));
            for (auto& side : graph.input()) for (auto& sample : side) sample = dice(-8.0F, 8.0F);
            for (const auto& side : graph.run(frames)) {
                for (std::size_t i = 0; i < frames; ++i) check(std::isfinite(side[i]) && std::abs(side[i]) <= 8.0F, "stays in range");
            }
        }
    }
}

void run(DspProcessor& dsp, std::vector<float>& samples) {
    for (std::size_t at = 0; at < samples.size(); at += 954) {
        dsp.process(samples.data() + at, static_cast<int>(std::min<std::size_t>(954, samples.size() - at) / 2));
    }
}

void chain() {
    const Side tone = sine(200.0, kSecond);
    std::vector<float> song;
    for (const float sample : tone) song.insert(song.end(), {sample, sample});
    DspProcessor dsp;
    dsp.setPeakProtectionEnabled(true);
    dsp.configure(kRate);
    auto played = song;
    run(dsp, played);
    check(played == song, "without a module the song is untouched");

    SoundProgram softer;
    softer.knobs = {0.5F};
    softer.movers = {mover(SoundMover::kKnob, {{0.0F}})};
    softer.nodes = {node(SoundBlock::kGain, {{0.0F, 0, 1.0F}})};
    const float smooth = biggestStep(song) * 1.2F;
    check(dsp.soundModule().set(softer), "a good program is taken");
    played = song;
    run(dsp, played);
    check(biggestStep(played) < smooth, "switching on does not click");
    check(std::abs(played[played.size() - 100] / song[song.size() - 100] - 0.5F) < 0.02F, "the module is heard");

    softer.knobs = {0.0F};
    check(dsp.soundModule().set(softer), "another one");
    dsp.soundModule().setKnob(0, 1.0F);
    played = song;
    run(dsp, played);
    check(biggestStep(played) < smooth, "changing over does not click");
    check(std::abs(played[played.size() - 100] / song[song.size() - 100] - 1.0F) < 0.02F, "a knob reaches a module that is still waiting");

    dsp.configure(kRate);
    played = song;
    run(dsp, played);
    check(std::abs(played[played.size() - 100] / song[song.size() - 100] - 1.0F) < 0.02F, "module and knob survive a new stream");

    SoundProgram blast;
    blast.nodes = {node(SoundBlock::kGain, {{4.0F}}), node(SoundBlock::kGain, {{4.0F}}, 1)};
    check(dsp.soundModule().set(blast), "a very loud one");
    played = song;
    run(dsp, played);
    Side heard(kSecond);
    for (std::size_t i = 0; i < kSecond; ++i) heard[i] = played[i * 2];
    check(rms(heard, kSecond / 2, kSecond) < 2.2 * rms(tone, kSecond / 2, kSecond), "is held near the song's loudness");

    check(dsp.soundModule().set({}), "off");
    played = song;
    run(dsp, played);
    check(biggestStep(played) < smooth * 2.2F, "switching off does not click");
    std::vector<float> settle(kSecond * 4, 0.0F);
    run(dsp, settle);
    played = song;
    run(dsp, played);
    check(played == song, "and the song is untouched again");

    check(dsp.soundModule().set(softer), "on once more");
    dsp.setBitPerfect(true);
    run(dsp, played);
    check(played == song, "bit-perfect wins");
    check(!dsp.soundModule().overloaded(), "none of this is too heavy");
}


/** Plays a program written by SoundMarketTest on something like music and says how it behaves. */
bool tryOut(const std::string& path, int blend = 0) {
    std::ifstream file(path, std::ios::binary | std::ios::ate);
    std::vector<float> data(static_cast<std::size_t>(file.tellg()) / sizeof(float));
    file.seekg(0);
    file.read(reinterpret_cast<char*>(data.data()), static_cast<std::streamsize>(data.size() * sizeof(float)));
    SoundProgram program;
    const std::string name = path.substr(path.find_last_of('/') + 1) + (blend == 0 ? "" : blend == 1 ? " leaving" : " arriving");
    if (const char* problem = SoundProgram::decode(data.data(), data.size(), program); problem != nullptr) {
        std::printf("FAIL  %-34s %s (cost %d)\n", name.c_str(), problem, program.cost());
        return false;
    }
    Sound song{Side(kSecond * 12), Side(kSecond * 12)};
    unsigned state = 11;
    for (std::size_t i = 0; i < song.left.size(); ++i) {
        const double t = static_cast<double>(i) / kRate;
        const double beat = std::fmod(t, 0.5);
        state = state * 1664525U + 1013904223U;
        const double hiss = (static_cast<double>(state >> 8U) / 8388608.0 - 1.0) * std::exp(-std::fmod(t + 0.25, 0.5) * 30.0) * 0.08;
        const double kick = std::sin(6.2831853 * 55.0 * beat) * std::exp(-beat * 9.0) * 0.35;
        const double voice = std::sin(6.2831853 * 440.0 * t + 2.0 * std::sin(6.2831853 * 5.0 * t)) * 0.12;
        const double keys = (std::sin(6.2831853 * 261.6 * t) + std::sin(6.2831853 * 1318.5 * t) * 0.4) * 0.07;
        song.left[i] = static_cast<float>(kick + voice + keys + hiss);
        song.right[i] = static_cast<float>(kick + voice - keys * 0.6 + hiss * 0.5);
    }
    SoundGraph graph(program, kRate);
    const std::clock_t started = std::clock();
    const Sound out = play(graph, song, blend);
    const double load = static_cast<double>(std::clock() - started) / CLOCKS_PER_SEC / 12.0;
    const double level = 20.0 * std::log10((rms(out.left, kSecond * 2, kSecond * 12) + rms(out.right, kSecond * 2, kSecond * 12) + 1.0e-9) /
        (rms(song.left, kSecond * 2, kSecond * 12) + rms(song.right, kSecond * 2, kSecond * 12)));
    float peak = 0.0F;
    for (const float sample : out.left) peak = std::max(peak, std::abs(sample));
    for (const float sample : out.right) peak = std::max(peak, std::abs(sample));
    const bool fine = level > -14.0 && level < 5.0 && peak < 4.0F;
    std::printf("%s  %-34s %+5.1f dB  peak %.2f  cpu %4.1f%%  cost %d  blocks %zu  movers %zu\n", fine ? "ok  " : "ODD ", name.c_str(), level,
        static_cast<double>(peak), load * 100.0, program.cost(), program.nodes.size(), program.movers.size());
    const bool blends = std::any_of(program.movers.begin(), program.movers.end(),
        [](const SoundMove& mover) { return mover.mover == static_cast<int>(SoundMover::kBlend); });
    if (blend != 0 || !blends) return fine;
    const bool leaves = tryOut(path, 1);
    return tryOut(path, 2) && leaves && fine;
}

}  // namespace

int main(int count, char** files) {
    if (count > 1) {
        bool fine = true;
        for (int i = 1; i < count; ++i) fine = tryOut(files[i]) && fine;
        return fine ? 0 : 1;
    }
    blocks();
    spaceAndFormula();
    movers();
    detail();
    refusals();
    torture();
    chain();
    if (failures > 0) return 1;
    std::puts("sound modules ok");
    return 0;
}

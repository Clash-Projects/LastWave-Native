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

#include "AudioEngine.h"
#include "DspProcessor.h"

#include <jni.h>

#include <algorithm>
#include <array>
#include <cstddef>
#include <cstdint>
#include <exception>
#include <limits>
#include <memory>
#include <vector>

namespace {

using lastwave::audio::AudioEngine;
using lastwave::audio::PcmFormat;

// The handle owns one reference; a late Oboe error callback can own another.
using Holder = std::shared_ptr<AudioEngine>;

Holder* holderFrom(jlong handle) noexcept {
    return reinterpret_cast<Holder*>(static_cast<std::uintptr_t>(handle));
}

AudioEngine* fromHandle(jlong handle) noexcept {
    const auto* holder = holderFrom(handle);
    return holder != nullptr ? holder->get() : nullptr;
}

bool parseFormat(jint value, PcmFormat& format) noexcept {
    switch (value) {
        case 0: format = PcmFormat::Int16; return true;
        case 1: format = PcmFormat::PackedInt24; return true;
        case 2: format = PcmFormat::Int32; return true;
        case 3: format = PcmFormat::Float32; return true;
        default: return false;
    }
}

}  // namespace

extern "C" JNIEXPORT jlong JNICALL
Java_com_lastwave_app_playback_NativeAudioEngine_nativeCreate(
    JNIEnv*,
    jobject) {
    try {
        auto* holder = new Holder(std::make_shared<AudioEngine>());
        return static_cast<jlong>(reinterpret_cast<std::uintptr_t>(holder));
    } catch (...) {
        return 0;
    }
}

extern "C" JNIEXPORT void JNICALL
Java_com_lastwave_app_playback_NativeAudioEngine_nativeDestroy(
    JNIEnv*,
    jobject,
    jlong handle) {
    auto* holder = holderFrom(handle);
    if (holder == nullptr) return;
    // The open stream holds a reference back to its owner, so close it explicitly.
    (*holder)->stop();
    delete holder;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_lastwave_app_playback_NativeAudioEngine_nativeStart(
    JNIEnv*,
    jobject,
    jlong handle,
    jint preferredOutputSampleRate) {
    auto* engine = fromHandle(handle);
    if (engine == nullptr) return JNI_FALSE;
    try {
        return engine->start(preferredOutputSampleRate) ? JNI_TRUE : JNI_FALSE;
    } catch (const std::exception&) {
        return JNI_FALSE;
    } catch (...) {
        return JNI_FALSE;
    }
}

extern "C" JNIEXPORT void JNICALL
Java_com_lastwave_app_playback_NativeAudioEngine_nativeStop(
    JNIEnv*,
    jobject,
    jlong handle) {
    if (auto* engine = fromHandle(handle); engine != nullptr) engine->stop();
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_lastwave_app_playback_NativeAudioEngine_nativeIsRunning(
    JNIEnv*,
    jobject,
    jlong handle) {
    const auto* engine = fromHandle(handle);
    return (engine != nullptr && engine->isRunning()) ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT void JNICALL
Java_com_lastwave_app_playback_NativeAudioEngine_nativeFlushOutput(
    JNIEnv*,
    jobject,
    jlong handle) {
    if (auto* engine = fromHandle(handle); engine != nullptr) engine->flushOutput();
}

extern "C" JNIEXPORT void JNICALL
Java_com_lastwave_app_playback_NativeAudioEngine_nativeSetPlaying(
    JNIEnv*,
    jobject,
    jlong handle,
    jboolean playing) {
    if (auto* engine = fromHandle(handle); engine != nullptr) {
        engine->setPlaying(playing == JNI_TRUE);
    }
}

extern "C" JNIEXPORT void JNICALL
Java_com_lastwave_app_playback_NativeAudioEngine_nativeSetOutputVolume(
    JNIEnv*,
    jobject,
    jlong handle,
    jfloat volume) {
    if (auto* engine = fromHandle(handle); engine != nullptr) {
        engine->setOutputVolume(volume);
    }
}

extern "C" JNIEXPORT void JNICALL
Java_com_lastwave_app_playback_NativeAudioEngine_nativeSetStudioMasterClarity(
    JNIEnv*,
    jobject,
    jlong handle,
    jboolean enabled) {
    if (auto* engine = fromHandle(handle); engine != nullptr) {
        engine->setStudioMasterClarity(enabled == JNI_TRUE);
    }
}

extern "C" JNIEXPORT void JNICALL
Java_com_lastwave_app_playback_NativeAudioEngine_nativeSetClarityWet(
    JNIEnv*,
    jobject,
    jlong handle,
    jfloat wet) {
    if (fromHandle(handle) == nullptr) return;
    lastwave::audio::DspProcessor::broadcastClarityWet(wet);
}

extern "C" JNIEXPORT void JNICALL
Java_com_lastwave_app_playback_NativeAudioEngine_nativeSetClarityTrims(
    JNIEnv* env,
    jobject,
    jlong handle,
    jfloatArray trimsDb) {
    if (fromHandle(handle) == nullptr || trimsDb == nullptr ||
        env->GetArrayLength(trimsDb) !=
            static_cast<jsize>(lastwave::audio::DspProcessor::kClarityTrimCount)) {
        return;
    }
    std::array<float, lastwave::audio::DspProcessor::kClarityTrimCount> trims{};
    env->GetFloatArrayRegion(trimsDb, 0, static_cast<jsize>(trims.size()), trims.data());
    if (env->ExceptionCheck()) return;
    lastwave::audio::DspProcessor::broadcastClarityTrims(trims.data(), trims.size());
}

extern "C" JNIEXPORT void JNICALL
Java_com_lastwave_app_playback_NativeAudioEngine_nativeSetClarityPreset(
    JNIEnv*,
    jobject,
    jlong handle,
    jint preset) {
    if (fromHandle(handle) == nullptr) return;
    lastwave::audio::DspProcessor::broadcastClarityPreset(preset);
}

extern "C" JNIEXPORT void JNICALL
Java_com_lastwave_app_playback_NativeAudioEngine_nativeSetClarityAtmosBypass(
    JNIEnv*,
    jobject,
    jlong handle,
    jboolean enabled) {
    if (fromHandle(handle) == nullptr) return;
    lastwave::audio::DspProcessor::broadcastClarityAtmosBypass(enabled == JNI_TRUE);
}

extern "C" JNIEXPORT void JNICALL
Java_com_lastwave_app_playback_NativeAudioEngine_nativeSetReverb(
    JNIEnv*,
    jobject,
    jlong handle,
    jint type,
    jfloat amount) {
    if (auto* engine = fromHandle(handle); engine != nullptr) {
        engine->setReverb(type, amount);
    }
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_lastwave_app_playback_NativeAudioEngine_nativeSetSoundModule(
    JNIEnv* env,
    jobject,
    jlong handle,
    jfloatArray program) {
    auto* engine = fromHandle(handle);
    if (engine == nullptr) return nullptr;
    lastwave::audio::SoundProgram decoded;
    if (program != nullptr) {
        std::vector<float> data(static_cast<std::size_t>(env->GetArrayLength(program)));
        env->GetFloatArrayRegion(program, 0, static_cast<jsize>(data.size()), data.data());
        if (env->ExceptionCheck()) return nullptr;
        const char* problem = lastwave::audio::SoundProgram::decode(data.data(), data.size(), decoded);
        if (problem != nullptr) return env->NewStringUTF(problem);
    }
    engine->setSoundModule(decoded);
    return nullptr;
}

extern "C" JNIEXPORT void JNICALL
Java_com_lastwave_app_playback_NativeAudioEngine_nativeSetSoundBlend(
    JNIEnv*,
    jobject,
    jlong handle,
    jfloat leaving,
    jfloat arriving) {
    if (auto* engine = fromHandle(handle); engine != nullptr) {
        engine->setSoundBlend(leaving, arriving);
    }
}

extern "C" JNIEXPORT void JNICALL
Java_com_lastwave_app_playback_NativeAudioEngine_nativeSetSoundSpeaker(
    JNIEnv*,
    jobject,
    jlong handle,
    jboolean speaker) {
    if (auto* engine = fromHandle(handle); engine != nullptr) {
        engine->setSoundSpeaker(speaker == JNI_TRUE);
    }
}

// Whether the engine would play it, without playing it.
extern "C" JNIEXPORT jstring JNICALL
Java_com_lastwave_app_playback_NativeAudioEngine_nativeSoundProblem(
    JNIEnv* env,
    jobject,
    jfloatArray program) {
    if (program == nullptr) return nullptr;
    std::vector<float> data(static_cast<std::size_t>(env->GetArrayLength(program)));
    env->GetFloatArrayRegion(program, 0, static_cast<jsize>(data.size()), data.data());
    if (env->ExceptionCheck()) return nullptr;
    lastwave::audio::SoundProgram decoded;
    const char* problem = lastwave::audio::SoundProgram::decode(data.data(), data.size(), decoded);
    return problem == nullptr ? nullptr : env->NewStringUTF(problem);
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_lastwave_app_playback_NativeAudioEngine_nativeIsSoundModuleOverloaded(
    JNIEnv*,
    jobject,
    jlong handle) {
    const auto* engine = fromHandle(handle);
    return (engine != nullptr && engine->isSoundModuleOverloaded()) ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT void JNICALL
Java_com_lastwave_app_playback_NativeAudioEngine_nativeSetBitPerfect(
    JNIEnv*,
    jobject,
    jlong handle,
    jboolean enabled) {
    if (auto* engine = fromHandle(handle); engine != nullptr) {
        engine->setBitPerfect(enabled == JNI_TRUE);
    }
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_lastwave_app_playback_NativeAudioEngine_nativeIsBitPerfect(
    JNIEnv*,
    jobject,
    jlong handle) {
    const auto* engine = fromHandle(handle);
    return (engine != nullptr && engine->isBitPerfect()) ? JNI_TRUE : JNI_FALSE;
}



extern "C" JNIEXPORT void JNICALL
Java_com_lastwave_app_playback_NativeAudioEngine_nativeSetEqualizer(
    JNIEnv* env,
    jobject,
    jlong handle,
    jboolean enabled,
    jfloatArray gainsDb) {
    auto* engine = fromHandle(handle);
    if (engine == nullptr || gainsDb == nullptr ||
        env->GetArrayLength(gainsDb) !=
            static_cast<jsize>(lastwave::audio::DspProcessor::kEqualizerBandCount)) {
        return;
    }
    std::array<float, lastwave::audio::DspProcessor::kEqualizerBandCount> gains{};
    env->GetFloatArrayRegion(gainsDb, 0, static_cast<jsize>(gains.size()), gains.data());
    if (env->ExceptionCheck()) return;
    engine->setEqualizer(enabled == JNI_TRUE, gains.data(), gains.size());
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_lastwave_app_playback_NativeAudioEngine_nativeConfigureMediaProcessor(
    JNIEnv*,
    jobject,
    jlong handle,
    jint inputSampleRate,
    jint outputSampleRate,
    jint channelCount) {
    if (auto* engine = fromHandle(handle); engine != nullptr) {
        try {
            return engine->configureMediaProcessor(
                inputSampleRate, outputSampleRate, channelCount) ? JNI_TRUE : JNI_FALSE;
        } catch (const std::exception&) {
            return JNI_FALSE;
        } catch (...) {
            return JNI_FALSE;
        }
    }
    return JNI_FALSE;
}

extern "C" JNIEXPORT jint JNICALL
Java_com_lastwave_app_playback_NativeAudioEngine_nativeProcessMediaPcm(
    JNIEnv* env,
    jobject,
    jlong handle,
    jobject inputBuffer,
    jint inputByteOffset,
    jobject outputBuffer,
    jint outputByteOffset,
    jint frameCount,
    jint encoding,
    jint channelCount) {
    auto* engine = fromHandle(handle);
    auto* input = static_cast<std::uint8_t*>(env->GetDirectBufferAddress(inputBuffer));
    auto* output = static_cast<std::uint8_t*>(env->GetDirectBufferAddress(outputBuffer));
    const jlong inputCapacity = env->GetDirectBufferCapacity(inputBuffer);
    const jlong outputCapacity = env->GetDirectBufferCapacity(outputBuffer);
    PcmFormat format{};
    if (engine == nullptr || input == nullptr || output == nullptr ||
        inputCapacity < 0 || outputCapacity < 0 || inputByteOffset < 0 ||
        outputByteOffset < 0 || frameCount <= 0 ||
        (channelCount != 1 && channelCount != 2) || !parseFormat(encoding, format)) {
        return -1;
    }
    if (static_cast<std::size_t>(outputByteOffset) % alignof(float) != 0U) {
        return -1;
    }

    const std::size_t frames = static_cast<std::size_t>(frameCount);
    const std::size_t channels = static_cast<std::size_t>(channelCount);
    const std::size_t inputBytesPerFrame =
        lastwave::audio::PcmConverter::bytesPerSample(format) * channels;
    const std::size_t outputBytesPerFrame = sizeof(float) * channels;
    if (frames > std::numeric_limits<std::size_t>::max() / inputBytesPerFrame ||
        frames > std::numeric_limits<std::size_t>::max() / outputBytesPerFrame) {
        return -1;
    }
    const std::size_t inputOffset = static_cast<std::size_t>(inputByteOffset);
    const std::size_t outputOffset = static_cast<std::size_t>(outputByteOffset);
    const std::size_t requiredInput = frames * inputBytesPerFrame;
    if (inputOffset > static_cast<std::size_t>(inputCapacity) ||
        requiredInput > static_cast<std::size_t>(inputCapacity) - inputOffset ||
        outputOffset > static_cast<std::size_t>(outputCapacity) ||
        static_cast<std::size_t>(outputCapacity) - outputOffset < outputBytesPerFrame) {
        return -1;
    }
    const std::size_t outputFrameCapacity =
        (static_cast<std::size_t>(outputCapacity) - outputOffset) / outputBytesPerFrame;
    std::size_t outputFrames = 0;
    if (!engine->processMediaPcm(
        input + inputOffset,
        frames,
        format,
        reinterpret_cast<float*>(output + outputOffset),
        outputFrameCapacity,
        outputFrames)) {
        return -1;
    }
    return outputFrames <= static_cast<std::size_t>(std::numeric_limits<jint>::max())
        ? static_cast<jint>(outputFrames)
        : -1;
}

extern "C" JNIEXPORT jint JNICALL
Java_com_lastwave_app_playback_NativeAudioEngine_nativeFlushMediaProcessor(
    JNIEnv* env,
    jobject,
    jlong handle,
    jobject outputBuffer,
    jint outputByteOffset,
    jint channelCount) {
    auto* engine = fromHandle(handle);
    auto* output = static_cast<std::uint8_t*>(env->GetDirectBufferAddress(outputBuffer));
    const jlong outputCapacity = env->GetDirectBufferCapacity(outputBuffer);
    if (engine == nullptr || output == nullptr || outputCapacity < 0 ||
        outputByteOffset < 0 || (channelCount != 1 && channelCount != 2)) {
        return -1;
    }
    if (static_cast<std::size_t>(outputByteOffset) % alignof(float) != 0U) {
        return -1;
    }
    const std::size_t offset = static_cast<std::size_t>(outputByteOffset);
    const std::size_t bytesPerFrame = sizeof(float) * static_cast<std::size_t>(channelCount);
    if (offset > static_cast<std::size_t>(outputCapacity) ||
        static_cast<std::size_t>(outputCapacity) - offset < bytesPerFrame) {
        return -1;
    }
    const std::size_t frameCapacity =
        (static_cast<std::size_t>(outputCapacity) - offset) / bytesPerFrame;
    std::size_t outputFrames = 0;
    if (!engine->flushMediaProcessor(
            reinterpret_cast<float*>(output + offset),
            frameCapacity,
            outputFrames)) {
        return -1;
    }
    return outputFrames <= static_cast<std::size_t>(std::numeric_limits<jint>::max())
        ? static_cast<jint>(outputFrames)
        : -1;
}

extern "C" JNIEXPORT void JNICALL
Java_com_lastwave_app_playback_NativeAudioEngine_nativeResetMediaProcessor(
    JNIEnv*,
    jobject,
    jlong handle) {
    if (auto* engine = fromHandle(handle); engine != nullptr) {
        engine->resetMediaProcessor();
    }
}

extern "C" JNIEXPORT jint JNICALL
Java_com_lastwave_app_playback_NativeAudioEngine_nativeWritePcm(
    JNIEnv* env,
    jobject,
    jlong handle,
    jobject directBuffer,
    jint byteOffset,
    jint frameCount,
    jint encoding,
    jint inputSampleRate,
    jint inputChannelCount) {
    auto* engine = fromHandle(handle);
    auto* base = static_cast<std::uint8_t*>(env->GetDirectBufferAddress(directBuffer));
    const jlong capacity = env->GetDirectBufferCapacity(directBuffer);
    PcmFormat format{};
    if (engine == nullptr || base == nullptr || capacity < 0 || byteOffset < 0 ||
        frameCount <= 0 || inputSampleRate <= 0 ||
        (inputChannelCount != 1 && inputChannelCount != 2) ||
        !parseFormat(encoding, format)) {
        return 0;
    }

    const std::size_t bytesPerFrame = lastwave::audio::PcmConverter::bytesPerSample(format) *
        static_cast<std::size_t>(inputChannelCount);
    const std::size_t frames = static_cast<std::size_t>(frameCount);
    if (bytesPerFrame == 0 || frames > std::numeric_limits<std::size_t>::max() / bytesPerFrame) {
        return 0;
    }
    const std::size_t requiredBytes = frames * bytesPerFrame;
    const std::size_t offset = static_cast<std::size_t>(byteOffset);
    if (offset > static_cast<std::size_t>(capacity) ||
        requiredBytes > static_cast<std::size_t>(capacity) - offset) {
        return 0;
    }

    const std::size_t consumed = engine->writePcm(
        base + offset,
        frames,
        format,
        inputSampleRate,
        inputChannelCount);
    return static_cast<jint>(std::min<std::size_t>(
        consumed,
        static_cast<std::size_t>(std::numeric_limits<jint>::max())));
}

extern "C" JNIEXPORT jint JNICALL
Java_com_lastwave_app_playback_NativeAudioEngine_nativeWriteProcessedPcm(
    JNIEnv* env,
    jobject,
    jlong handle,
    jobject directBuffer,
    jint byteOffset,
    jint frameCount,
    jint inputSampleRate,
    jint inputChannelCount) {
    auto* engine = fromHandle(handle);
    auto* base = static_cast<std::uint8_t*>(env->GetDirectBufferAddress(directBuffer));
    const jlong capacity = env->GetDirectBufferCapacity(directBuffer);
    if (engine == nullptr || base == nullptr || capacity < 0 || byteOffset < 0 ||
        frameCount <= 0 || inputSampleRate <= 0 ||
        (inputChannelCount != 1 && inputChannelCount != 2)) {
        return 0;
    }

    const std::size_t offset = static_cast<std::size_t>(byteOffset);
    if (offset % alignof(float) != 0U) return 0;
    const std::size_t frames = static_cast<std::size_t>(frameCount);
    const std::size_t channels = static_cast<std::size_t>(inputChannelCount);
    if (frames > std::numeric_limits<std::size_t>::max() / channels / sizeof(float)) {
        return 0;
    }
    const std::size_t requiredBytes = frames * channels * sizeof(float);
    if (offset > static_cast<std::size_t>(capacity) ||
        requiredBytes > static_cast<std::size_t>(capacity) - offset) {
        return 0;
    }

    const std::size_t accepted = engine->writeProcessedPcm(
        reinterpret_cast<const float*>(base + offset),
        frames,
        inputSampleRate,
        inputChannelCount);
    return static_cast<jint>(std::min<std::size_t>(
        accepted,
        static_cast<std::size_t>(std::numeric_limits<jint>::max())));
}

extern "C" JNIEXPORT void JNICALL
Java_com_lastwave_app_playback_NativeAudioEngine_nativeFlushResampler(
    JNIEnv*,
    jobject,
    jlong handle) {
    if (auto* engine = fromHandle(handle); engine != nullptr) engine->flushResampler();
}

extern "C" JNIEXPORT jint JNICALL
Java_com_lastwave_app_playback_NativeAudioEngine_nativeOutputSampleRate(
    JNIEnv*,
    jobject,
    jlong handle) {
    const auto* engine = fromHandle(handle);
    return engine == nullptr ? 0 : engine->outputSampleRate();
}

extern "C" JNIEXPORT jlong JNICALL
Java_com_lastwave_app_playback_NativeAudioEngine_nativeBufferedFrames(
    JNIEnv*,
    jobject,
    jlong handle) {
    const auto* engine = fromHandle(handle);
    return engine == nullptr ? 0 : static_cast<jlong>(engine->bufferedFrames());
}

extern "C" JNIEXPORT jlong JNICALL
Java_com_lastwave_app_playback_NativeAudioEngine_nativeUnderrunCount(
    JNIEnv*,
    jobject,
    jlong handle) {
    const auto* engine = fromHandle(handle);
    return engine == nullptr ? 0 : static_cast<jlong>(engine->underrunCount());
}

extern "C" JNIEXPORT jlong JNICALL
Java_com_lastwave_app_playback_NativeAudioEngine_nativeRenderedFrames(
    JNIEnv*,
    jobject,
    jlong handle) {
    const auto* engine = fromHandle(handle);
    return engine == nullptr ? 0 : static_cast<jlong>(engine->renderedFrames());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_lastwave_app_playback_NativeAudioEngine_nativeRequestedSampleRate(
    JNIEnv*,
    jobject,
    jlong handle) {
    const auto* engine = fromHandle(handle);
    return engine == nullptr ? 0 : engine->requestedSampleRate();
}

extern "C" JNIEXPORT jlong JNICALL
Java_com_lastwave_app_playback_NativeAudioEngine_nativeStreamOpenCount(
    JNIEnv*,
    jobject,
    jlong handle) {
    const auto* engine = fromHandle(handle);
    return engine == nullptr ? 0 : static_cast<jlong>(engine->streamOpenCount());
}

extern "C" JNIEXPORT jlong JNICALL
Java_com_lastwave_app_playback_NativeAudioEngine_nativeStreamRestartCount(
    JNIEnv*,
    jobject,
    jlong handle) {
    const auto* engine = fromHandle(handle);
    return engine == nullptr ? 0 : static_cast<jlong>(engine->streamRestartCount());
}

extern "C" JNIEXPORT jlong JNICALL
Java_com_lastwave_app_playback_NativeAudioEngine_nativeRateAdaptationCount(
    JNIEnv*,
    jobject,
    jlong handle) {
    const auto* engine = fromHandle(handle);
    return engine == nullptr ? 0 : static_cast<jlong>(engine->rateAdaptationCount());
}

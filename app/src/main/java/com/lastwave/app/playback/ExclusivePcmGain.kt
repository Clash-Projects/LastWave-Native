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

package com.lastwave.app.playback

/** Zero-mean triangular PDF dither in (-1, +1) LSB for integer attenuation. */
internal class TriangularDither(seed: Int = 0x6D2B79F5) {
    private var state = seed

    fun nextLsb(): Double = nextUniform() - nextUniform()

    private fun nextUniform(): Double {
        state = state * 1664525 + 1013904223
        // Upper 24 bits give uniform resolution over [0, 1).
        return (state ushr 8).toDouble() / 16_777_216.0
    }
}

/** Software gain shared by all PCM formats entering the exclusive USB queue. */
internal object ExclusivePcmGain {
    fun apply(samples: FloatArray, gain: Float) {
        if (!gain.isFinite()) return
        val normalized = gain.coerceIn(0f, 1f)
        if (normalized >= 1f - 1e-6f) return
        for (index in samples.indices) {
            samples[index] = (samples[index] * normalized).coerceIn(-1f, 1f)
        }
    }

    /**
     * Like [apply], but glides from [from] to [to] over the first [rampFrames]
     * frames instead of jumping. An instant gain step between two chunks is
     * audible as zipper noise while the volume slider is dragged.
     */
    fun applyRamped(samples: FloatArray, from: Float, to: Float, channels: Int, rampFrames: Int) {
        if (!from.isFinite() || !to.isFinite()) return
        val a = from.coerceIn(0f, 1f)
        val b = to.coerceIn(0f, 1f)
        if (a == b || rampFrames <= 0 || channels <= 0) {
            apply(samples, b)
            return
        }
        val frames = samples.size / channels
        for (frame in 0 until frames) {
            val g = if (frame >= rampFrames) b else a + (b - a) * (frame.toFloat() / rampFrames)
            if (g >= 1f - 1e-6f) continue
            val base = frame * channels
            for (c in 0 until channels) {
                samples[base + c] = (samples[base + c] * g).coerceIn(-1f, 1f)
            }
        }
    }
}

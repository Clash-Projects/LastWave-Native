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

import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.round

/** Snapshot of observed source PCM peak level, clipping runs, and float-grid exactness. */
data class PcmSignalMetrics(
    val peakDbFs: Float,
    val clippedRuns: Long,
    val maxConsecutiveFullScale: Int,
    val floatExact: Boolean?,
    val totalSamples: Long,
) {
    val clipped: Boolean get() = clippedRuns > 0L

    fun summary(): String {
        val peak = if (peakDbFs.isFinite()) {
            String.format(java.util.Locale.US, "%.2fdBFS", peakDbFs)
        } else {
            "-inf"
        }
        val exact = floatExact?.toString() ?: "n/a"
        return "peak=$peak clippedRuns=$clippedRuns maxFsRun=$maxConsecutiveFullScale floatExact=$exact samples=$totalSamples"
    }
}

/**
 * Allocation-free meter observing unscaled source PCM before volume or USB conversion.
 * Tracks clipping runs per interleaved channel; writer updates on one thread and
 * [snapshot] reads a best-effort diagnostic view.
 */
class PcmSignalMeter {
    @Volatile private var peakLinear = 0.0
    private var channelRuns = IntArray(8)
    private var lastChannels = 1
    @Volatile private var maxFullScaleRun = 0
    @Volatile private var clippedRuns = 0L
    @Volatile private var totalSamples = 0L
    @Volatile private var observedFloat = false
    @Volatile private var nonExactFloatSamples = 0L

    fun reset() {
        peakLinear = 0.0
        channelRuns.fill(0)
        lastChannels = 1
        maxFullScaleRun = 0
        clippedRuns = 0L
        totalSamples = 0L
        observedFloat = false
        nonExactFloatSamples = 0L
    }

    fun observeRaw(
        bytes: ByteArray,
        rawEncoding: Int,
        channels: Int = 1,
        offset: Int = 0,
        length: Int = bytes.size - offset,
    ) {
        val end = (offset + length).coerceAtMost(bytes.size)
        if (offset < 0 || end <= offset) return
        val safeChannels = prepareChannels(channels)
        var channel = 0
        when (rawEncoding) {
            ExclusiveUsbOutput.RAW_PCM16 -> {
                var i = offset
                while (i + 1 < end) {
                    val sample = ((bytes[i].toInt() and 0xFF) or (bytes[i + 1].toInt() shl 8)).toShort().toInt()
                    val mag = abs(sample.toLong())
                    recordSample(channel, mag / 32768.0, mag >= 32767L)
                    channel = (channel + 1) % safeChannels
                    i += 2
                }
            }
            ExclusiveUsbOutput.RAW_PCM24 -> {
                var i = offset
                while (i + 2 < end) {
                    val b0 = bytes[i].toInt() and 0xFF
                    val b1 = bytes[i + 1].toInt() and 0xFF
                    val b2 = bytes[i + 2].toInt() and 0xFF
                    var sample = (b2 shl 16) or (b1 shl 8) or b0
                    if ((sample and 0x800000) != 0) {
                        sample = (sample shl 8) shr 8
                    }
                    val mag = abs(sample.toLong())
                    recordSample(channel, mag / 8388608.0, mag >= 8388607L)
                    channel = (channel + 1) % safeChannels
                    i += 3
                }
            }
            ExclusiveUsbOutput.RAW_PCM32 -> {
                var i = offset
                while (i + 3 < end) {
                    val b0 = bytes[i].toInt() and 0xFF
                    val b1 = bytes[i + 1].toInt() and 0xFF
                    val b2 = bytes[i + 2].toInt() and 0xFF
                    val b3 = bytes[i + 3].toInt() and 0xFF
                    val sample = (b3 shl 24) or (b2 shl 16) or (b1 shl 8) or b0
                    val mag = abs(sample.toLong())
                    recordSample(channel, mag / 2147483648.0, mag >= 2147483647L)
                    channel = (channel + 1) % safeChannels
                    i += 4
                }
            }
        }
    }

    fun observeFloat(
        samples: FloatArray,
        expectedBits: Int = 24,
        channels: Int = 1,
        offset: Int = 0,
        length: Int = samples.size - offset,
    ) {
        val end = (offset + length).coerceAtMost(samples.size)
        if (offset < 0 || end <= offset) return
        val safeChannels = prepareChannels(channels)
        var channel = 0
        val gridScale = when (expectedBits) {
            16 -> 32768.0
            24 -> 8388608.0
            else -> 0.0
        }
        val fullScaleThreshold = fullScaleFloatThreshold(expectedBits)
        if (gridScale > 0.0) observedFloat = true
        for (i in offset until end) {
            val s = samples[i]
            if (!s.isFinite()) {
                recordSample(channel, 1.0, fullScale = true)
                if (gridScale > 0.0) nonExactFloatSamples++
                channel = (channel + 1) % safeChannels
                continue
            }
            val value = s.toDouble()
            val mag = abs(value)
            recordSample(channel, mag, mag >= fullScaleThreshold)
            if (gridScale > 0.0) {
                val scaled = value * gridScale
                if (abs(scaled - round(scaled)) > FLOAT_EXACT_TOLERANCE) {
                    nonExactFloatSamples++
                }
            }
            channel = (channel + 1) % safeChannels
        }
    }

    fun snapshot(): PcmSignalMetrics {
        val peak = peakLinear
        val db = if (peak > 0.0) (20.0 * log10(peak)).toFloat() else Float.NEGATIVE_INFINITY
        return PcmSignalMetrics(
            peakDbFs = db,
            clippedRuns = clippedRuns,
            maxConsecutiveFullScale = maxFullScaleRun,
            floatExact = if (observedFloat) nonExactFloatSamples == 0L else null,
            totalSamples = totalSamples,
        )
    }

    private fun prepareChannels(channels: Int): Int {
        val safe = channels.coerceAtLeast(1)
        if (safe > channelRuns.size) {
            channelRuns = IntArray(safe)
        }
        if (safe != lastChannels) {
            channelRuns.fill(0)
            lastChannels = safe
        }
        return safe
    }

    private fun recordSample(channel: Int, normalizedMagnitude: Double, fullScale: Boolean) {
        totalSamples++
        if (normalizedMagnitude > peakLinear) {
            peakLinear = normalizedMagnitude
        }
        if (fullScale) {
            val run = channelRuns[channel] + 1
            channelRuns[channel] = run
            if (run > maxFullScaleRun) maxFullScaleRun = run
            // Require a run of consecutive full-scale samples on the same channel.
            if (run == CLIP_CONSECUTIVE_SAMPLES) {
                clippedRuns++
            }
        } else {
            channelRuns[channel] = 0
        }
    }

    internal companion object {
        const val CLIP_CONSECUTIVE_SAMPLES = 3
        const val FLOAT_EXACT_TOLERANCE = 1e-4

        internal fun fullScaleFloatThreshold(expectedBits: Int): Double = when (expectedBits) {
            16 -> 32766.5 / 32768.0
            24 -> 8388606.5 / 8388608.0
            32 -> 2147483646.5 / 2147483648.0
            else -> 1.0 - 1e-6
        }
    }
}

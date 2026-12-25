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

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * Opens stereo music up around the listener. Voices and bass stay in front at their own level; the
 * instruments get wider, and a soft diffuse space slowly travels around them. Nothing swings from ear
 * to ear and no single echo stands out, which is what tires the ears.
 *
 * Switched off, samples pass through untouched. Audio thread only.
 */
internal class SpatialField {
    var left = 0f
        private set
    var right = 0f
        private set

    private var rate = 0
    private var amount = 0f
    private var fade = 0f
    private var turnSin = 0.0
    private var turnCos = 1.0
    private var stepSin = 0.0
    private var stepCos = 1.0
    private var bassPole = 0f
    private var airPole = 0f
    private var bassLeft = 0f
    private var bassRight = 0f
    private var airMiddle = 0f
    private var airSide = 0f
    private var spaceLeft: Space? = null
    private var spaceRight: Space? = null

    /** Call before every block of [next]; false means the block must stay as it is. */
    fun begin(on: Boolean, sampleRate: Int): Boolean {
        if (sampleRate !in 1..MAX_RATE || (!on && amount == 0f)) return false
        if (sampleRate != rate) {
            rate = sampleRate
            stepSin = sin(2 * PI / (rate * TURN_SECONDS))
            stepCos = cos(2 * PI / (rate * TURN_SECONDS))
            bassPole = pole(BASS_HZ)
            airPole = pole(AIR_HZ)
            clear()
            // Different times on each side, so the two never add up to one audible echo.
            spaceLeft = Space(rate, 7.3f, 2.9f, 5.3f, 8.9f, 13.1f)
            spaceRight = Space(rate, 8.9f, 3.7f, 6.1f, 7.7f, 14.9f)
        }
        fade = (if (on) 1f else -1f) / (rate * FADE_SECONDS)
        // Rounding would slowly change the size of the circle.
        val radius = hypot(turnSin, turnCos)
        turnSin /= radius
        turnCos /= radius
        return true
    }

    /** Takes one pair of samples (full scale is 1) and leaves the result in [left] and [right]. */
    fun next(inLeft: Float, inRight: Float) {
        amount = (amount + fade).coerceIn(0f, 1f)
        val nextSin = turnSin * stepCos + turnCos * stepSin
        turnCos = turnCos * stepCos - turnSin * stepSin
        turnSin = nextSin
        val turn = turnSin.toFloat()

        bassLeft += bassPole * (inLeft - bassLeft)
        bassRight += bassPole * (inRight - bassRight)
        val middle = (inLeft - bassLeft + inRight - bassRight) * 0.5f
        val side = (inLeft - bassLeft - inRight + bassRight) * 0.5f
        airMiddle += airPole * (middle * MIDDLE_TO_SPACE - airMiddle)
        airSide += airPole * (side * SIDE_TO_SPACE - airSide)
        val aroundLeft = spaceLeft!!.next(airMiddle + airSide) * sqrt(1f + TRAVEL * turn)
        val aroundRight = spaceRight!!.next(airMiddle - airSide) * sqrt(1f - TRAVEL * turn)

        // Only what differs between the channels moves; a voice in the middle must not.
        val outLeft = (bassLeft + middle + side * WIDTH * (1f + SWAY * turn) + aroundLeft) * GAIN
        val outRight = (bassRight + middle - side * WIDTH * (1f - SWAY * turn) + aroundRight) * GAIN
        left = inLeft + (soften(outLeft) - inLeft) * amount
        right = inRight + (soften(outRight) - inRight) * amount
    }

    fun clear() {
        bassLeft = 0f
        bassRight = 0f
        airMiddle = 0f
        airSide = 0f
        spaceLeft?.clear()
        spaceRight?.clear()
    }

    private fun pole(hz: Float) = (1.0 - exp(-2.0 * PI * hz / rate)).toFloat()

    /** Rounds off peaks above [KNEE] instead of cutting them, which would crackle. */
    private fun soften(value: Float): Float {
        val size = abs(value)
        if (size <= KNEE) return value
        val rounded = KNEE + (1f - KNEE) * tanh((size - KNEE) / (1f - KNEE))
        return if (value < 0f) -rounded else rounded
    }

    /** One wait, then all-pass stages: they smear a sound over time without changing its tone. */
    private class Space(rate: Int, vararg millis: Float) {
        private val lines = Array(millis.size) { FloatArray((millis[it] * rate / 1000f).toInt().coerceAtLeast(1)) }
        private val at = IntArray(millis.size)

        fun next(input: Float): Float {
            var value = input
            for (i in lines.indices) {
                val line = lines[i]
                val index = at[i]
                val old = line[index]
                val stored = if (i == 0) value else value + SMEAR * old
                line[index] = stored
                value = if (i == 0) old else old - SMEAR * stored
                at[i] = if (index + 1 == line.size) 0 else index + 1
            }
            return value
        }

        fun clear() = lines.forEach { it.fill(0f) }
    }

    private companion object {
        const val MAX_RATE = 192_000
        const val TURN_SECONDS = 16.0
        const val FADE_SECONDS = 0.4f
        const val BASS_HZ = 160f
        const val AIR_HZ = 6_500f
        const val MIDDLE_TO_SPACE = 0.15f
        const val SIDE_TO_SPACE = 0.9f
        const val SMEAR = 0.55f
        const val WIDTH = 1.4f
        const val TRAVEL = 0.8f
        const val SWAY = 0.3f
        const val GAIN = 0.92f
        const val KNEE = 0.8f
    }
}

/** [SpatialField] for Media3's own sink, which Android TV plays through. Only 16-bit stereo is changed. */
internal class SpatialisationProcessor(private val enabled: () -> Boolean) : BaseAudioProcessor() {
    private val field = SpatialField()

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat =
        if (inputAudioFormat.encoding == C.ENCODING_PCM_16BIT && inputAudioFormat.channelCount == 2) {
            inputAudioFormat
        } else {
            AudioProcessor.AudioFormat.NOT_SET
        }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val frames = inputBuffer.remaining() / 4
        if (frames == 0) return
        val output = replaceOutputBuffer(frames * 4)
        if (field.begin(enabled(), inputAudioFormat.sampleRate)) {
            repeat(frames) {
                field.next(inputBuffer.getShort() / 32768f, inputBuffer.getShort() / 32768f)
                output.putShort(pcm(field.left)).putShort(pcm(field.right))
            }
        } else {
            output.put(inputBuffer)
        }
        output.flip()
    }

    override fun onFlush() = field.clear()

    override fun onReset() = field.clear()

    private fun pcm(value: Float): Short = (value * 32768f).toInt().coerceIn(-32768, 32767).toShort()
}

/** [SpatialField] on the phone's own Float32 output, changed in place. Only stereo is changed. */
internal class SpatialStage(private val enabled: () -> Boolean) {
    private val field = SpatialField()

    fun process(output: ByteBuffer, channelCount: Int, sampleRate: Int) {
        if (channelCount != 2 || !field.begin(enabled(), sampleRate)) return
        val samples = output.duplicate().order(ByteOrder.nativeOrder()).asFloatBuffer()
        for (i in 0 until samples.remaining() - 1 step 2) {
            field.next(samples.get(i), samples.get(i + 1))
            samples.put(i, field.left).put(i + 1, field.right)
        }
    }

    fun flush() = field.clear()
}

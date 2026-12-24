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
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * Moves stereo music in a slow circle around the listener. What both
 * channels share reaches each ear with its own level, delay and dullness, plus a faint reflection from
 * the other side; their stereo difference turns with it. Bass stays put, so the beat keeps its weight.
 *
 * Only 16-bit stereo is changed. Switched off, samples pass through untouched.
 */
internal class SpatialisationProcessor(private val enabled: () -> Boolean) : BaseAudioProcessor() {
    /** What both channels share (voices, mostly), then how they differ. */
    private val delays = Array(2) { FloatArray(RING) }
    private val bass = FloatArray(2)
    private val shadow = FloatArray(2)
    private var write = 0
    private var amount = 0f
    private var turnSin = 0.0
    private var turnCos = 1.0

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat =
        if (inputAudioFormat.encoding == C.ENCODING_PCM_16BIT && inputAudioFormat.channelCount == 2 &&
            inputAudioFormat.sampleRate <= MAX_RATE
        ) inputAudioFormat else AudioProcessor.AudioFormat.NOT_SET

    override fun queueInput(inputBuffer: ByteBuffer) {
        val frames = inputBuffer.remaining() / 4
        if (frames == 0) return
        val output = replaceOutputBuffer(frames * 4)
        val on = enabled()
        if (!on && amount == 0f) {
            output.put(inputBuffer).flip()
            return
        }
        val rate = inputAudioFormat.sampleRate
        val fade = (if (on) 1f else -1f) / (rate * FADE_SECONDS)
        val stepSin = sin(2 * PI / (rate * TURN_SECONDS))
        val stepCos = cos(2 * PI / (rate * TURN_SECONDS))
        val bassPole = pole(BASS_HZ, rate)
        val shadowPole = pole(SHADOW_HZ, rate)
        val earDelay = EAR_SECONDS * rate
        val echoDelay = (ECHO_SECONDS * rate).toInt()
        repeat(frames) {
            val left = inputBuffer.getShort() / 32768f
            val right = inputBuffer.getShort() / 32768f
            amount = (amount + fade).coerceIn(0f, 1f)
            val nextSin = turnSin * stepCos + turnCos * stepSin
            turnCos = turnCos * stepCos - turnSin * stepSin
            turnSin = nextSin
            bass[0] += bassPole * (left - bass[0])
            bass[1] += bassPole * (right - bass[1])
            val highLeft = left - bass[0]
            val highRight = right - bass[1]
            delays[0][write] = (highLeft + highRight) * 0.5f
            delays[1][write] = (highLeft - highRight) * 0.5f

            val side = turnSin.toFloat()
            val front = turnCos.toFloat()
            val behind = (1f - front) * 0.5f * BEHIND_DULLNESS
            val echo = delays[0][(write - echoDelay) and MASK] * ECHO_GAIN
            // The stereo difference narrows at the sides and swaps ears behind, as a real circling pair would.
            val width = delays[1][(write - (earDelay * 0.5f).roundToInt()) and MASK] * front * STAY_GAIN
            val outLeft = bass[0] * STAY_GAIN + ear(0, -side, behind, earDelay, shadowPole) + width + echo * (1f + side) * 0.5f
            val outRight = bass[1] * STAY_GAIN + ear(1, side, behind, earDelay, shadowPole) - width + echo * (1f - side) * 0.5f
            write = (write + 1) and MASK
            output.putShort(pcm(left + (soften(outLeft) - left) * amount))
            output.putShort(pcm(right + (soften(outRight) - right) * amount))
        }
        // Rounding would slowly change the size of the circle.
        val radius = hypot(turnSin, turnCos)
        turnSin /= radius
        turnCos /= radius
        if (amount == 0f) clear()
        output.flip()
    }

    /** The circling sound at one ear; [towards] is 1 when it plays straight into that ear and -1 on the far side. */
    private fun ear(index: Int, towards: Float, behind: Float, earDelay: Float, pole: Float): Float {
        val line = delays[0]
        val delay = earDelay * (1f - towards) * 0.5f
        val whole = delay.toInt()
        val part = delay - whole
        val near = line[(write - whole) and MASK]
        val heard = near + (line[(write - whole - 1) and MASK] - near) * part
        shadow[index] += pole * (heard - shadow[index])
        val dull = min(1f, max(0f, -towards) * FAR_DULLNESS + behind)
        return (heard + (shadow[index] - heard) * dull) * sqrt((1f + EAR_LEVEL * towards) * 0.5f) * SOURCE_GAIN
    }

    override fun onFlush() = clear()

    override fun onReset() = clear()

    private fun clear() {
        delays.forEach { it.fill(0f) }
        bass.fill(0f)
        shadow.fill(0f)
    }

    private fun pole(hz: Float, rate: Int) = (1.0 - exp(-2.0 * PI * hz / rate)).toFloat()

    /** Rounds off peaks above [KNEE] instead of cutting them, which would crackle. */
    private fun soften(value: Float): Float {
        val size = abs(value)
        if (size <= KNEE) return value
        val rounded = KNEE + (1f - KNEE) * tanh((size - KNEE) / (1f - KNEE))
        return if (value < 0f) -rounded else rounded
    }

    private fun pcm(value: Float): Short = (value * 32768f).toInt().coerceIn(-32768, 32767).toShort()

    private companion object {
        const val RING = 8192
        const val MASK = RING - 1
        const val MAX_RATE = 192_000
        const val TURN_SECONDS = 12.0
        const val FADE_SECONDS = 0.4f
        const val EAR_SECONDS = 0.00065f
        const val ECHO_SECONDS = 0.019f
        const val BASS_HZ = 140f
        const val SHADOW_HZ = 1_800f
        const val EAR_LEVEL = 0.9f
        const val FAR_DULLNESS = 0.7f
        const val BEHIND_DULLNESS = 0.35f
        const val ECHO_GAIN = 0.16f
        const val SOURCE_GAIN = 1.1f
        const val STAY_GAIN = 0.78f
        const val KNEE = 0.8f
    }
}

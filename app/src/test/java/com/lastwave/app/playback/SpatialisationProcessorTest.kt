package com.lastwave.app.playback

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import com.google.common.truth.Truth.assertThat
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random
import org.junit.Test

class SpatialisationProcessorTest {
    private val rate = 48_000
    private val tone = ShortArray(rate * 12) { (sin(2 * PI * 1_000 * it / rate) * 32_000).toInt().toShort() }

    private fun play(enabled: () -> Boolean): ShortArray {
        val processor = SpatialisationProcessor(enabled)
        processor.configure(AudioProcessor.AudioFormat(rate, 2, C.ENCODING_PCM_16BIT))
        processor.flush()
        val heard = ShortArray(tone.size * 2)
        var at = 0
        for (start in tone.indices step 1_000) {
            val input = ByteBuffer.allocateDirect(4_000).order(ByteOrder.nativeOrder())
            for (i in start until start + 1_000) input.putShort(tone[i]).putShort(tone[i])
            input.flip()
            processor.queueInput(input)
            assertThat(input.hasRemaining()).isFalse()
            val out = processor.output
            while (out.hasRemaining()) heard[at++] = out.short
        }
        assertThat(at).isEqualTo(heard.size)
        return heard
    }

    private fun level(heard: ShortArray, second: Int, channel: Int): Double =
        (second * rate until (second + 1) * rate).sumOf { abs(heard[it * 2 + channel].toDouble()) } / rate

    @Test fun `off leaves every sample alone`() {
        val heard = play { false }
        assertThat(tone.indices.all { heard[it * 2] == tone[it] && heard[it * 2 + 1] == tone[it] }).isTrue()
    }

    @Test fun `a voice stays in front, as loud as before and without clicks`() {
        val heard = play { true }
        val before = tone.sumOf { abs(it.toDouble()) } / tone.size
        for (second in 1 until 12) {
            val left = level(heard, second, 0)
            val right = level(heard, second, 1)
            assertThat(max(left, right) / min(left, right)).isLessThan(1.5)
            assertThat((left + right) / 2 / before).isWithin(0.35).of(1.0)
        }
        // A click moves tens of thousands between two samples; this tone alone moves about 4,200.
        assertThat((2 until heard.size).maxOf { abs(heard[it] - heard[it - 2]) }).isLessThan(8_000)
    }

    @Test fun `the phone's output gets wider, and other layouts stay untouched`() {
        val random = Random(1)
        val music = FloatArray(rate * 4)
        for (i in music.indices step 2) {
            val voice = random.nextFloat() * 0.4f - 0.2f
            music[i] = voice + random.nextFloat() * 0.3f - 0.15f
            music[i + 1] = voice + random.nextFloat() * 0.3f - 0.15f
        }
        fun through(channels: Int): FloatArray {
            val buffer = ByteBuffer.allocateDirect(music.size * 4).order(ByteOrder.nativeOrder())
            buffer.asFloatBuffer().put(music)
            SpatialStage { true }.process(buffer, channels, rate)
            return FloatArray(music.size).also { buffer.asFloatBuffer().get(it) }
        }
        assertThat(likeness(through(2))).isLessThan(likeness(music) - 0.1)
        assertThat(through(6)).isEqualTo(music)
    }

    /** 1 when both ears hear the same, 0 when they have nothing in common. */
    private fun likeness(samples: FloatArray): Double {
        var both = 0.0
        var left = 0.0
        var right = 0.0
        for (i in samples.indices step 2) {
            both += samples[i].toDouble() * samples[i + 1]
            left += samples[i].toDouble() * samples[i]
            right += samples[i + 1].toDouble() * samples[i + 1]
        }
        return both / sqrt(left * right)
    }

    @Test fun `switching off in the middle ends with the original music`() {
        var buffers = 0
        val heard = play { buffers++ < 200 }
        val end = tone.size - 1_000 until tone.size
        assertThat(end.all { heard[it * 2] == tone[it] && heard[it * 2 + 1] == tone[it] }).isTrue()
    }
}

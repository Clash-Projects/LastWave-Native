package com.lastwave.app.playback

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import com.google.common.truth.Truth.assertThat
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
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

    @Test fun `music goes to the right, then to the left, without jumps`() {
        val heard = play { true }
        assertThat(level(heard, 2, 1)).isGreaterThan(level(heard, 2, 0) * 2)
        assertThat(level(heard, 8, 0)).isGreaterThan(level(heard, 8, 1) * 2)
        // A 1 kHz tone at full level moves at most about 4,300 between two samples; a click moves far more.
        assertThat((2 until heard.size).maxOf { abs(heard[it] - heard[it - 2]) }).isLessThan(6_000)
    }

    @Test fun `switching off in the middle ends with the original music`() {
        var buffers = 0
        val heard = play { buffers++ < 200 }
        val end = tone.size - 1_000 until tone.size
        assertThat(end.all { heard[it * 2] == tone[it] && heard[it * 2 + 1] == tone[it] }).isTrue()
    }
}

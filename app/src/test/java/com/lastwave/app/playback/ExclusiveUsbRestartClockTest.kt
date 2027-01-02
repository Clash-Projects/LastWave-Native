package com.lastwave.app.playback

import android.app.Application
import androidx.media3.exoplayer.audio.AudioSink
import androidx.test.core.app.ApplicationProvider
import com.decent.usbaudio.UsbAudioStream
import com.google.common.truth.Truth.assertThat
import io.mockk.every
import io.mockk.mockk
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [34], application = Application::class)
class ExclusiveUsbRestartClockTest {

    private fun setField(target: Any, name: String, value: Any?) {
        val field = target.javaClass.getDeclaredField(name)
        field.isAccessible = true
        field.set(target, value)
    }

    private fun newOutputWithStream(
        frames: AtomicLong,
        alive: AtomicBoolean,
        startResult: Boolean = true,
    ): Pair<ExclusiveUsbOutput, UsbAudioStream> {
        val output = ExclusiveUsbOutput(ApplicationProvider.getApplicationContext())
        val stream = mockk<UsbAudioStream>(relaxed = true) {
            every { framesWritten } answers { frames.get() }
            every { isAlive } answers { alive.get() }
            every { start() } answers {
                if (startResult) {
                    frames.set(0L)
                    alive.set(true)
                }
                startResult
            }
        }
        setField(output, "stream", stream)
        setField(output, "active", true)
        setField(output, "configuredRateHz", 48_000)
        return output to stream
    }

    @Test
    fun midPlaybackRestartPreservesMonotonicPositionWhenNativeClockResets() {
        val frames = AtomicLong(480_000L) // 10 s played at 48 kHz
        val alive = AtomicBoolean(false)
        val (output, _) = newOutputWithStream(frames, alive)
        setField(output, "startMediaTimeNeedsInit", false)
        setField(output, "startMediaTimeUs", 5_000_000L)
        setField(output, "mediaTimeBaseFrames", 0L)

        assertThat(output.restartIfStopped()).isTrue()
        assertThat(output.getCurrentPositionUs()).isEqualTo(15_000_000L)

        frames.set(48_000L) // 1 s after restart
        assertThat(output.getCurrentPositionUs()).isEqualTo(16_000_000L)
    }

    @Test
    fun postFlushRestartLeavesClockUninitializedUntilNextWrite() {
        val frames = AtomicLong(480_000L)
        val alive = AtomicBoolean(false)
        val (output, _) = newOutputWithStream(frames, alive)
        setField(output, "startMediaTimeNeedsInit", true)
        setField(output, "startMediaTimeUs", 0L)
        setField(output, "mediaTimeBaseFrames", 480_000L)

        assertThat(output.restartIfStopped()).isTrue()
        assertThat(output.getCurrentPositionUs()).isEqualTo(AudioSink.CURRENT_POSITION_NOT_SET)
    }

    @Test
    fun restartReturnsFalseWhenInactiveAliveOrStartFails() {
        val frames = AtomicLong(0L)
        val alive = AtomicBoolean(true)
        val (output, _) = newOutputWithStream(frames, alive)
        assertThat(output.restartIfStopped()).isFalse()

        alive.set(false)
        setField(output, "active", false)
        assertThat(output.restartIfStopped()).isFalse()

        val (failing, _) = newOutputWithStream(AtomicLong(0L), AtomicBoolean(false), startResult = false)
        assertThat(failing.restartIfStopped()).isFalse()
    }
}

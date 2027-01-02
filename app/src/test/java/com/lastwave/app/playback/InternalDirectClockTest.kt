package com.lastwave.app.playback

import android.app.Application
import androidx.media3.common.C
import androidx.media3.exoplayer.audio.AudioSink
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [34], application = Application::class)
class InternalDirectClockTest {

    private fun setField(target: Any, name: String, value: Any?) {
        val field = target.javaClass.getDeclaredField(name)
        field.isAccessible = true
        field.set(target, value)
    }

    @Test
    fun mmapPositionSubtractsBaseAndDeviceBufferFrames() {
        val output = InternalDirectOutput(ApplicationProvider.getApplicationContext())
        val stream = mockk<InternalDirectStream>(relaxed = true) {
            every { counters() } returns longArrayOf(96_000L, 0L, 0L, 1L, 1L)
        }
        setField(output, "stream", stream)
        setField(output, "deviceRateHz", 48_000)
        setField(output, "deviceBufferFrames", 4_800)
        setField(output, "baseConsumedFrames", 43_200L)
        setField(output, "startMediaTimeUs", 5_000_000L)
        setField(output, "startNeedsInit", false)

        // (96_000 - 43_200 - 4_800) = 48_000 frames = 1.0 s at 48 kHz.
        assertThat(output.getCurrentPositionUs()).isEqualTo(6_000_000L)
    }

    @Test
    fun directTrackAndQualcommPositionsUsePlayedFramesDelta() {
        val output = InternalDirectOutput(ApplicationProvider.getApplicationContext())
        val directTrack = mockk<DirectTrackStream>(relaxed = true) {
            every { playedFrames() } returns 144_000L
        }
        setField(output, "track", directTrack)
        setField(output, "deviceRateHz", 48_000)
        setField(output, "baseConsumedFrames", 48_000L)
        setField(output, "startMediaTimeUs", 2_000_000L)
        setField(output, "startNeedsInit", false)
        assertThat(output.getCurrentPositionUs()).isEqualTo(4_000_000L)

        val qcom = mockk<QualcommDirectStream>(relaxed = true) {
            every { playedFrames() } returns 96_000L
        }
        setField(output, "qualcommTrack", qcom)
        assertThat(output.getCurrentPositionUs()).isEqualTo(3_000_000L)
    }

    @Test
    fun flushAndPrepareForNextItemPauseFlushAndResetClock() {
        val output = InternalDirectOutput(ApplicationProvider.getApplicationContext())
        val stream = mockk<InternalDirectStream>(relaxed = true) {
            every { counters() } returns longArrayOf(48_000L, 0L, 0L, 1L, 1L)
        }
        setField(output, "stream", stream)
        setField(output, "deviceRateHz", 48_000)
        setField(output, "startNeedsInit", false)

        output.flush()
        verify(exactly = 1) { stream.flush() }
        assertThat(output.getCurrentPositionUs()).isEqualTo(AudioSink.CURRENT_POSITION_NOT_SET)

        setField(output, "startNeedsInit", false)
        output.prepareForNextItem()
        verify(exactly = 1) { stream.pause() }
        verify(exactly = 2) { stream.flush() }
        assertThat(output.getCurrentPositionUs()).isEqualTo(AudioSink.CURRENT_POSITION_NOT_SET)
    }

    @Test
    fun concurrentResetNeverThrowsDivideByZeroInPositionOrPendingChecks() {
        val output = InternalDirectOutput(ApplicationProvider.getApplicationContext())
        val consumed = AtomicLong(48_000L)
        val stream = mockk<InternalDirectStream>(relaxed = true) {
            every { counters() } answers { longArrayOf(consumed.incrementAndGet(), 0L, 0L, 1L, 1L) }
        }
        val stop = AtomicBoolean(false)
        val error = AtomicReference<Throwable?>(null)

        val reader = thread(name = "InternalDirectReader") {
            try {
                while (!stop.get()) {
                    val pos = output.getCurrentPositionUs()
                    check(pos == AudioSink.CURRENT_POSITION_NOT_SET || pos >= 0L)
                    output.hasPendingData()
                }
            } catch (t: Throwable) {
                error.set(t)
            }
        }

        try {
            repeat(200) {
                setField(output, "stream", stream)
                setField(output, "deviceRateHz", 48_000)
                setField(output, "deviceBufferFrames", 2_048)
                setField(output, "startMediaTimeUs", 1_000_000L)
                setField(output, "baseConsumedFrames", 0L)
                setField(output, "playing", true)
                setField(output, "startNeedsInit", false)
                output.reset()
            }
        } finally {
            stop.set(true)
            reader.join()
        }
        assertThat(error.get()).isNull()
        assertThat(C.MICROS_PER_SECOND).isEqualTo(1_000_000L)
    }
}

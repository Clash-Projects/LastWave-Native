package com.lastwave.app.playback

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [34], application = Application::class)
class ExclusiveUsbRestartClockTest {

    @Test
    fun midPlaybackRestartPreservesMonotonicPositionWhenNativeClockResets() {
        val updatedStartUs = restartClockStartUs(
            startMediaTimeUs = 5_000_000L,
            startMediaTimeNeedsInit = false,
            rateHz = 48_000,
            framesBeforeStart = 480_000L, // 10 s played at 48 kHz
            mediaTimeBaseFrames = 0L,
        )
        assertThat(updatedStartUs).isEqualTo(15_000_000L)
        // 1 s played after native clock restarted at 0 frames:
        assertThat(updatedStartUs + 48_000L * 1_000_000L / 48_000L).isEqualTo(16_000_000L)
    }

    @Test
    fun postFlushAndInvalidRateOrReversedDeltaLeaveStartTimeUnchanged() {
        assertThat(
            restartClockStartUs(
                startMediaTimeUs = 5_000_000L,
                startMediaTimeNeedsInit = true,
                rateHz = 48_000,
                framesBeforeStart = 480_000L,
                mediaTimeBaseFrames = 0L,
            ),
        ).isEqualTo(5_000_000L)

        assertThat(
            restartClockStartUs(
                startMediaTimeUs = 5_000_000L,
                startMediaTimeNeedsInit = false,
                rateHz = 0,
                framesBeforeStart = 480_000L,
                mediaTimeBaseFrames = 0L,
            ),
        ).isEqualTo(5_000_000L)

        assertThat(
            restartClockStartUs(
                startMediaTimeUs = 5_000_000L,
                startMediaTimeNeedsInit = false,
                rateHz = 48_000,
                framesBeforeStart = 100L,
                mediaTimeBaseFrames = 500L,
            ),
        ).isEqualTo(5_000_000L)
    }

    @Test
    fun restartReturnsFalseWithoutAnActiveStream() {
        val output = ExclusiveUsbOutput(ApplicationProvider.getApplicationContext())
        assertThat(output.restartIfStopped()).isFalse()
    }
}

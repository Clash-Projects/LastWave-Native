package com.lastwave.app.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class MusicPlayerStateTest {
    @Test
    fun `a state rebuild keeps the quality switch indicator`() {
        val switch = QualitySwitch(upgrade = true, title = "Lossless")
        val live = MusicPlayerState(qualitySwitch = switch)

        assertSame(switch, MusicPlayerState().withSubsystemStateFrom(live).qualitySwitch)
    }

    @Test
    fun `withoutProgress keeps the sleep timer mode and floors the countdown`() {
        val state = MusicPlayerState(
            positionMs = 1_234L,
            bufferedPositionMs = 2_345L,
            sleepTimerMode = SleepTimerMode.TIMED,
            sleepTimerRemainingMs = 4_567L,
        )

        val compact = state.withoutProgress()

        assertEquals(SleepTimerMode.TIMED, compact.sleepTimerMode)
        assertEquals(4_000L, compact.sleepTimerRemainingMs)
        assertEquals(0L, compact.positionMs)
        assertEquals(0L, compact.bufferedPositionMs)
    }

    @Test
    fun `withoutProgress keeps an end of track sleep timer`() {
        val compact = MusicPlayerState(sleepTimerMode = SleepTimerMode.END_OF_TRACK).withoutProgress()

        assertEquals(SleepTimerMode.END_OF_TRACK, compact.sleepTimerMode)
        assertEquals(null, compact.sleepTimerRemainingMs)
    }

    @Test
    fun `hasActiveSleepTimer covers timed and end of track modes`() {
        assertFalse(MusicPlayerState().hasActiveSleepTimer)
        assertTrue(MusicPlayerState(sleepTimerMode = SleepTimerMode.TIMED, sleepTimerRemainingMs = 1_000L).hasActiveSleepTimer)
        assertTrue(MusicPlayerState(sleepTimerMode = SleepTimerMode.END_OF_TRACK).hasActiveSleepTimer)
    }
}

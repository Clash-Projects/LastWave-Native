package com.lastwave.app.playback

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class SleepTimerTest {

    @Test
    fun minutesOptionsAreOffThen15Then30Then60() {
        assertArrayEquals(intArrayOf(0, 15, 30, 60), SleepTimer.MINUTES)
    }

    @Test
    fun cycleGoesThroughEndOfTrackBeforeOff() {
        assertEquals(15, SleepTimer.next(0, false))
        assertEquals(30, SleepTimer.next(15, false))
        assertEquals(60, SleepTimer.next(30, false))
        assertEquals(SleepTimer.END_OF_TRACK, SleepTimer.next(60, false))
        assertEquals(0, SleepTimer.next(0, true))
    }

    @Test
    fun customMinutesAdvanceToFifteen() {
        assertEquals(15, SleepTimer.next(5, false))
        assertEquals(15, SleepTimer.next(-3, false))
    }
}

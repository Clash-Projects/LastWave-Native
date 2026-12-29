package com.lastwave.app.diagnostics

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * The crash list is what a user reads when they export diagnostics, so the one
 * end it must not report is the one Android performs constantly: reclaiming an
 * idle background process. A device that had ten of those over three weeks had a
 * crash list with ten entries and no crashes in it.
 */
class SessionEndClassificationTest {

    @Test
    fun idleInTheBackground_isRoutine() {
        assertThat(
            isRoutineIdleBackgroundEnd(
                "running pid=9325 at=1797136454766 playing=false trackLoaded=true uiVisible=false",
            ),
        ).isTrue()
    }

    @Test
    fun playingWhenKilled_isRecorded() {
        assertThat(
            isRoutineIdleBackgroundEnd(
                "running pid=10099 at=1796962853934 playing=true trackLoaded=true uiVisible=false",
            ),
        ).isFalse()
    }

    @Test
    fun onScreenWhenKilled_isRecorded() {
        assertThat(
            isRoutineIdleBackgroundEnd(
                "running pid=10099 at=1796962853934 playing=false trackLoaded=false uiVisible=true",
            ),
        ).isFalse()
    }

    @Test
    fun idleLowMemoryReclaim_isNotRecorded() {
        // Android reports the idle reclaim as a low-memory kill, so the exit
        // history held the same entries the marker path had stopped filing.
        assertThat(
            isRoutineIdleReclaim(routineIdleSession = true, isNewestExit = true, isLowMemory = true),
        ).isTrue()
    }

    @Test
    fun olderLowMemoryExit_isRecorded() {
        // The marker describes the newest exit only; an older low-memory kill
        // says nothing about what the session was doing when it happened.
        assertThat(
            isRoutineIdleReclaim(routineIdleSession = true, isNewestExit = false, isLowMemory = true),
        ).isFalse()
    }

    @Test
    fun idleNativeCrash_isRecorded() {
        assertThat(
            isRoutineIdleReclaim(routineIdleSession = true, isNewestExit = true, isLowMemory = false),
        ).isFalse()
    }

    @Test
    fun lowMemoryKillWhilePlaying_isRecorded() {
        assertThat(
            isRoutineIdleReclaim(routineIdleSession = false, isNewestExit = true, isLowMemory = true),
        ).isFalse()
    }

    @Test
    fun markerWithoutActivityFlags_isRecorded() {
        // An older marker format carries no flags at all; it cannot be called
        // routine, so it keeps its record.
        assertThat(isRoutineIdleBackgroundEnd("running pid=1234 at=1796000000000")).isFalse()
    }
}

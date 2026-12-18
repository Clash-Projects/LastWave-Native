package com.lastwave.app.diagnostics

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class MainThreadStallReportTest {

    private fun frame(cls: String, method: String) = StackTraceElement(cls, method, "F.kt", 1)

    private val stack = arrayOf(
        frame("android.os.MessageQueue", "nativePollOnce"),
        frame("com.lastwave.app.playback.MusicPlayer", "refresh"),
        frame("com.lastwave.app.MainActivity", "onStop"),
    )

    @Test
    fun exceptionCarriesMainThreadStackAndDuration() {
        val error = MainThreadStallException(10_026, stack)
        assertThat(error.stackTrace.toList()).isEqualTo(stack.toList())
        assertThat(error.stalledMillis).isEqualTo(10_026)
        assertThat(error.message).isEqualTo("Main thread stalled for 10026ms")
    }

    @Test
    fun fingerprintGroupsByFirstAppSubsystem() {
        assertThat(MainThreadStallReport.fingerprint(stack))
            .containsExactly("main-thread-stall", "playback").inOrder()
    }

    @Test
    fun fingerprintSkipsWatchdogFrames() {
        val withWatchdog = arrayOf(frame("com.lastwave.app.diagnostics.AnrWatchdog", "watch")) + stack
        assertThat(MainThreadStallReport.fingerprint(withWatchdog)[1])
            .isEqualTo("playback")
    }

    @Test
    fun fingerprintFallsBackToFrameworkOrUnknownWithoutAppCode() {
        val frameworkOnly = arrayOf(frame("android.os.Binder", "transact"))
        assertThat(MainThreadStallReport.fingerprint(frameworkOnly)[1]).isEqualTo("framework")
        assertThat(MainThreadStallReport.fingerprint(emptyArray())[1]).isEqualTo("unknown")
    }

    @Test
    fun stallsOnlyReportedBetweenTenSecondsAndFiveMinutes() {
        assertThat(MainThreadStallReport.isActionable(5_000)).isFalse()
        assertThat(MainThreadStallReport.isActionable(10_000)).isTrue()
        assertThat(MainThreadStallReport.isActionable(46_000)).isTrue()
        assertThat(MainThreadStallReport.isActionable(1_465_738)).isFalse()
    }
}

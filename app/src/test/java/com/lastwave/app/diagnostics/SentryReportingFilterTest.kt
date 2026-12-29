package com.lastwave.app.diagnostics

import com.google.common.truth.Truth.assertThat
import com.lastwave.app.playback.PlaybackDiagnostics
import org.junit.Test

class SentryReportingFilterTest {

    @Test
    fun stallActionabilityRejectsTransientAndFrozenDurations() {
        assertThat(MainThreadStallReport.isActionable(5_017L)).isFalse()
        assertThat(MainThreadStallReport.isActionable(9_999L)).isFalse()
        assertThat(MainThreadStallReport.isActionable(10_000L)).isTrue()
        assertThat(MainThreadStallReport.isActionable(300_000L)).isTrue()
        assertThat(MainThreadStallReport.isActionable(300_001L)).isFalse()
    }

    @Test
    fun watchdogDoesNotCountTimeTheProcessWasFrozen() {
        assertThat(AnrWatchdog.countedWait(52L)).isEqualTo(52L)
        assertThat(AnrWatchdog.countedWait(80_000L)).isLessThan(MainThreadStallReport.MIN_ACTIONABLE_STALL_MS)
    }

    @Test
    fun stallFingerprintGroupsBySubsystemAndIgnoresWatchdog() {
        val playbackStack = arrayOf(
            StackTraceElement("com.lastwave.app.diagnostics.AnrWatchdog", "watch", "AnrWatchdog.kt", 80),
            StackTraceElement("com.lastwave.app.playback.MusicPlayer", "refresh", "MusicPlayer.kt", 100),
        )
        val uiStack = arrayOf(
            StackTraceElement("com.lastwave.app.ui.player.FullPlayerKt", "FullPlayer", "FullPlayer.kt", 50),
        )
        val frameworkStack = arrayOf(
            StackTraceElement("android.os.Looper", "loop", "Looper.java", 300),
        )

        assertThat(MainThreadStallReport.fingerprint(playbackStack)).containsExactly("main-thread-stall", "playback").inOrder()
        assertThat(MainThreadStallReport.fingerprint(uiStack)).containsExactly("main-thread-stall", "ui").inOrder()
        assertThat(MainThreadStallReport.fingerprint(frameworkStack)).containsExactly("main-thread-stall", "framework").inOrder()
    }

    @Test
    fun highSignalAudioEventCapturesFailuresAndSkipsRoutineChatter() {
        assertThat(PlaybackDiagnostics.isHighSignalAudioEvent("silent bit-perfect output at 12000ms -> normal output")).isTrue()
        assertThat(PlaybackDiagnostics.isHighSignalAudioEvent("USB output muted after packet size mismatch")).isTrue()
        assertThat(PlaybackDiagnostics.isHighSignalAudioEvent("Bit-Perfect direct configure failed: IllegalStateException")).isTrue()
        assertThat(PlaybackDiagnostics.isHighSignalAudioEvent("Direct PCM16 fallback failed")).isTrue()
        assertThat(PlaybackDiagnostics.isHighSignalAudioEvent("underrun recovery triggered")).isTrue()
        assertThat(PlaybackDiagnostics.isHighSignalAudioEvent("AudioTrack rejected 192000 Hz")).isTrue()
        assertThat(PlaybackDiagnostics.isHighSignalAudioEvent("stage=play videoId=abc retry=0 http=403 error=IOException")).isTrue()
        assertThat(PlaybackDiagnostics.isHighSignalAudioEvent("USB stream error during write")).isTrue()

        assertThat(PlaybackDiagnostics.isHighSignalAudioEvent("stream open 48000 Hz stereo")).isFalse()
        assertThat(PlaybackDiagnostics.isHighSignalAudioEvent("bit-perfect requested=true")).isFalse()
        assertThat(PlaybackDiagnostics.isHighSignalAudioEvent("gapless reuse succeeded")).isFalse()
        assertThat(PlaybackDiagnostics.isHighSignalAudioEvent("stage=stream-upgrade-cached videoId=abc client=WEB itag=251 mime=audio/webm expiry=fresh retry=0 http=200 error=")).isFalse()
        assertThat(PlaybackDiagnostics.isHighSignalAudioEvent("stage=play videoId=abc retry=0 http=200 error=null")).isFalse()
    }
}

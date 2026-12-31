package com.lastwave.app.playback

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class QualifiedListenTest {
    @Test fun seekingDoesNotQualifyAListen() {
        assertThat(listeningProgressIncrement(1_000, 120_000)).isEqualTo(0)
        assertThat(listeningProgressIncrement(120_000, 1_000)).isEqualTo(0)
    }

    @Test fun stalledPlaybackDoesNotCountAndFastPlaybackCountsWallTime() {
        assertThat(listeningProgressIncrement(12_000, 12_000)).isEqualTo(0)
        assertThat(listeningProgressIncrement(12_000, 14_000)).isEqualTo(1_000)
    }

    @Test fun skippedTrackMustReachOneHundredSeconds() {
        var listened = 0L
        repeat(99) { listened += listeningProgressIncrement(it * 1_000L, (it + 1) * 1_000L) }
        assertThat(listened < QUALIFIED_LISTEN_MS).isTrue()
        listened += listeningProgressIncrement(99_000, 100_000)
        assertThat(listened >= QUALIFIED_LISTEN_MS).isTrue()
    }

    @Test fun trackLengthSetsTheGateNotAFixedHundredSeconds() {
        // Last.fm: half the track, or four minutes, whichever comes first.
        assertThat(qualifiedListenMs(60_000)).isEqualTo(30_000)
        assertThat(qualifiedListenMs(150_000)).isEqualTo(75_000)
        assertThat(qualifiedListenMs(360_000)).isEqualTo(180_000)
        assertThat(qualifiedListenMs(600_000)).isEqualTo(240_000)
    }

    @Test fun unknownDurationKeepsTheOldGate() {
        assertThat(qualifiedListenMs(null)).isEqualTo(QUALIFIED_LISTEN_MS)
        assertThat(qualifiedListenMs(0L)).isEqualTo(QUALIFIED_LISTEN_MS)
    }

    @Test fun tracksLastFmRefusesNeverQualify() {
        assertThat(qualifiedListenMs(30_000)).isEqualTo(Long.MAX_VALUE)
        assertThat(qualifiedListenMs(12_000)).isEqualTo(Long.MAX_VALUE)
    }

    /** Plays one second at a time from [fromMs]; returns the wall clock afterwards. */
    private fun ListenWindow.play(seconds: Int, nowMs: Long, fromMs: Long = 0L, speed: Float = 1f): Long {
        repeat(seconds) { advance(fromMs + ((it + 1) * 1_000L * speed).toLong(), 1_000L, nowMs + (it + 1) * 1_000L, speed) }
        return nowMs + seconds * 1_000L
    }

    @Test fun everyRepeatIsANewListenEvenWhenThePlayerReportsZeroBetweenThem() {
        val window = ListenWindow()
        var now = 1_800_000_000_000L
        val starts = mutableListOf<Long>()
        repeat(5) {
            now = window.play(200, now)
            assertThat(window.listenedMs).isEqualTo(200_000L)
            starts += window.startedAtSec
            window.submitted = true
            now += 1_000L
            window.advance(0L, 1_000L, now)
        }
        assertThat(starts).containsExactly(1_800_000_000L, 1_800_000_201L, 1_800_000_402L, 1_800_000_603L, 1_800_000_804L).inOrder()
    }

    @Test fun repeatClearsTheSavedMark() {
        val window = ListenWindow()
        val now = window.play(200, 1_800_000_000_000L)
        window.submitted = true
        assertThat(window.advance(1_000L, 1_000L, now + 1_000L)).isTrue()
        assertThat(window.submitted).isFalse()
    }

    @Test fun rebufferingThroughZeroIsNotARepeat() {
        val window = ListenWindow()
        val now = window.play(100, 1_800_000_000_000L)
        window.advance(0L, 1_000L, now + 1_000L)
        assertThat(window.advance(100_500L, 1_000L, now + 2_000L)).isFalse()
        assertThat(window.startedAtSec).isEqualTo(1_800_000_000L)
        assertThat(window.listenedMs).isEqualTo(100_500L)
    }

    @Test fun timestampIsWhenSoundStartedNotWhenTheSongWasSelected() {
        val window = ListenWindow()
        window.advance(0L, 1_000L, 1_800_000_000_000L)
        assertThat(window.startedAtSec).isEqualTo(0L)
        window.advance(1_000L, 1_000L, 1_800_000_061_000L)
        assertThat(window.startedAtSec).isEqualTo(1_800_000_060L)
    }

    @Test fun lateBackgroundTicksStillCount() {
        val window = ListenWindow()
        repeat(4) { window.advance((it + 1) * 25_000L, 25_000L, 1_800_000_000_000L + (it + 1) * 25_000L) }
        assertThat(window.listenedMs).isEqualTo(100_000L)
        assertThat(window.startedAtSec).isEqualTo(1_800_000_000L)
    }

    @Test fun seekingDoesNotAddListeningTime() {
        val window = ListenWindow()
        val now = window.play(10, 1_800_000_000_000L)
        window.advance(150_000L, 1_000L, now + 1_000L)
        assertThat(window.listenedMs).isEqualTo(10_000L)
    }

    @Test fun doubleSpeedPlaybackQualifies() {
        val window = ListenWindow()
        window.play(60, 1_800_000_000_000L, speed = 2f)
        assertThat(window.listenedMs).isEqualTo(120_000L)
    }
}

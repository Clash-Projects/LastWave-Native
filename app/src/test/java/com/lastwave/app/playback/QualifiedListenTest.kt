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
}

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
}

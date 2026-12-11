package com.lastwave.app.ui.home

import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.repository.HomeStats
import org.junit.Test

class HomeListeningTimeTest {
    @Test fun localShortListensUseRecordedTime() {
        val stats = HomeStats(100, 10, 2, 1, knownListeningSeconds = 1_200L)
        assertThat(homeListeningTimeSeconds(stats, true, 0)).isEqualTo(1_200L)
    }

    @Test fun localRefreshDoesNotAddPlaybackAlreadyInSnapshot() {
        val stats = HomeStats(10, 2, 1, 1, knownListeningSeconds = 2_400L)
        assertThat(homeListeningTimeSeconds(stats, true, 300)).isEqualTo(2_400L)
        assertThat(homeListeningTimeSeconds(stats.copy(knownListeningSeconds = 2_700L), true, 600))
            .isEqualTo(2_700L)
    }

    @Test fun localUnknownOrZeroDurationDoesNotInventListeningTime() {
        val stats = HomeStats(100, 10, 2, 1)
        assertThat(homeListeningTimeSeconds(stats, true, 300)).isEqualTo(0L)
        assertThat(homeListeningTimeSeconds(stats.copy(knownListeningSeconds = 0L), true, 300)).isEqualTo(0L)
    }

    @Test fun remotePartialHistoryStillUsesLifetimeEstimate() {
        val stats = HomeStats(100, 10, 2, 1, knownListeningSeconds = 1_200L)
        assertThat(homeListeningTimeSeconds(stats, false, 30)).isEqualTo(21_030L)
    }

    @Test fun remoteCompleteDurationKeepsLiveClock() {
        val stats = HomeStats(100, 10, 2, 1, knownListeningSeconds = 20_000L)
        assertThat(homeListeningTimeSeconds(stats, false, 30)).isEqualTo(20_030L)
    }
}

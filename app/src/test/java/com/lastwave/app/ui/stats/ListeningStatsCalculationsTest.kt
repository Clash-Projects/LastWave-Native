package com.lastwave.app.ui.stats

import com.google.common.truth.Truth.assertThat
import java.util.Calendar
import com.lastwave.app.data.local.db.ListeningHistoryEntity
import org.junit.Test

class ListeningStatsCalculationsTest {
    @Test fun emptyHistoryHasNoInventedStreak() {
        assertThat(longestListeningStreak(emptyList())).isEqualTo(0)
    }

    @Test fun duplicateListensOnOneDayDoNotExtendStreak() {
        val start = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 1, 12, 0, 0); set(Calendar.MILLISECOND, 0)
        }
        val timestamps = listOf(start.timeInMillis, start.timeInMillis + 1000,
            start.apply { add(Calendar.DAY_OF_YEAR, 1) }.timeInMillis,
            start.apply { add(Calendar.DAY_OF_YEAR, 3) }.timeInMillis)
        assertThat(longestListeningStreak(timestamps)).isEqualTo(2)
    }

    @Test fun statsDefaultToMonthWithOnlyDatedRanges() {
        assertThat(ListeningStatsUiState().selectedRange).isEqualTo(StatsTimeRange.MONTH_TO_DATE)
        assertThat(StatsTimeRange.entries).containsExactly(
            StatsTimeRange.TODAY, StatsTimeRange.WEEK, StatsTimeRange.MONTH_TO_DATE, StatsTimeRange.YEAR_TO_DATE,
        ).inOrder()
    }

    @Test fun januaryHistoryIncludesPreviousYearForHeatmap() {
        val now = Calendar.getInstance().apply { set(2026, Calendar.JANUARY, 3, 12, 0, 0) }
        val earliest = Calendar.getInstance().apply { timeInMillis = statsHistoryCutoff(now.timeInMillis) }
        assertThat(earliest.get(Calendar.YEAR)).isEqualTo(2025)
        assertThat(earliest.get(Calendar.HOUR_OF_DAY)).isEqualTo(0)
        assertThat(earliest.timeInMillis).isAtMost(now.timeInMillis - 83L * 86_400_000L)
    }

    @Test fun recentAndImportedStatsCountOneListenWhileKeepingDurationAndAlbum() {
        val recent = ListeningHistoryEntity("remote", "song|artist", "Song", "Artist", listenedAtMillis = 42_000L,
            source = "LISTENBRAINZ")
        val imported = recent.copy(eventId = "imported", source = "listenbrainz", sourceAccount = "user",
            durationMs = 123_000L, album = "Album")
        val merged = mergeStatsHistory(listOf(recent, imported, recent.copy(eventId = "next", listenedAtMillis = 43_000L)))
        assertThat(merged.map { it.listenedAtMillis }).containsExactly(43_000L, 42_000L).inOrder()
        assertThat(merged.last().durationMs).isEqualTo(123_000L)
        assertThat(merged.last().album).isEqualTo("Album")
    }

    @Test fun truncatedRemoteHistoryKeepsCountsMarkedAsLowerBounds() {
        assertThat(statsRangeIsPartial(rangeCutoff = 1_000L, completeSinceMillis = 2_000L)).isTrue()
        assertThat(statsRangeIsPartial(rangeCutoff = 3_000L, completeSinceMillis = 2_000L)).isFalse()
        assertThat(statsRangeIsPartial(rangeCutoff = 1_000L, completeSinceMillis = 0L)).isFalse()
    }

    @Test fun monthRangeStartsAtRealCalendarMonthBoundary() {
        val cutoff = Calendar.getInstance().apply { timeInMillis = statsRangeCutoff(StatsTimeRange.MONTH_TO_DATE) }
        assertThat(cutoff.get(Calendar.DAY_OF_MONTH)).isEqualTo(1)
        assertThat(cutoff.get(Calendar.HOUR_OF_DAY)).isEqualTo(0)
        assertThat(cutoff.get(Calendar.MINUTE)).isEqualTo(0)
    }

    @Test fun recordedTimeUsesDaysBeforeTheYearBoundary() {
        assertThat(durationLabel((364L * 24L + 23L) * 3_600_000L)).isEqualTo("364d 23h")
    }

    @Test fun recordedTimeRollsOverYearsDaysAndHours() {
        assertThat(durationLabel(365L * 24L * 3_600_000L)).isEqualTo("1y 0d 0h")
        assertThat(durationLabel((2L * 365L * 24L + 3L * 24L + 4L) * 3_600_000L))
            .isEqualTo("2y 3d 4h")
    }

    @Test fun recordedTimePreservesEstimatesAndShortDurations() {
        assertThat(durationLabel((366L * 24L + 2L) * 3_600_000L, estimated = true)).isEqualTo("~1y 1d 2h")
        assertThat(durationLabel(3_660_000L)).isEqualTo("1h 1m")
        assertThat(durationLabel(1L)).isEqualTo("1m")
        assertThat(durationLabel(0L, estimated = true)).isEqualTo("0m")
        assertThat(durationLabel(-1L)).isEqualTo("0m")
    }
}

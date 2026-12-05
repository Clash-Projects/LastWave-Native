package com.lastwave.app.ui.stats

import com.google.common.truth.Truth.assertThat
import java.util.Calendar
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

    @Test fun allTimeDoesNotApplyAnArbitraryDateCutoff() {
        assertThat(statsRangeCutoff(StatsTimeRange.ALL_TIME)).isEqualTo(0L)
    }

    @Test fun monthRangeStartsAtRealCalendarMonthBoundary() {
        val cutoff = Calendar.getInstance().apply { timeInMillis = statsRangeCutoff(StatsTimeRange.MONTH_TO_DATE) }
        assertThat(cutoff.get(Calendar.DAY_OF_MONTH)).isEqualTo(1)
        assertThat(cutoff.get(Calendar.HOUR_OF_DAY)).isEqualTo(0)
        assertThat(cutoff.get(Calendar.MINUTE)).isEqualTo(0)
    }
}

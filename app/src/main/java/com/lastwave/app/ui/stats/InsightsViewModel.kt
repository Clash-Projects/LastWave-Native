package com.lastwave.app.ui.stats

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lastwave.app.data.taste.PlayStats
import com.lastwave.app.data.taste.StatsReport
import com.lastwave.app.data.taste.TasteEngine
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

/** A period to report on. [year] is set for calendar years (the future "year in review" picks one of these). */
data class InsightRange(val label: String, val from: Long, val to: Long, val year: Int? = null)

data class InsightsState(
    val ranges: List<InsightRange> = emptyList(),
    val selected: Int = 0,
    val report: StatsReport? = null,
    val loading: Boolean = true,
)

@HiltViewModel
class InsightsViewModel @Inject constructor(private val taste: TasteEngine) : ViewModel() {
    private val _state = MutableStateFlow(InsightsState())
    val state: StateFlow<InsightsState> = _state

    init {
        viewModelScope.launch(Dispatchers.Default) {
            val zone = ZoneId.systemDefault()
            val now = System.currentTimeMillis()
            val day = 86_400_000L
            val firstYear = taste.firstPlayTs()?.let { java.time.Instant.ofEpochMilli(it).atZone(zone).year } ?: LocalDate.now().year
            val list = ArrayList<InsightRange>()
            list += InsightRange("7 days", now - 7 * day, now + day)
            list += InsightRange("30 days", now - 30 * day, now + day)
            for (y in LocalDate.now().year downTo firstYear) {
                list += InsightRange("$y", LocalDate.of(y, 1, 1).atStartOfDay(zone).toInstant().toEpochMilli(),
                    LocalDate.of(y + 1, 1, 1).atStartOfDay(zone).toInstant().toEpochMilli(), y)
            }
            list += InsightRange("All time", 0L, now + day)
            _state.value = _state.value.copy(ranges = list)
            select(1)
        }
    }

    fun select(index: Int) {
        val range = _state.value.ranges.getOrNull(index) ?: return
        _state.value = _state.value.copy(selected = index, loading = true)
        viewModelScope.launch(Dispatchers.Default) {
            val report = PlayStats.build(taste.plays(range.from, range.to), range.from, range.to, taste.artistsBefore(range.from))
            _state.value = _state.value.copy(report = report, loading = false)
        }
    }
}

internal fun formatListening(ms: Long): String {
    val m = ms / 60_000
    return when {
        m >= 60 * 24 -> "${m / (60 * 24)}d ${(m / 60) % 24}h"
        m >= 60 -> "${m / 60}h ${m % 60}m"
        else -> "${m}m"
    }
}

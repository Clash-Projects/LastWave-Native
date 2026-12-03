package com.lastwave.app.ui.stats

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lastwave.app.data.local.db.SongPlayStatsDao
import com.lastwave.app.data.taste.Baseline
import com.lastwave.app.data.taste.Detail
import com.lastwave.app.data.taste.PlayRow
import com.lastwave.app.data.taste.PlayStats
import com.lastwave.app.data.taste.StatsReport
import com.lastwave.app.data.taste.TasteEngine
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters
import java.time.temporal.WeekFields
import java.util.Locale
import javax.inject.Inject

/** A period to report on. [year] is set for calendar years (the future "year in review" picks one of these). */
data class InsightRange(val label: String, val from: Long, val to: Long, val year: Int? = null, val all: Boolean = false)

data class InsightsState(
    val ranges: List<InsightRange> = emptyList(),
    val selected: Int = 0,
    val report: StatsReport? = null,
    val loading: Boolean = true,
    val detail: Detail? = null,
    val trackedSince: String? = null,
)

/** What a tap on a number selects: which logged plays, and which older totals (if any). */
class DetailFilter(
    val rows: (PlayRow) -> Boolean, val base: ((Baseline) -> Boolean)? = null,
    val artistsOnly: Boolean = false, val byTime: Boolean = false,
)

@HiltViewModel
class InsightsViewModel @Inject constructor(
    private val taste: TasteEngine,
    private val songStats: SongPlayStatsDao,
) : ViewModel() {
    private val _state = MutableStateFlow(InsightsState())
    val state: StateFlow<InsightsState> = _state

    private var rows: List<PlayRow> = emptyList()
    private var baseline: List<Baseline> = emptyList()
    private var artLookup: Map<String, String> = emptyMap()

    init {
        viewModelScope.launch(Dispatchers.Default) {
            val zone = ZoneId.systemDefault()
            val today = LocalDate.now(zone)
            fun ms(d: LocalDate) = d.atStartOfDay(zone).toInstant().toEpochMilli()
            val tomorrow = ms(today.plusDays(1))
            val weekStart = today.with(TemporalAdjusters.previousOrSame(WeekFields.of(Locale.getDefault()).firstDayOfWeek))
            val first = taste.firstPlayTs()
            val firstYear = first?.let { java.time.Instant.ofEpochMilli(it).atZone(zone).year } ?: today.year
            val list = ArrayList<InsightRange>()
            // Same periods as the Listening Stats page, plus a single day.
            list += InsightRange("Day", ms(today), tomorrow)
            list += InsightRange("Week", ms(weekStart), tomorrow)
            list += InsightRange("Month", ms(today.withDayOfMonth(1)), tomorrow)
            list += InsightRange("Year", ms(LocalDate.of(today.year, 1, 1)), tomorrow, today.year)
            list += InsightRange("All Time", 0L, tomorrow, all = true)
            for (y in today.year - 1 downTo firstYear) {
                list += InsightRange("$y", ms(LocalDate.of(y, 1, 1)), ms(LocalDate.of(y + 1, 1, 1)), y)
            }
            // Older totals and cover art from the existing stats table.
            val entities = runCatching { songStats.getAll() }.getOrDefault(emptyList())
            artLookup = entities.mapNotNull { e -> e.artworkUrl?.takeIf { it.isNotBlank() }?.let { PlayStats.trackKeyOf(e.title, e.artist) to it } }.toMap()
            val all = taste.plays(0L, Long.MAX_VALUE)
            val loggedPlays = all.groupingBy { PlayStats.trackKeyOf(it.title, it.artist) }.eachCount()
            val loggedMs = HashMap<String, Long>(); val loggedSkips = HashMap<String, Int>()
            for (r in all) {
                val k = PlayStats.trackKeyOf(r.title, r.artist)
                loggedMs.merge(k, r.listenedMs, Long::plus)
                if (r.outcome == 0) loggedSkips.merge(k, 1, Int::plus)
            }
            baseline = entities.map { e ->
                val k = PlayStats.trackKeyOf(e.title, e.artist)
                Baseline(
                    e.title, e.artist, e.artworkUrl?.takeIf { it.isNotBlank() },
                    (e.playCount - (loggedPlays[k] ?: 0)).coerceAtLeast(0),
                    (e.totalPlayTimeMs - (loggedMs[k] ?: 0L)).coerceAtLeast(0L),
                    (e.skipCount - (loggedSkips[k] ?: 0)).coerceAtLeast(0),
                )
            }.filter { it.plays > 0 }
            val since = first?.let { java.time.Instant.ofEpochMilli(it).atZone(zone).toLocalDate().toString() }
            _state.value = _state.value.copy(ranges = list, trackedSince = since)
            select(1)
        }
    }

    private fun art(r: PlayRow): String? = r.artwork ?: artLookup[PlayStats.trackKeyOf(r.title, r.artist)]

    fun select(index: Int) {
        val range = _state.value.ranges.getOrNull(index) ?: return
        _state.value = _state.value.copy(selected = index, loading = true)
        viewModelScope.launch(Dispatchers.Default) {
            rows = taste.plays(range.from, range.to)
            val report = PlayStats.build(
                rows, range.from, range.to, taste.artistsBefore(range.from),
                baseline = if (range.all) baseline else emptyList(), art = ::art,
            )
            _state.value = _state.value.copy(report = report, loading = false, detail = null)
        }
    }

    /** Shows the songs and artists behind a tapped number. */
    fun open(title: String, filter: DetailFilter) {
        val range = _state.value.ranges.getOrNull(_state.value.selected) ?: return
        viewModelScope.launch(Dispatchers.Default) {
            val sel = rows.filter(filter.rows)
            val base = if (range.all && filter.base != null) baseline.filter(filter.base) else emptyList()
            val note = if (base.isNotEmpty()) "Includes ${base.sumOf { it.plays }} plays from before detailed logging started" else null
            _state.value = _state.value.copy(detail = PlayStats.detail(title, sel, base, ::art, note).copy(artistsOnly = filter.artistsOnly, byTime = filter.byTime))
        }
    }

    fun closeDetail() { _state.value = _state.value.copy(detail = null) }

    // Filters for the things on the page that can be tapped.
    fun everything() = DetailFilter({ true }, { true })
    fun skipped() = DetailFilter({ it.outcome == 0 }, { it.skips > 0 })
    fun hour(h: Int) = DetailFilter({ PlayStats.local(it).hour == h })
    fun weekday(d: Int) = DetailFilter({ PlayStats.local(it).dayOfWeek == DayOfWeek.of(d + 1) })
    fun month(m: Int) = DetailFilter({ PlayStats.local(it).monthValue == m + 1 })
    fun dayPart(p: com.lastwave.app.data.taste.DayPart) = DetailFilter({ com.lastwave.app.data.taste.DayPart.of(PlayStats.local(it).hour) == p })
    fun date(d: String) = DetailFilter({ PlayStats.local(it).toLocalDate().toString() == d })
    fun artist(name: String) = DetailFilter({ PlayStats.mainArtist(it.artist) == name }, { PlayStats.mainArtist(it.artist) == name })
    fun artistSkips(name: String) = DetailFilter({ it.outcome == 0 && PlayStats.mainArtist(it.artist) == name })
    fun genre(g: String) = DetailFilter({ g in it.genres })
    fun album(key: String) = DetailFilter({ it.album + "|" + PlayStats.mainArtist(it.artist) == key })
    fun song(key: String) = DetailFilter({ PlayStats.trackKeyOf(it.title, it.artist) == key }, { PlayStats.trackKeyOf(it.title, it.artist) == key })
    fun newArtists(names: Set<String>) = DetailFilter({ PlayStats.mainArtist(it.artist) in names }, artistsOnly = true)
    fun listening() = DetailFilter({ true }, { true }, byTime = true)
}

internal fun formatListening(ms: Long): String {
    val m = ms / 60_000
    return when {
        m >= 60 * 24 -> "${m / (60 * 24)}d ${(m / 60) % 24}h"
        m >= 60 -> "${m / 60}h ${m % 60}m"
        else -> "${m}m"
    }
}

package com.lastwave.app.data.taste

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Calendar
import java.util.Date

/** One logged play, as stored. */
class LogRow(
    val ts: Long, val title: String, val artist: String, val genres: List<String>, val listened: Long, val duration: Long,
    val outcome: Int, val returned: Boolean, val activity: String?, val hour: Int, val dow: Int,
) {
    val ratio: Float get() = if (duration > 0) (listened.toFloat() / duration).coerceIn(0f, 1f) else 0f
    val lead: String get() = TasteEngine.artistsOf(artist).firstOrNull().orEmpty()
    val part: DayPart get() = DayPart.of(hour)
    val skipped: Boolean get() = outcome == 0 && !returned
}

data class Count(val name: String, val plays: Int, val full: Int, val skips: Int, val key: String? = null)

data class Breakdown(
    val plays: Int, val full: Int, val partial: Int, val skips: Int, val minutes: Int, val avgCompletion: Int, val medianSkipSec: Int?,
    val genres: List<Count>, val artists: List<Count>, val tracks: List<Count>, val first: Long, val last: Long,
)

/** Everything behind the cards: built from the play log, so each card can show more when tapped. */
class Insights(val rows: List<LogRow>, private val forgotten: Set<String>, private val genreLabel: (String) -> String) {
    val weekday = IntArray(7)   // Monday first
    val hours = IntArray(24)

    init {
        for (r in rows) { weekday[(r.dow + 6) % 7]++; hours[r.hour]++ }
    }

    fun forPart(p: DayPart) = rows.filter { it.part == p }
    fun forActivity(id: String) = rows.filter { it.activity == id }
    fun forEntity(key: String): List<LogRow> {
        val name = key.substring(2)
        return if (key.startsWith("a:")) rows.filter { it.lead == name } else rows.filter { name in it.genres }
    }

    private fun counts(groups: Map<String, List<LogRow>>, top: Int, prefix: String?, label: (String) -> String): List<Count> =
        groups.map { (k, v) -> Count(label(k), v.size, v.count { it.outcome == 2 }, v.count { it.skipped }, prefix?.let { it + k }) }
            .sortedWith(compareByDescending<Count> { it.plays }.thenByDescending { it.full }).take(top)

    fun breakdown(sel: List<LogRow>, top: Int = 5): Breakdown {
        val skipSecs = sel.filter { it.skipped }.map { it.listened / 1000 }.sorted()
        val artists = sel.filter { it.lead.isNotBlank() && "a:${it.lead}" !in forgotten }.groupBy { it.lead }
        val genres = sel.flatMap { r -> r.genres.filter { "g:$it" !in forgotten }.map { it to r } }.groupBy({ it.first }, { it.second })
        val tracks = sel.groupBy { it.title.trim() + "\u0000" + it.artist.trim() }
        return Breakdown(
            plays = sel.size, full = sel.count { it.outcome == 2 }, partial = sel.count { it.outcome == 1 }, skips = sel.count { it.skipped },
            minutes = (sel.sumOf { it.listened } / 60_000L).toInt(),
            avgCompletion = if (sel.isEmpty()) 0 else (sel.map { it.ratio }.average() * 100).toInt(),
            medianSkipSec = skipSecs.getOrNull(skipSecs.size / 2)?.toInt(),
            genres = counts(genres, top, "g:") { pretty("g:$it") { g -> genreLabel(g) } },
            artists = counts(artists, top, "a:") { pretty("a:$it") { g -> genreLabel(g) } },
            tracks = counts(tracks, top, null) { k -> k.split('\u0000').let { "${it[0]} · ${it.getOrElse(1) { "" }}" } },
            first = sel.minOfOrNull { it.ts } ?: 0L, last = sel.maxOfOrNull { it.ts } ?: 0L,
        )
    }

    /** Plain-language lines for any slice of the log (a time of day, an activity, one artist or genre). */
    fun lines(sel: List<LogRow>, genres: Boolean = true, artists: Boolean = true, parts: Boolean = true): List<String> {
        if (sel.isEmpty()) return listOf("Nothing recorded yet.")
        val b = breakdown(sel)
        val out = ArrayList<String>()
        out += "${b.plays} play${if (b.plays == 1) "" else "s"}: ${b.full} finished, ${b.partial} part-way, ${b.skips} skipped"
        out += "Heard ${dur(b.minutes)} in total, on average ${b.avgCompletion}% of each song"
        b.medianSkipSec?.let { out += "When you skip it, it's usually after about ${it}s" }
        if (genres && b.genres.isNotEmpty()) out += "Top genres: " + b.genres.joinToString(", ") { "${it.name} (${it.plays})" }
        if (artists && b.artists.isNotEmpty()) out += "Top artists: " + b.artists.joinToString(", ") { "${it.name} (${it.plays})" }
        if (b.tracks.isNotEmpty()) out += "Most played: " + b.tracks.take(3).joinToString("; ") { "${it.name} (${it.plays}×)" }
        if (parts) {
            val byPart = sel.groupBy { it.part }.maxByOrNull { it.value.size }
            if (byPart != null && sel.size >= 4) out += "Mostly in the ${byPart.key.label.lowercase()} (${byPart.value.size} of ${sel.size})"
        }
        val df = DateFormat.getDateInstance(DateFormat.MEDIUM)
        out += "First ${df.format(Date(b.first))}, latest ${df.format(Date(b.last))}"
        return out
    }

    fun overview(): List<String> {
        if (rows.isEmpty()) return listOf("Nothing recorded yet.")
        val b = breakdown(rows)
        val days = ((rows.last().ts - rows.first().ts) / 86_400_000L).toInt() + 1
        val out = ArrayList<String>()
        out += "Heard ${dur(b.minutes)} across $days day${if (days == 1) "" else "s"} (about ${"%.1f".format(b.plays / days.toFloat())} plays a day)"
        out += "${pct(b.full, b.plays)}% finished, ${pct(b.partial, b.plays)}% part-way, ${pct(b.skips, b.plays)}% skipped"
        b.tracks.firstOrNull()?.let { out += "Most played: ${it.name} (${it.plays}×)" }
        return out
    }

    /** "Friday evenings" style summary of when you listen most. */
    fun busiest(): String {
        if (rows.size < 10) return "Not enough plays yet"
        val names = arrayOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday")
        val d = weekday.indices.maxByOrNull { weekday[it] } ?: 0
        val h = hours.indices.maxByOrNull { hours[it] } ?: 0
        return "${names[d]}s, around ${if (h % 12 == 0) 12 else h % 12} ${if (h < 12) "am" else "pm"}"
    }

    fun skipTable(): List<String> {
        val out = ArrayList<String>()
        for (p in DayPart.entries) {
            val r = forPart(p); if (r.size < 5) continue
            out += "${p.label}: ${pct(r.count { it.skipped }, r.size)}% skipped, ${pct(r.count { it.outcome == 2 }, r.size)}% finished"
        }
        return out
    }

    companion object {
        fun pct(a: Int, b: Int) = if (b == 0) 0 else a * 100 / b
        fun dur(min: Int) = if (min >= 60) "${min / 60} h ${min % 60} min" else "$min min"

        suspend fun load(t: TasteEngine): Insights = withContext(Dispatchers.IO) {
            val out = ArrayList<LogRow>()
            val cal = Calendar.getInstance()
            runCatching {
                t.insightDb().rawQuery(
                    "SELECT ts, title, artist, genres, listened, duration, outcome, returned, activity FROM plays WHERE ts >= ? ORDER BY ts DESC LIMIT 20000",
                    arrayOf(t.learnFromTs().toString()),
                ).use { c ->
                    while (c.moveToNext()) {
                        cal.timeInMillis = c.getLong(0)
                        out += LogRow(
                            c.getLong(0), c.getString(1).orEmpty(), c.getString(2).orEmpty(),
                            c.getString(3).orEmpty().split('|').filter { it.isNotBlank() }, c.getLong(4), c.getLong(5),
                            c.getInt(6), c.getInt(7) == 1, c.getString(8), cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.DAY_OF_WEEK) - 1,
                        )
                    }
                }
            }
            out.reverse()
            Insights(out, t.forgottenKeys()) { t.genreLabel(it) }
        }
    }
}

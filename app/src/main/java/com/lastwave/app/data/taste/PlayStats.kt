package com.lastwave.app.data.taste

import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit

/** One row of the play log. [tzMin] is the phone's UTC offset when it was played (null for older rows). */
data class PlayRow(
    val ts: Long, val key: String, val title: String, val artist: String, val album: String,
    val genres: List<String>, val listenedMs: Long, val durationMs: Long, val outcome: Int, val tzMin: Int?,
    val artwork: String? = null,
)

/** What the older stats table knows about a song from before the play log existed (no timestamps, only totals). */
data class Baseline(val title: String, val artist: String, val artwork: String?, val plays: Int, val ms: Long, val skips: Int)

enum class DayPart(val label: String, val hours: String) {
    MORNING("Morning", "5am–11am"), AFTERNOON("Afternoon", "11am–5pm"), EVENING("Evening", "5pm–10pm"), NIGHT("Night", "10pm–5am");

    companion object {
        fun of(hour: Int): DayPart = when (hour) {
            in 5..10 -> MORNING
            in 11..16 -> AFTERNOON
            in 17..21 -> EVENING
            else -> NIGHT
        }
    }
}

/** A ranked entry. [key] identifies it for tapping (track key, artist name, genre, album key). */
data class Ranked(val name: String, val sub: String, val ms: Long, val plays: Int, val art: String? = null, val key: String = "")

data class DayPartStats(val part: DayPart, val ms: Long, val topGenres: List<String>, val topArtist: String?)

/** The songs and artists behind a number the user tapped. */
data class Detail(
    val title: String, val totalMs: Long, val plays: Int, val songs: List<Ranked>, val artists: List<Ranked>,
    val note: String? = null, val artistsOnly: Boolean = false, val byTime: Boolean = false,
)

/**
 * Everything the stats pages and a future "year in review" need, for any period. Built from the raw play log by
 * [PlayStats.build], so a year in review is just a report over a calendar year plus nicer presentation.
 */
data class StatsReport(
    val from: Long, val to: Long,
    val totalMs: Long, val plays: Int, val completed: Int, val skipped: Int,
    val distinctArtists: Int, val distinctTracks: Int, val newArtists: Int, val newArtistNames: Set<String>,
    val hourMs: List<Long>,              // 24 entries, local hour
    val weekdayMs: List<Long>,           // 7 entries, Monday first
    val monthMs: List<Long>,             // 12 entries, January first
    val dayParts: List<DayPartStats>,
    val topArtistByHour: List<Ranked?>,  // 24 entries
    val topGenres: List<Ranked>, val topArtists: List<Ranked>, val topTracks: List<Ranked>, val topAlbums: List<Ranked>,
    val mostSkipped: List<Ranked>,       // plays = skip count, ms = total listened
    val activeDays: Int, val longestStreakDays: Int, val busiestDay: String?, val busiestDayMs: Long,
    val peakPart: DayPart?,
) {
    val skipRate: Int get() = if (plays == 0) 0 else (skipped * 100f / plays).toInt()
}

object PlayStats {
    private val splitter = Regex(",|&| feat\\.? | ft\\.? ", RegexOption.IGNORE_CASE)

    /** The main artist as written, e.g. "Daft Punk, Pharrell" -> "Daft Punk". */
    fun mainArtist(raw: String): String = raw.split(splitter).firstOrNull()?.trim().orEmpty().ifBlank { raw.trim() }

    fun trackKeyOf(title: String, artist: String) = TasteEngine.norm(title) + "|" + TasteEngine.norm(mainArtist(artist))

    fun local(r: PlayRow): OffsetDateTime = Instant.ofEpochMilli(r.ts).atOffset(
        ZoneOffset.ofTotalSeconds((r.tzMin ?: (java.util.TimeZone.getDefault().getOffset(r.ts) / 60_000)) * 60),
    )

    fun build(
        rows: List<PlayRow>, from: Long, to: Long, artistsBefore: Set<String>,
        baseline: List<Baseline> = emptyList(), art: (PlayRow) -> String? = { it.artwork }, top: Int = 25,
    ): StatsReport {
        val hour = LongArray(24); val weekday = LongArray(7); val month = LongArray(12)
        val partMs = HashMap<DayPart, Long>()
        val partGenre = HashMap<DayPart, HashMap<String, Long>>()
        val partArtist = HashMap<DayPart, HashMap<String, Long>>()
        val hourArtist = Array(24) { HashMap<String, Long>() }
        val genreMs = HashMap<String, Long>(); val genrePlays = HashMap<String, Int>(); val genreArt = HashMap<String, String>()
        val artistMs = HashMap<String, Long>(); val artistPlays = HashMap<String, Int>(); val artistArt = HashMap<String, String>()
        val trackMs = HashMap<String, Long>(); val trackPlays = HashMap<String, Int>()
        val trackInfo = HashMap<String, Pair<String, String>>(); val trackArt = HashMap<String, String>()
        val albumMs = HashMap<String, Long>(); val albumPlays = HashMap<String, Int>()
        val albumInfo = HashMap<String, Pair<String, String>>(); val albumArt = HashMap<String, String>()
        val skipCount = HashMap<String, Int>(); val skipMs = HashMap<String, Long>(); val skipArt = HashMap<String, String>()
        val dayMs = HashMap<LocalDate, Long>()
        var total = 0L; var completed = 0; var skipped = 0; var plays = rows.size
        val seenArtists = HashSet<String>(); val seenTracks = HashSet<String>()
        val newArtists = HashSet<String>(); val newNames = HashSet<String>()

        for (r in rows) {
            val t = local(r)
            val ms = r.listenedMs.coerceAtLeast(0L)
            val a = art(r)
            total += ms
            if (r.outcome == 2) completed++
            if (r.outcome == 0) skipped++
            val h = t.hour
            hour[h] += ms; weekday[t.dayOfWeek.value - 1] += ms; month[t.monthValue - 1] += ms
            dayMs.merge(t.toLocalDate(), ms, Long::plus)
            val part = DayPart.of(h)
            partMs.merge(part, ms, Long::plus)

            val artist = mainArtist(r.artist)
            val artistKey = TasteEngine.artistsOf(r.artist).firstOrNull() ?: artist.lowercase()
            if (artist.isNotBlank()) {
                artistMs.merge(artist, ms, Long::plus); artistPlays.merge(artist, 1, Int::plus)
                if (a != null) artistArt[artist] = a
                partArtist.getOrPut(part) { HashMap() }.merge(artist, ms, Long::plus)
                hourArtist[h].merge(artist, ms, Long::plus)
                seenArtists += artistKey
                if (artistKey !in artistsBefore) { newArtists += artistKey; newNames += artist }
                if (r.outcome == 0) { skipCount.merge(artist, 1, Int::plus); skipMs.merge(artist, ms, Long::plus); if (a != null) skipArt[artist] = a }
            }
            val tk = trackKeyOf(r.title, r.artist)
            seenTracks += tk
            trackMs.merge(tk, ms, Long::plus); trackPlays.merge(tk, 1, Int::plus)
            trackInfo.putIfAbsent(tk, r.title to artist)
            if (a != null) trackArt[tk] = a
            if (r.album.isNotBlank()) {
                val ak = r.album + "|" + artist
                albumMs.merge(ak, ms, Long::plus); albumPlays.merge(ak, 1, Int::plus)
                albumInfo.putIfAbsent(ak, r.album to artist)
                if (a != null) albumArt[ak] = a
            }
            if (r.genres.isNotEmpty()) {
                val share = ms / r.genres.size
                for (g in r.genres) {
                    genreMs.merge(g, share, Long::plus); genrePlays.merge(g, 1, Int::plus)
                    partGenre.getOrPut(part) { HashMap() }.merge(g, share, Long::plus)
                    if (a != null) genreArt[g] = a
                }
            }
        }

        // Older plays that only exist as totals in the existing stats table (all-time view only).
        for (b in baseline) {
            if (b.plays <= 0) continue
            val artist = mainArtist(b.artist)
            val tk = trackKeyOf(b.title, b.artist)
            total += b.ms; plays += b.plays; skipped += b.skips; completed += (b.plays - b.skips).coerceAtLeast(0)
            trackMs.merge(tk, b.ms, Long::plus); trackPlays.merge(tk, b.plays, Int::plus)
            trackInfo.putIfAbsent(tk, b.title to artist)
            if (b.artwork != null) trackArt.putIfAbsent(tk, b.artwork)
            seenTracks += tk
            if (artist.isNotBlank()) {
                artistMs.merge(artist, b.ms, Long::plus); artistPlays.merge(artist, b.plays, Int::plus)
                if (b.artwork != null) artistArt.putIfAbsent(artist, b.artwork)
                seenArtists += TasteEngine.artistsOf(b.artist).firstOrNull() ?: artist.lowercase()
            }
        }

        fun ranked(ms: Map<String, Long>, plays: Map<String, Int>, art: Map<String, String>, info: (String) -> Pair<String, String>) =
            ms.entries.sortedByDescending { it.value }.take(top).map { (k, v) -> val (n, s) = info(k); Ranked(n, s, v, plays[k] ?: 0, art[k], k) }

        // listening streak: consecutive local days with any listening
        val days = dayMs.keys.sorted()
        var best = 0; var run = 0; var prev: LocalDate? = null
        for (d in days) {
            run = if (prev != null && ChronoUnit.DAYS.between(prev, d) == 1L) run + 1 else 1
            if (run > best) best = run
            prev = d
        }
        val busiest = dayMs.maxByOrNull { it.value }
        val parts = DayPart.entries.map { p ->
            DayPartStats(
                p, partMs[p] ?: 0L,
                partGenre[p].orEmpty().entries.sortedByDescending { it.value }.take(3).map { it.key },
                partArtist[p].orEmpty().maxByOrNull { it.value }?.key,
            )
        }
        return StatsReport(
            from, to, total, plays, completed, skipped, seenArtists.size, seenTracks.size, newArtists.size, newNames,
            hour.toList(), weekday.toList(), month.toList(), parts,
            hourArtist.map { m -> m.maxByOrNull { it.value }?.let { Ranked(it.key, "", it.value, 0) } },
            ranked(genreMs, genrePlays, genreArt) { it to "" },
            ranked(artistMs, artistPlays, artistArt) { it to "" },
            ranked(trackMs, trackPlays, trackArt) { trackInfo[it] ?: (it to "") },
            ranked(albumMs, albumPlays, albumArt) { albumInfo[it] ?: (it to "") },
            skipCount.entries.filter { it.value >= 2 }.sortedByDescending { it.value }.take(5)
                .map { Ranked(it.key, "", skipMs[it.key] ?: 0L, it.value, skipArt[it.key], it.key) },
            dayMs.size, best, busiest?.key?.toString(), busiest?.value ?: 0L,
            parts.filter { it.ms > 0 }.maxByOrNull { it.ms }?.part,
        )
    }

    /** The songs and artists behind a tapped number: [rows] already filtered, plus matching older totals. */
    fun detail(title: String, rows: List<PlayRow>, baseline: List<Baseline>, art: (PlayRow) -> String?, note: String? = null): Detail {
        val r = build(rows, 0L, 0L, emptySet(), baseline, art, top = 30)
        return Detail(title, r.totalMs, r.plays, r.topTracks, r.topArtists, note)
    }
}

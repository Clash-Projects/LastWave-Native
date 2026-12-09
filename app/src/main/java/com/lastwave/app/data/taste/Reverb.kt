package com.lastwave.app.data.taste

import android.content.Context
import com.lastwave.app.data.stats.PlayHistory
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale

/**
 * Reverb: your year in sound, as a swipeable story of the current calendar year. Built only from the play history you already
 * have (ListenBrainz and this phone), so it costs no data. Cards that have nothing honest to say are left out.
 */
object Reverb {
    class Row(val left: String, val right: String)
    class Card(
        val a: Long, val b: Long, val eyebrow: String, val big: String, val line: String = "",
        val rows: List<Row> = emptyList(), val cover: String? = null, val bars: List<Float> = emptyList(), val barLabels: List<String> = emptyList(),
        /** A song from your own library that fits this card; it plays quietly behind it. */
        val song: Song? = null,
    )
    class Song(val title: String, val artist: String)
    class Story(val year: Int, val cards: List<Card>, val topSongs: List<Song>, val summary: String, val share: Card)

    @EntryPoint @InstallIn(SingletonComponent::class)
    interface E { fun history(): PlayHistory; fun taste(): TasteEngine }

    private class P(val ts: Long, val title: String, val artist: String, val album: String, val cover: String?, val key: String, val listened: Long)

    private val PAL = listOf(
        0xFF2B1B7A to 0xFFF107A3, 0xFF0F766E to 0xFF3A7BD5, 0xFFB4235A to 0xFFFF8A5B, 0xFF1B2A6B to 0xFF7B2FF7,
        0xFF14532D to 0xFF2EC4B6, 0xFF7A1B4B to 0xFF5B6BA8, 0xFFFF512F to 0xFFDD2476, 0xFF232B6B to 0xFFB620E0,
    )

    private fun n(i: Int) = java.text.NumberFormat.getIntegerInstance().format(i)
    private fun plural(x: Int, w: String) = "${n(x)} $w${if (x == 1) "" else "s"}"

    /** Reverb arrives with the big ones: all of December, and January for the year that just ended. */
    fun visible(today: LocalDate = LocalDate.now()) = today.monthValue == 12 || today.monthValue == 1
    fun year(today: LocalDate = LocalDate.now()) = if (today.monthValue == 1) today.year - 1 else today.year

    fun build(c: Context, year: Int = year()): Story? {
        val e = runCatching { EntryPointAccessors.fromApplication(c.applicationContext, E::class.java) }.getOrNull() ?: return null
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val start = LocalDate.of(year, 1, 1).atStartOfDay(zone).toInstant().toEpochMilli()
        val end = LocalDate.of(year + 1, 1, 1).atStartOfDay(zone).toInstant().toEpochMilli()
        val now = System.currentTimeMillis()
        fun day(ts: Long) = Instant.ofEpochMilli(ts).atZone(zone).toLocalDate()
        fun art(p: P) = PlayStats.mainArtist(p.artist)
        fun anorm(p: P) = TasteEngine.norm(art(p))
        fun dateText(d: LocalDate) = "${d.dayOfMonth} ${d.month.getDisplayName(TextStyle.FULL, Locale.getDefault())}"

        // One list of plays: ListenBrainz history, plus anything only this phone logged.
        val all = ArrayList<P>(); val byKey = HashMap<String, MutableList<Long>>()
        for (p in e.history().all()) {
            if (p.title.isBlank()) continue
            val k = PlayStats.trackKeyOf(p.title, p.artist)
            all += P(p.ts, p.title, p.artist, p.album.orEmpty(), p.cover, k, 0L); byKey.getOrPut(k) { ArrayList() } += p.ts
        }
        val tasteRows = e.taste().plays(0L, now)
        for (r in tasteRows) {
            if (r.title.isBlank()) continue
            val k = PlayStats.trackKeyOf(r.title, r.artist)
            if (byKey[k]?.any { Math.abs(it - r.ts) < 600_000L } == true) continue
            all += P(r.ts, r.title, r.artist, r.album, r.artwork, k, r.listenedMs)
        }
        val yp = all.filter { it.ts in start until end }.sortedBy { it.ts }
        if (yp.size < 30) return null

        val cards = ArrayList<Card>()
        var ci = 0
        fun add(eyebrow: String, big: String, line: String = "", rows: List<Row> = emptyList(), cover: String? = null, bars: List<Float> = emptyList(), labels: List<String> = emptyList(), song: Song? = null) {
            val (a, b) = PAL[ci++ % PAL.size]; cards += Card(a, b, eyebrow, big, line, rows, cover, bars, labels, song)
        }

        fun songOf(p: P) = Song(p.title, art(p))
        fun topOf(v: List<P>) = v.groupBy { it.key }.maxByOrNull { it.value.size }?.value?.get(0)?.let { songOf(it) }
        // --- totals
        val ms = yp.sumOf { if (it.listened > 0) minOf(it.listened, 600_000L) else 210_000L }
        val hours = ms / 3_600_000.0
        val songs = yp.map { it.key }.distinct().size
        val artists = yp.map { anorm(it) }.distinct().size
        add("REVERB $year", "REVERB", "Your $year in sound. Swipe or tap to begin.", song = yp.groupBy { it.key }.maxByOrNull { it.value.size }?.value?.get(0)?.let { songOf(it) })
        add("YOU LISTENED FOR", "${n(hours.toInt())} hours", if (hours >= 48) "That's ${"%.1f".format(hours / 24)} whole days of music." else "That's ${"%.1f".format(ms / 60_000.0 / 60)} hours with your headphones on.")
        add("YOU PRESSED PLAY", n(yp.size), "${plural(songs, "different song")} from ${plural(artists, "artist")}. Roughly ${plural(yp.size / 12, "album")} start to finish.")

        // --- tops
        val byArtist = yp.groupBy { anorm(it) }.entries.sortedByDescending { it.value.size }
        byArtist.firstOrNull()?.let { (_, v) ->
            add("YOUR #1 ARTIST", art(v[0]), "${plural(v.size, "play")}. About ${"%.0f".format(v.size * 3.5 / 60)} hours with them.", cover = v.firstNotNullOfOrNull { it.cover }, song = topOf(v))
        }
        add("YOUR TOP ARTISTS", "The usual suspects", "", byArtist.take(5).mapIndexed { i, (_, v) -> Row("${i + 1}  ${art(v[0])}", "${v.size}") }, song = byArtist.getOrNull(1)?.value?.let { topOf(it) })
        val bySong = yp.groupBy { it.key }.entries.sortedByDescending { it.value.size }
        bySong.firstOrNull()?.let { (_, v) ->
            val bestDay = v.groupBy { day(it.ts) }.maxByOrNull { it.value.size }!!
            add("YOUR #1 SONG", v[0].title, "${art(v[0])} · ${plural(v.size, "play")}" + if (bestDay.value.size >= 3) "\nYour best day with it: ${dateText(bestDay.key)}, ${bestDay.value.size} times." else "", cover = v.firstNotNullOfOrNull { it.cover }, song = songOf(v[0]))
        }
        add("YOUR TOP SONGS", "On repeat", "", bySong.take(5).mapIndexed { i, (_, v) -> Row("${i + 1}  ${v[0].title}", "${v.size}") }, song = bySong.getOrNull(1)?.value?.get(0)?.let { songOf(it) })
        val albums = yp.filter { it.album.isNotBlank() }.groupBy { TasteEngine.norm(it.album) + "|" + anorm(it) }.entries.sortedByDescending { it.value.size }
        if (albums.size >= 3) add("YOUR TOP ALBUMS", "Front to back", "", albums.take(5).mapIndexed { i, (_, v) -> Row("${i + 1}  ${v[0].album}", "${v.size}") })
        val genres = tasteRows.filter { it.ts in start until end }.flatMap { it.genres }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }
        if (genres.size >= 3 && genres[0].value >= 20) add("YOUR SOUND", genres[0].key.replaceFirstChar { it.uppercase() }, "Then ${genres.drop(1).take(3).joinToString(", ") { it.key }}.")

        // --- first of the year
        yp.first().let { f -> add("FIRST SONG OF $year", f.title, "${art(f)}\n${dateText(day(f.ts))} — how it all started.", cover = f.cover, song = songOf(f)) }

        // --- new and old (only when the history goes back before this year)
        val firstSeen = HashMap<String, Long>()
        all.forEach { p -> val k = anorm(p); if ((firstSeen[k] ?: Long.MAX_VALUE) > p.ts) firstSeen[k] = p.ts }
        val oldest = all.minOf { it.ts }
        if (oldest < start - 60L * 86_400_000L) {
            val fresh = byArtist.filter { (k, v) -> (firstSeen[k] ?: 0L) in start until end && v.size >= 3 }
            if (fresh.isNotEmpty()) add(
                "NEW TO YOU", plural(fresh.size, "new artist"), "that you actually kept playing. Your best find:",
                fresh.take(4).mapIndexed { i, (_, v) -> Row("${i + 1}  ${art(v[0])}", "${v.size}") }, song = topOf(fresh[0].value),
            )
            // Greatest find: a song you met this year and played the most since.
            val songFirst = HashMap<String, Long>()
            all.forEach { p -> if ((songFirst[p.key] ?: Long.MAX_VALUE) > p.ts) songFirst[p.key] = p.ts }
            bySong.filter { (k, v) -> (songFirst[k] ?: 0L) in start until end && v.size >= 5 }.maxByOrNull { it.value.size }?.let { (k, v) ->
                val d0 = songFirst[k]!!
                val week = v.count { it.ts < d0 + 7 * 86_400_000L }
                add("YOUR GREATEST FIND", v[0].title, "${art(v[0])}\nYou found it on ${dateText(day(d0))}. ${plural(v.size, "play")} since" + (if (week >= 3) ", $week in the first week alone." else "."), cover = v.firstNotNullOfOrNull { it.cover }, song = songOf(v[0]))
            }
            byArtist.filter { (k, v) -> (firstSeen[k] ?: start) < start - 365L * 86_400_000L && v.size >= 10 }
                .minByOrNull { firstSeen[it.key] ?: Long.MAX_VALUE }?.let { (k, v) ->
                    val since = day(firstSeen[k]!!)
                    add("YOUR OLDEST FRIEND", art(v[0]), "In your listening since ${since.month.getDisplayName(TextStyle.FULL, Locale.getDefault())} ${since.year}, and still ${plural(v.size, "play")} this year.", cover = v.firstNotNullOfOrNull { it.cover }, song = topOf(v))
                }
        }

        // --- skips
        val skipped = tasteRows.filter { it.ts in start until end }.groupBy { it.key }.entries
            .map { (_, v) -> Triple(v[0], v.count { it.outcome == 0 }, v.count { it.outcome == 2 }) }.filter { it.second >= 3 }.sortedByDescending { it.second }
        skipped.firstOrNull()?.let { (r, sk, full) ->
            add("MOST SKIPPED", r.title, "${r.artist}\nYou skipped it ${plural(sk, "time")} and let it finish ${plural(full, "time")}.", skipped.drop(1).take(3).map { Row(it.first.title, "${it.second}×") })
        }

        // --- when
        val hourCount = IntArray(24); yp.forEach { hourCount[Instant.ofEpochMilli(it.ts).atZone(zone).hour]++ }
        val peak = hourCount.indices.maxByOrNull { hourCount[it] }!!
        val share = { hs: List<Int> -> hs.sumOf { hourCount[it] }.toDouble() / yp.size }
        val groups = listOf("Night owl" to (listOf(22, 23, 0, 1, 2, 3, 4)), "Early bird" to listOf(5, 6, 7, 8, 9), "Daytime listener" to (10..17).toList(), "Evening person" to listOf(18, 19, 20, 21))
        val persona = groups.maxByOrNull { share(it.second) / it.second.size }!!
        val hr = { h: Int -> (if (h % 12 == 0) 12 else h % 12).toString() + if (h < 12) " am" else " pm" }
        val mx = hourCount.max().toFloat().coerceAtLeast(1f)
        add("YOU ARE A", persona.first, "Your peak hour is ${hr(peak)}.", bars = hourCount.map { it / mx }, labels = List(24) { if (it % 6 == 0) hr(it) else "" })

        val perDay = yp.groupBy { day(it.ts) }
        perDay.maxByOrNull { it.value.size }?.let { (d, v) ->
            val top = v.groupBy { anorm(it) }.maxByOrNull { it.value.size }!!.value[0]
            add("YOUR BIGGEST DAY", dateText(d), "${plural(v.size, "play")}, and ${art(top)} led the way.")
        }
        val dates = perDay.keys.sorted()
        var best = 1; var run = 1
        for (i in 1 until dates.size) { run = if (dates[i] == dates[i - 1].plusDays(1)) run + 1 else 1; if (run > best) best = run }
        add("YOUR LONGEST STREAK", plural(best, "day"), "in a row with music. You listened on ${plural(dates.size, "day")} out of ${if (year == today.year) today.dayOfYear else LocalDate.of(year, 12, 31).dayOfYear}${if (year == today.year) " so far" else ""}.")
        val wd = yp.groupBy { day(it.ts).dayOfWeek }.mapValues { it.value.size }
        wd.maxByOrNull { it.value }?.let { (d, cnt) ->
            val quiet = wd.minByOrNull { it.value }!!
            add("YOUR DAY", d.getDisplayName(TextStyle.FULL, Locale.getDefault()) + "s", "${cnt * 100 / yp.size}% of your plays. ${quiet.key.getDisplayName(TextStyle.FULL, Locale.getDefault())}s were the quietest.",
                bars = DayOfWeek.values().map { (wd[it] ?: 0) / cnt.toFloat() }, labels = DayOfWeek.values().map { it.getDisplayName(TextStyle.NARROW, Locale.getDefault()) })
        }

        // --- fun
        yp.groupBy { it.key to day(it.ts) }.maxByOrNull { it.value.size }?.takeIf { it.value.size >= 4 }?.let { (k, v) ->
            add("REPLAY RECORD", "${v.size}×", "${v[0].title} on ${dateText(k.second)}, in one day. No judgement.", song = songOf(v[0]))
        }
        val top10 = byArtist.take(10).sumOf { it.value.size } * 100 / yp.size
        add(if (top10 >= 50) "LOYALIST" else "EXPLORER", "$top10%", if (top10 >= 50) "of your plays went to just 10 artists. You know what you like." else "of your plays were your top 10 artists. The rest was wide open.")
        val moods = JwMood.all(c).filter { it.ts in start until end }
        if (moods.size >= 5) moods.groupBy { it.mood }.maxByOrNull { it.value.size }?.let { (id, v) ->
            JwMood.mood(id)?.let { add("YOUR MOOD", "${it.emoji} ${it.label}", "was your most logged mood, ${plural(v.size, "time")} out of ${plural(moods.size, "check-in")}.") }
        }

        val tops = bySong.take(10).map { Song(it.value[0].title, art(it.value[0])) }
        val summary = "My $year in sound (Reverb): ${n(hours.toInt())} hours, ${n(yp.size)} plays. " +
            "Top artist: ${byArtist.firstOrNull()?.value?.get(0)?.let { art(it) } ?: "-"}. Top song: ${tops.firstOrNull()?.title ?: "-"}."
        add("THAT'S A WRAP", "$year", "See you next year.")
        val shareCard = Card(PAL[0].first, PAL[0].second, "REVERB $year", "${n(hours.toInt())} hours", "${n(yp.size)} plays · ${plural(artists, "artist")}\nTop artist: ${byArtist.firstOrNull()?.value?.get(0)?.let { art(it) } ?: "-"}",
            bySong.take(5).mapIndexed { i, (_, v) -> Row("${i + 1}  ${v[0].title}", "${v.size}") })
        return Story(year, cards, tops, summary, shareCard)
    }
}

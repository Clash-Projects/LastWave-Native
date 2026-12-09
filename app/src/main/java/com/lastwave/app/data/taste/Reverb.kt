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
 * Reverb: your year in sound, as a swipeable story. Built only from the play history you already have (ListenBrainz and this
 * phone), so it costs no data. Cards that have nothing honest to say are left out.
 */
object Reverb {
    enum class Kind { INTRO, STAT, RING, COUNTDOWN, GUESS, RECORD, CLOCK, HEAT, BUBBLES, WRAP }
    enum class Bg { ORBS, STRIPES, RINGS, WAVES, STARS, GRID, BEAMS }

    class Row(val left: String, val right: String)
    class Song(val title: String, val artist: String)

    /**
     * [rows]/[covers]: for COUNTDOWN, #1 first. For GUESS the options in shown order, [answer] being the right one.
     * [bars]: CLOCK 24 hours, HEAT 12x31 days (-1 = no such day), BUBBLES relative sizes. [share] is what the share button draws instead.
     */
    class Card(
        val kind: Kind, val bg: Bg, val font: Int, val a: Long, val b: Long, val eyebrow: String, val big: String, val line: String = "",
        val rows: List<Row> = emptyList(), val covers: List<String?> = emptyList(), val cover: String? = null,
        val bars: List<Float> = emptyList(), val barLabels: List<String> = emptyList(), val song: Song? = null,
        val answer: Int = 0, val frac: Float = 1f, val share: Card? = null,
        /** Show artist pictures (looked up by name) instead of cover art. */
        val artists: Boolean = false,
    )

    class Story(val year: Int, val cards: List<Card>, val topSongs: List<Song>, val summary: String, val share: Card)

    @EntryPoint @InstallIn(SingletonComponent::class)
    interface E { fun history(): PlayHistory; fun taste(): TasteEngine }

    private class P(val ts: Long, val title: String, val artist: String, val album: String, val cover: String?, val key: String, val listened: Long)

    private val PAL = listOf(
        0xFF2B1B7A to 0xFFF107A3, 0xFF0F766E to 0xFF3A7BD5, 0xFFB4235A to 0xFFFF8A5B, 0xFF1B2A6B to 0xFF7B2FF7,
        0xFF14532D to 0xFF2EC4B6, 0xFF7A1B4B to 0xFF5B6BA8, 0xFFFF512F to 0xFFDD2476, 0xFF232B6B to 0xFFB620E0,
        0xFF0B3D91 to 0xFF00C6FF, 0xFF42275A to 0xFF734B6D, 0xFF134E5E to 0xFF71B280, 0xFF8E2DE2 to 0xFF4A00E0,
    )
    private val BGS = Bg.values()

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
        fun add(
            kind: Kind, eyebrow: String, big: String, line: String = "", font: Int = 0, bg: Bg? = null,
            rows: List<Row> = emptyList(), covers: List<String?> = emptyList(), cover: String? = null,
            bars: List<Float> = emptyList(), labels: List<String> = emptyList(), song: Song? = null,
            answer: Int = 0, frac: Float = 1f, share: Card? = null, artists: Boolean = false,
        ) {
            val (a, b) = PAL[ci % PAL.size]
            cards += Card(kind, bg ?: BGS[ci % BGS.size], font, a, b, eyebrow, big, line, rows, covers, cover, bars, labels, song, answer, frac, share, artists)
            ci++
        }
        fun plain(eyebrow: String, big: String, line: String = "", rows: List<Row> = emptyList(), bars: List<Float> = emptyList(), labels: List<String> = emptyList(), pal: Int = ci): Card {
            val (a, b) = PAL[pal % PAL.size]; return Card(Kind.STAT, Bg.ORBS, 0, a, b, eyebrow, big, line, rows, bars = bars, barLabels = labels)
        }
        fun songOf(p: P) = Song(p.title, art(p))
        fun topOf(v: List<P>) = v.groupBy { it.key }.maxByOrNull { it.value.size }?.value?.get(0)?.let { songOf(it) }

        // --- opening
        val ms = yp.sumOf { if (it.listened > 0) minOf(it.listened, 600_000L) else 210_000L }
        val hours = ms / 3_600_000.0
        val songs = yp.map { it.key }.distinct().size
        val artists = yp.map { anorm(it) }.distinct().size
        val byArtist = yp.groupBy { anorm(it) }.entries.sortedByDescending { it.value.size }
        val bySong = yp.groupBy { it.key }.entries.sortedByDescending { it.value.size }
        add(Kind.INTRO, "REVERB $year", "REVERB", "Your $year in sound.", bg = Bg.BEAMS, song = bySong.firstOrNull()?.value?.get(0)?.let { songOf(it) },
            covers = bySong.take(12).map { (_, v) -> v.firstNotNullOfOrNull { it.cover } }, share = plain("REVERB $year", "REVERB", "My year in sound"))
        add(Kind.RING, "YOU LISTENED FOR", "${n(hours.toInt())} hours",
            if (hours >= 48) "That's ${"%.1f".format(hours / 24)} whole days of music. Nonstop." else "Headphones on, world off.", bg = Bg.WAVES)
        add(Kind.STAT, "YOU PRESSED PLAY", n(yp.size), "${plural(songs, "different song")} from ${plural(artists, "artist")}.\nRoughly ${plural(yp.size / 12, "album")}, start to finish.", font = 2, bg = Bg.STRIPES)

        // --- artists: guess, then the countdown
        if (byArtist.size >= 5) {
            val top3 = byArtist.take(3)
            val order = listOf(0, 1, 2).shuffled(kotlin.random.Random(year))
            val shown = order.map { top3[it] }
            val answer = order.indexOf(0)
            add(Kind.GUESS, "PLAY ALONG", "Which of these was your #1 artist?", "", font = 1, bg = Bg.RINGS,
                rows = shown.map { (_, v) -> Row(art(v[0]), plural(v.size, "play")) }, covers = shown.map { (_, v) -> v.firstNotNullOfOrNull { it.cover } }, answer = answer, artists = true,
                song = topOf(top3[0].value), share = plain("YOUR #1 ARTIST", art(top3[0].value[0]), plural(top3[0].value.size, "play")))
            val five = byArtist.take(5)
            add(Kind.COUNTDOWN, "YOUR TOP ARTISTS", "Counting down", "", font = 2, bg = Bg.BEAMS,
                rows = five.map { (_, v) -> Row(art(v[0]), plural(v.size, "play")) }, covers = five.map { (_, v) -> v.firstNotNullOfOrNull { it.cover } }, artists = true,
                song = topOf(five[0].value),
                share = plain("YOUR TOP ARTISTS", art(five[0].value[0]), "", five.mapIndexed { i, (_, v) -> Row("${i + 1}  ${art(v[0])}", "${v.size}") }))
        }

        // --- songs: countdown, then the deep dive on #1
        if (bySong.size >= 5) {
            val five = bySong.take(5)
            add(Kind.COUNTDOWN, "YOUR TOP SONGS", "On repeat", "", font = 1, bg = Bg.RINGS,
                rows = five.map { (_, v) -> Row(v[0].title, "${art(v[0])} · ${v.size}×") }, covers = five.map { (_, v) -> v.firstNotNullOfOrNull { it.cover } },
                song = songOf(five[1].value[0]),
                share = plain("YOUR TOP SONGS", five[0].value[0].title, "", five.mapIndexed { i, (_, v) -> Row("${i + 1}  ${v[0].title}", "${v.size}") }))
        }
        bySong.firstOrNull()?.let { (_, v) ->
            val bestDay = v.groupBy { day(it.ts) }.maxByOrNull { it.value.size }!!
            add(Kind.RECORD, "YOU AND YOUR #1 SONG", v[0].title, "${art(v[0])}\n${plural(v.size, "play")}" + if (bestDay.value.size >= 3) "\nBest day: ${dateText(bestDay.key)}, ${bestDay.value.size} times." else "",
                font = 1, bg = Bg.GRID, cover = v.firstNotNullOfOrNull { it.cover }, song = songOf(v[0]))
        }

        // --- your sound: bubbles
        val genres = tasteRows.filter { it.ts in start until end }.flatMap { it.genres }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }
        val bubbles = if (genres.size >= 4 && genres[0].value >= 20) genres.take(7).map { it.key.replaceFirstChar { c -> c.uppercase() } to it.value }
        else byArtist.take(7).map { art(it.value[0]) to it.value.size }
        if (bubbles.size >= 4) {
            val mx = bubbles.maxOf { it.second }.toFloat()
            add(Kind.BUBBLES, if (genres.size >= 4 && genres[0].value >= 20) "YOUR SOUND" else "YOUR CIRCLE", bubbles[0].first,
                "is the biggest bubble.", font = 3, bg = Bg.WAVES,
                rows = bubbles.map { Row(it.first, "${it.second}") }, bars = bubbles.map { Math.sqrt(it.second / mx.toDouble()).toFloat() },
                share = plain("YOUR SOUND", bubbles[0].first, "Then " + bubbles.drop(1).take(3).joinToString(", ") { it.first } + "."))
        }
        val albums = yp.filter { it.album.isNotBlank() }.groupBy { TasteEngine.norm(it.album) + "|" + anorm(it) }.entries.sortedByDescending { it.value.size }
        if (albums.size >= 3) add(Kind.STAT, "YOUR TOP ALBUMS", "Front to back", "", font = 1, bg = Bg.STRIPES, rows = albums.take(5).mapIndexed { i, (_, v) -> Row("${i + 1}  ${v[0].album}", "${v.size}") })

        // --- first of the year
        yp.first().let { f -> add(Kind.RECORD, "FIRST SONG OF $year", f.title, "${art(f)}\n${dateText(day(f.ts))}: how it all started.", font = 3, bg = Bg.STARS, cover = f.cover, song = songOf(f)) }

        // --- new and old (only when the history goes back before this year)
        val firstSeen = HashMap<String, Long>()
        all.forEach { p -> val k = anorm(p); if ((firstSeen[k] ?: Long.MAX_VALUE) > p.ts) firstSeen[k] = p.ts }
        val oldest = all.minOf { it.ts }
        if (oldest < start - 60L * 86_400_000L) {
            val fresh = byArtist.filter { (k, v) -> (firstSeen[k] ?: 0L) in start until end && v.size >= 3 }
            if (fresh.isNotEmpty()) add(
                Kind.STAT, "NEW TO YOU", plural(fresh.size, "new artist"), "that you actually kept playing. Your best finds:", font = 0, bg = Bg.WAVES,
                rows = fresh.take(4).mapIndexed { i, (_, v) -> Row("${i + 1}  ${art(v[0])}", "${v.size}") }, song = topOf(fresh[0].value),
            )
            val songFirst = HashMap<String, Long>()
            all.forEach { p -> if ((songFirst[p.key] ?: Long.MAX_VALUE) > p.ts) songFirst[p.key] = p.ts }
            bySong.filter { (k, v) -> (songFirst[k] ?: 0L) in start until end && v.size >= 5 }.maxByOrNull { it.value.size }?.let { (k, v) ->
                val d0 = songFirst[k]!!
                val week = v.count { it.ts < d0 + 7 * 86_400_000L }
                add(Kind.RECORD, "YOUR GREATEST FIND", v[0].title, "${art(v[0])}\nFound on ${dateText(day(d0))}. ${plural(v.size, "play")} since" + (if (week >= 3) ", $week in the first week alone." else "."),
                    font = 2, bg = Bg.BEAMS, cover = v.firstNotNullOfOrNull { it.cover }, song = songOf(v[0]))
            }
            byArtist.filter { (k, v) -> (firstSeen[k] ?: start) < start - 365L * 86_400_000L && v.size >= 10 }
                .minByOrNull { firstSeen[it.key] ?: Long.MAX_VALUE }?.let { (k, v) ->
                    val since = day(firstSeen[k]!!)
                    add(Kind.STAT, "YOUR OLDEST FRIEND", art(v[0]), "In your listening since ${since.month.getDisplayName(TextStyle.FULL, Locale.getDefault())} ${since.year}, and still ${plural(v.size, "play")} this year.",
                        font = 1, bg = Bg.STARS, cover = v.firstNotNullOfOrNull { it.cover }, artists = true, song = topOf(v))
                }
        }

        // --- skips
        val skipped = tasteRows.filter { it.ts in start until end }.groupBy { it.key }.entries
            .map { (_, v) -> Triple(v[0], v.count { it.outcome == 0 }, v.count { it.outcome == 2 }) }.filter { it.second >= 3 }.sortedByDescending { it.second }
        skipped.firstOrNull()?.let { (r, sk, full) ->
            add(Kind.STAT, "MOST SKIPPED", r.title, "${r.artist}\nSkipped ${plural(sk, "time")}. Let it finish ${plural(full, "time")}.", font = 2, bg = Bg.STRIPES,
                rows = skipped.drop(1).take(3).map { Row(it.first.title, "${it.second}×") })
        }

        // --- when
        val hourCount = IntArray(24); yp.forEach { hourCount[Instant.ofEpochMilli(it.ts).atZone(zone).hour]++ }
        val peak = hourCount.indices.maxByOrNull { hourCount[it] }!!
        val share = { hs: List<Int> -> hs.sumOf { hourCount[it] }.toDouble() / yp.size }
        val groups = listOf("Night owl" to listOf(22, 23, 0, 1, 2, 3, 4), "Early bird" to listOf(5, 6, 7, 8, 9), "Daytime listener" to (10..17).toList(), "Evening person" to listOf(18, 19, 20, 21))
        val persona = groups.maxByOrNull { share(it.second) / it.second.size }!!
        val hr = { h: Int -> (if (h % 12 == 0) 12 else h % 12).toString() + if (h < 12) " am" else " pm" }
        val mx = hourCount.max().toFloat().coerceAtLeast(1f)
        add(Kind.CLOCK, "YOU ARE A", persona.first, "Your peak hour is ${hr(peak)}.", font = 1, bg = Bg.STARS, bars = hourCount.map { it / mx },
            share = plain("YOU ARE A", persona.first, "Your peak hour is ${hr(peak)}.", bars = hourCount.map { it / mx }, labels = List(24) { if (it % 6 == 0) hr(it) else "" }))

        val perDay = yp.groupBy { day(it.ts) }
        // calendar heatmap: 12 months x 31 days
        run {
            val dmax = perDay.values.maxOf { it.size }.toFloat()
            val cells = ArrayList<Float>()
            for (m in 1..12) for (d in 1..31) {
                val date = runCatching { LocalDate.of(year, m, d) }.getOrNull()
                cells += if (date == null) -1f else (perDay[date]?.size ?: 0) / dmax
            }
            add(Kind.HEAT, "YOUR YEAR AT A GLANCE", "${plural(perDay.size, "day")} of music", "Brighter means more. You showed up ${perDay.size * 100 / (if (year == today.year) today.dayOfYear else 365)}% of the year.", font = 2, bg = Bg.GRID, bars = cells,
                share = plain("YOUR YEAR AT A GLANCE", plural(perDay.size, "day"), "with music in $year"))
        }
        perDay.maxByOrNull { it.value.size }?.let { (d, v) ->
            val top = v.groupBy { anorm(it) }.maxByOrNull { it.value.size }!!.value[0]
            add(Kind.STAT, "YOUR BIGGEST DAY", dateText(d), "${plural(v.size, "play")}, and ${art(top)} led the way.", font = 3, bg = Bg.WAVES)
        }
        val dates = perDay.keys.sorted()
        var best = 1; var run = 1
        for (i in 1 until dates.size) { run = if (dates[i] == dates[i - 1].plusDays(1)) run + 1 else 1; if (run > best) best = run }
        add(Kind.RING, "YOUR LONGEST STREAK", plural(best, "day"), "in a row with music.", bg = Bg.RINGS, frac = (best / 60f).coerceIn(0.08f, 1f))
        val wd = yp.groupBy { day(it.ts).dayOfWeek }.mapValues { it.value.size }
        wd.maxByOrNull { it.value }?.let { (d, cnt) ->
            val quiet = wd.minByOrNull { it.value }!!
            add(Kind.STAT, "YOUR DAY", d.getDisplayName(TextStyle.FULL, Locale.getDefault()) + "s", "${cnt * 100 / yp.size}% of your plays. ${quiet.key.getDisplayName(TextStyle.FULL, Locale.getDefault())}s were the quietest.",
                font = 2, bg = Bg.STRIPES, bars = DayOfWeek.values().map { (wd[it] ?: 0) / cnt.toFloat() }, labels = DayOfWeek.values().map { it.getDisplayName(TextStyle.NARROW, Locale.getDefault()) })
        }

        // --- fun
        yp.groupBy { it.key to day(it.ts) }.maxByOrNull { it.value.size }?.takeIf { it.value.size >= 4 }?.let { (k, v) ->
            add(Kind.STAT, "REPLAY RECORD", "${v.size}×", "${v[0].title} on ${dateText(k.second)}, in one day. No judgement.", font = 2, bg = Bg.BEAMS, song = songOf(v[0]))
        }
        val top10 = byArtist.take(10).sumOf { it.value.size } * 100 / yp.size
        add(Kind.RING, if (top10 >= 50) "LOYALIST" else "EXPLORER", "$top10%", if (top10 >= 50) "of your plays went to just 10 artists. You know what you like." else "of your plays were your top 10 artists. The rest was wide open.", bg = Bg.ORBS, frac = top10 / 100f)
        val moods = JwMood.all(c).filter { it.ts in start until end }
        if (moods.size >= 5) moods.groupBy { it.mood }.maxByOrNull { it.value.size }?.let { (id, v) ->
            JwMood.mood(id)?.let { add(Kind.STAT, "YOUR MOOD", "${it.emoji} ${it.label}", "was your most logged mood, ${plural(v.size, "time")} out of ${plural(moods.size, "check-in")}.", font = 3, bg = Bg.STARS) }
        }

        val tops = bySong.take(10).map { Song(it.value[0].title, art(it.value[0])) }
        val summary = "My $year in sound (Reverb): ${n(hours.toInt())} hours, ${n(yp.size)} plays. " +
            "Top artist: ${byArtist.firstOrNull()?.value?.get(0)?.let { art(it) } ?: "-"}. Top song: ${tops.firstOrNull()?.title ?: "-"}."
        val shareCard = plain(
            "REVERB $year", "${n(hours.toInt())} hours", "${n(yp.size)} plays · ${plural(artists, "artist")}\nTop artist: ${byArtist.firstOrNull()?.value?.get(0)?.let { art(it) } ?: "-"}",
            bySong.take(5).mapIndexed { i, (_, v) -> Row("${i + 1}  ${v[0].title}", "${v.size}") }, pal = 0,
        )
        add(Kind.WRAP, "THAT'S A WRAP", "$year", "See you next year.", bg = Bg.BEAMS, song = tops.firstOrNull(),
            covers = bySong.take(12).map { (_, v) -> v.firstNotNullOfOrNull { it.cover } })
        return Story(year, cards, tops, summary, shareCard)
    }
}

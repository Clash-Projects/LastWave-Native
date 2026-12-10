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
    enum class Kind { INTRO, TEASE, CHAPTER, NUMBER, STAT, RING, LINE, COUNTDOWN, GUESS, RECORD, CLOCK, HEAT, BUBBLES, MISSED, AREA, RANSOM, DUEL, BOARD, PERSONA, WRAP }
    enum class Bg { ORBS, STRIPES, RINGS, WAVES, STARS, GRID, BEAMS, AURORA, EMBER }

    class Row(val left: String, val right: String)
    class Song(val title: String, val artist: String)
    /** BOARD: one block per genre; [song] plays when the block is tapped. */
    class Section(val name: String, val rows: List<Row>, val cover: String?, val song: Song?)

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
        /** Chapter index into [Story.chapters]; [tone] picks the aurora colours; [pill] is a small badge; [sections] feeds BOARD; [songs] are tappable songs (DUEL). */
        val chapter: Int = 0, val tone: Int = 0, val pill: String = "", val sections: List<Section> = emptyList(), val songs: List<Song?> = emptyList(),
        /** The song behind each entry of [covers], so a cover that fails to load can be fetched from your library instead. */
        val coverSongs: List<Song?> = emptyList(),
    )

    class Story(val year: Int, val cards: List<Card>, val topSongs: List<Song>, val summary: String, val share: Card, val chapters: List<String>)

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
        var chap = 0
        fun add(
            kind: Kind, eyebrow: String, big: String, line: String = "", font: Int = 0, bg: Bg? = null,
            rows: List<Row> = emptyList(), covers: List<String?> = emptyList(), cover: String? = null,
            bars: List<Float> = emptyList(), labels: List<String> = emptyList(), song: Song? = null,
            answer: Int = 0, frac: Float = 1f, share: Card? = null, artists: Boolean = false,
            tone: Int = -1, pill: String = "", sections: List<Section> = emptyList(), songs: List<Song?> = emptyList(), coverSongs: List<Song?> = emptyList(),
        ) {
            val (a, b) = PAL[ci % PAL.size]
            cards += Card(
                kind, bg ?: BGS[ci % 7], font, a, b, eyebrow, big, line, rows, covers, cover, bars, labels, song, answer, frac, share, artists,
                chapter = chap, tone = if (tone < 0) ci % 4 else tone, pill = pill, sections = sections, songs = songs, coverSongs = coverSongs,
            )
            ci++
        }
        fun plain(eyebrow: String, big: String, line: String = "", rows: List<Row> = emptyList(), bars: List<Float> = emptyList(), labels: List<String> = emptyList(), pal: Int = ci): Card {
            val (a, b) = PAL[pal % PAL.size]; return Card(Kind.STAT, Bg.ORBS, 0, a, b, eyebrow, big, line, rows, bars = bars, barLabels = labels)
        }
        fun songOf(p: P) = Song(p.title, art(p))
        fun topOf(v: List<P>) = v.groupBy { it.key }.maxByOrNull { it.value.size }?.value?.get(0)?.let { songOf(it) }
        fun shortDate(ts: Long): String { val d = day(ts); return d.month.getDisplayName(TextStyle.SHORT, Locale.getDefault()).uppercase() + " " + d.dayOfMonth }
        fun hourOf(p: P) = Instant.ofEpochMilli(p.ts).atZone(zone).hour
        val dayMs = 86_400_000L
        val endEff = minOf(now, end)

        // --- numbers every card draws on
        val tasteYear = tasteRows.filter { it.ts in start until end }
        val ms = yp.sumOf { if (it.listened > 0) minOf(it.listened, 600_000L) else 210_000L }
        val hours = ms / 3_600_000.0
        val minutes = (ms / 60_000L).toInt()
        val songs = yp.map { it.key }.distinct().size
        val artists = yp.map { anorm(it) }.distinct().size
        val byArtist = yp.groupBy { anorm(it) }.entries.sortedByDescending { it.value.size }
        val bySong = yp.groupBy { it.key }.entries.sortedByDescending { it.value.size }
        val genres = tasteYear.flatMap { it.genres }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }
        val hourCount = IntArray(24); yp.forEach { hourCount[hourOf(it)]++ }
        val peak = hourCount.indices.maxByOrNull { hourCount[it] }!!
        val share = { hs: List<Int> -> hs.sumOf { hourCount[it] }.toDouble() / yp.size }
        val groups = listOf("Night owl" to listOf(22, 23, 0, 1, 2, 3, 4), "Early bird" to listOf(5, 6, 7, 8, 9), "Daytime listener" to (10..17).toList(), "Evening person" to listOf(18, 19, 20, 21))
        val persona = groups.maxByOrNull { share(it.second) / it.second.size }!!
        val hr = { h: Int -> (if (h % 12 == 0) 12 else h % 12).toString() + if (h < 12) " am" else " pm" }
        val perDay = yp.groupBy { day(it.ts) }
        val dates = perDay.keys.sorted()
        var best = 1; var run = 1
        for (i in 1 until dates.size) { run = if (dates[i] == dates[i - 1].plusDays(1)) run + 1 else 1; if (run > best) best = run }
        val top10 = byArtist.take(10).sumOf { it.value.size } * 100 / yp.size
        val firstSeen = HashMap<String, Long>()
        all.forEach { p -> val k = anorm(p); if ((firstSeen[k] ?: Long.MAX_VALUE) > p.ts) firstSeen[k] = p.ts }
        val hasHistory = all.minOf { it.ts } < start - 60L * dayMs

        val chapters = listOf("REVERB $year", "ON REPEAT", "AFTER HOURS", "PLOT TWISTS", "YOUR SOUND", "THE END")
        val roman = listOf("", "I", "II", "III", "IV", "")
        fun chapter(i: Int, tag: String, tone: Int) { chap = i; add(Kind.CHAPTER, "CHAPTER ${roman[i]}", chapters[i], tag, bg = Bg.AURORA, tone = tone) }
        fun tease(big: String, line: String, tone: Int) = add(Kind.TEASE, "", big, line, bg = Bg.AURORA, tone = tone)

        // ===== prologue: title card, buildup, the big numbers
        add(Kind.INTRO, "REVERB $year", "REVERB", "Your $year in sound.", bg = Bg.AURORA, tone = 2, song = bySong.firstOrNull()?.value?.get(0)?.let { songOf(it) },
            covers = bySong.take(12).map { (_, v) -> v.firstNotNullOfOrNull { it.cover } }, coverSongs = bySong.take(12).map { (_, v) -> songOf(v[0]) }, share = plain("REVERB $year", "REVERB", "My year in sound"))
        tease(if (minutes >= 1_500) "You listened to a lot this year" else "You got the music going this year", "We kept a tally.", 0)
        val word = when { minutes >= 20_000 -> "Stupendous"; minutes >= 6_000 -> "Impressive"; minutes >= 1_500 -> "Solid"; else -> "A start" }
        add(Kind.NUMBER, word, n(minutes), "minutes listened\nThat's ${"%.1f".format(hours / 24)} days of nonstop music.", bg = Bg.AURORA, tone = 0,
            share = plain(word, n(minutes), "minutes listened in $year"))
        add(Kind.STAT, "YOU PRESSED PLAY", n(yp.size), "${plural(songs, "different song")} from ${plural(artists, "artist")}.\nRoughly ${plural(yp.size / 12, "album")}, start to finish.", font = 2, bg = Bg.EMBER, tone = 3)
        yp.first().let { f -> add(Kind.RECORD, "FIRST SONG OF $year", f.title, "${art(f)}\n${dateText(day(f.ts))}: how it all started.", font = 3, bg = Bg.STARS, cover = f.cover, song = songOf(f)) }

        // ===== chapter I: on repeat
        chapter(1, "The ones you couldn't put down.", 1)
        if (byArtist.size >= 5) {
            // Three of your top five, with the real #1 always among them, in a different order every time.
            val rnd = kotlin.random.Random(System.nanoTime())
            val picks = (listOf(0) + (1..4).shuffled(rnd).take(2)).shuffled(rnd)
            val shown = picks.map { byArtist[it] }
            val answer = picks.indexOf(0)
            add(Kind.GUESS, "PLAY ALONG", "Which of these was your #1 artist?", "", font = 1, bg = Bg.RINGS,
                rows = shown.map { (_, v) -> Row(art(v[0]), plural(v.size, "play")) }, covers = shown.map { (_, v) -> v.firstNotNullOfOrNull { it.cover } }, answer = answer, artists = true,
                song = topOf(byArtist[0].value), share = plain("YOUR #1 ARTIST", art(byArtist[0].value[0]), plural(byArtist[0].value.size, "play")))
            val five = byArtist.take(5)
            add(Kind.COUNTDOWN, "YOUR TOP ARTISTS", "Counting down", "", font = 2, bg = Bg.BEAMS,
                rows = five.map { (_, v) -> Row(art(v[0]), plural(v.size, "play")) }, covers = five.map { (_, v) -> v.firstNotNullOfOrNull { it.cover } }, artists = true,
                song = topOf(five[0].value),
                share = plain("YOUR TOP ARTISTS", art(five[0].value[0]), "", five.mapIndexed { i, (_, v) -> Row("${i + 1}  ${art(v[0])}", "${v.size}") }))
        }
        if (bySong.size >= 5) {
            tease("${n(songs)} songs kept you company", "But one rose above them all. Cue the countdown.", 1)
            val five = bySong.take(5)
            add(Kind.COUNTDOWN, "YOUR TOP SONGS", "On repeat", "", font = 1, bg = Bg.RINGS,
                rows = five.map { (_, v) -> Row(v[0].title, "${art(v[0])} · ${v.size}×") }, covers = five.map { (_, v) -> v.firstNotNullOfOrNull { it.cover } }, coverSongs = five.map { (_, v) -> songOf(v[0]) },
                song = songOf(five[1].value[0]),
                share = plain("YOUR TOP SONGS", five[0].value[0].title, "", five.mapIndexed { i, (_, v) -> Row("${i + 1}  ${v[0].title}", "${v.size}") }))
        }
        bySong.firstOrNull()?.let { (_, v) ->
            val bestDay = v.groupBy { day(it.ts) }.maxByOrNull { it.value.size }!!
            add(Kind.RECORD, "YOU AND YOUR #1 SONG", v[0].title, "${art(v[0])}\n${plural(v.size, "play")}" + if (bestDay.value.size >= 3) "\nBest day: ${dateText(bestDay.key)}, ${bestDay.value.size} times." else "",
                font = 1, bg = Bg.GRID, cover = v.firstNotNullOfOrNull { it.cover }, song = songOf(v[0]))
        }
        val albums = yp.filter { it.album.isNotBlank() }.groupBy { TasteEngine.norm(it.album) + "|" + anorm(it) }.entries.sortedByDescending { it.value.size }
        if (albums.size >= 3) add(Kind.STAT, "YOUR TOP ALBUMS", "Front to back", "", font = 1, bg = Bg.AURORA, tone = 2,
            covers = albums.take(5).map { (_, v) -> v.firstNotNullOfOrNull { it.cover } }, coverSongs = albums.take(5).map { (_, v) -> songOf(v[0]) },
            rows = albums.take(5).mapIndexed { i, (_, v) -> Row("${i + 1}  ${v[0].album}", "${v.size}") })
        yp.groupBy { it.key to day(it.ts) }.maxByOrNull { it.value.size }?.takeIf { it.value.size >= 4 }?.let { (k, v) ->
            add(Kind.RING, "REPEATED MOST IN ONE DAY", "${v.size} times", "You were loyal to the artist, but this song actually had you in its grip.\nTotally normal behavior.", bg = Bg.AURORA, tone = 1,
                frac = (v.size / 12f).coerceIn(0.15f, 1f), cover = v[0].cover, rows = listOf(Row(v[0].title, "${art(v[0])} · ${shortDate(v[0].ts)}")), song = songOf(v[0]))
        }

        // ===== chapter II: after hours
        chapter(2, "When you listen says as much as what.", 2)
        add(Kind.CLOCK, "YOU ARE A", persona.first, "Your peak hour is ${hr(peak)}.", font = 1, bg = Bg.STARS, bars = hourCount.map { it / hourCount.max().toFloat().coerceAtLeast(1f) },
            share = plain("YOU ARE A", persona.first, "Your peak hour is ${hr(peak)}.", bars = hourCount.map { it / hourCount.max().toFloat().coerceAtLeast(1f) }, labels = List(24) { if (it % 6 == 0) hr(it) else "" }))
        val morning = yp.filter { hourOf(it) in 5..10 }.groupBy { it.key }.maxByOrNull { it.value.size }
        val night = yp.filter { hourOf(it).let { h -> h >= 22 || h <= 3 } }.groupBy { it.key }.maxByOrNull { it.value.size }
        if (morning != null && night != null && morning.key != night.key && morning.value.size >= 3 && night.value.size >= 3) {
            val m = morning.value[0]; val nt = night.value[0]
            add(Kind.DUEL, "MORNING VS NIGHT", "How do you start your days and nights?", "What a way to start and end your day!\nTap a side to hear it.", bg = Bg.EMBER, tone = 3,
                rows = listOf(Row(m.title, "${art(m)} · ${morning.value.size}×"), Row(nt.title, "${art(nt)} · ${night.value.size}×")),
                covers = listOf(m.cover, nt.cover), coverSongs = listOf(songOf(m), songOf(nt)), songs = listOf(songOf(m), songOf(nt)), song = songOf(m),
                share = plain("MORNING VS NIGHT", "${m.title}  /  ${nt.title}", "Your morning song and your night song."))
        }
        run {
            val dmax = perDay.values.maxOf { it.size }.toFloat()
            val cells = ArrayList<Float>()
            for (mo in 1..12) for (d in 1..31) {
                val date = runCatching { LocalDate.of(year, mo, d) }.getOrNull()
                cells += if (date == null) -1f else (perDay[date]?.size ?: 0) / dmax
            }
            add(Kind.HEAT, "YOUR YEAR AT A GLANCE", "${plural(perDay.size, "day")} of music", "Brighter means more. You showed up ${perDay.size * 100 / (if (year == today.year) today.dayOfYear else 365)}% of the year.", font = 2, bg = Bg.GRID, bars = cells,
                share = plain("YOUR YEAR AT A GLANCE", plural(perDay.size, "day"), "with music in $year"))
        }
        perDay.maxByOrNull { it.value.size }?.let { (d, v) ->
            val top = v.groupBy { anorm(it) }.maxByOrNull { it.value.size }!!.value[0]
            add(Kind.STAT, "YOUR BIGGEST DAY", dateText(d), "${plural(v.size, "play")}, and ${art(top)} led the way.", font = 3, bg = Bg.WAVES)
        }
        add(Kind.LINE, "YOUR LONGEST STREAK", plural(best, "day"), "in a row with music.\nNot a single day skipped.", bg = Bg.RINGS)
        val wd = yp.groupBy { day(it.ts).dayOfWeek }.mapValues { it.value.size }
        wd.maxByOrNull { it.value }?.let { (d, cnt) ->
            val quiet = wd.minByOrNull { it.value }!!
            add(Kind.STAT, "YOUR DAY", d.getDisplayName(TextStyle.FULL, Locale.getDefault()) + "s", "${cnt * 100 / yp.size}% of your plays. ${quiet.key.getDisplayName(TextStyle.FULL, Locale.getDefault())}s were the quietest.",
                font = 2, bg = Bg.STRIPES, bars = DayOfWeek.values().map { (wd[it] ?: 0) / cnt.toFloat() }, labels = DayOfWeek.values().map { it.getDisplayName(TextStyle.NARROW, Locale.getDefault()) })
        }

        // ===== chapter III: plot twists
        chapter(3, "Not everything lasted.", 3)
        val mid = start + (endEff - start) / 2
        byArtist.filter { it.value.size >= 15 }.filter { (_, v) -> v.count { it.ts < mid } >= v.size * 0.8 && v.maxOf { it.ts } < endEff - 45L * dayMs }
            .maxByOrNull { it.value.size }?.let { (_, v) ->
                add(Kind.MISSED, "THE ONE THAT GOT AWAY", art(v[0]), "You listened to ${art(v[0])} a lot at the beginning of the year… and barely at all now.", bg = Bg.EMBER, tone = 3, artists = true,
                    cover = v.firstNotNullOfOrNull { it.cover }, pill = "MISSED CALL", rows = listOf(Row("PLAYS", "${v.size}"), Row("LAST PLAYED", shortDate(v.maxOf { it.ts }))), song = topOf(v),
                    share = plain("THE ONE THAT GOT AWAY", art(v[0]), "${plural(v.size, "play")}, last on ${shortDate(v.maxOf { it.ts })}."))
            }
        bySong.filter { (_, v) -> v.size >= 8 && v.maxOf { it.ts } - v.minOf { it.ts } <= 45L * dayMs && v.maxOf { it.ts } < endEff - 60L * dayMs }.maxByOrNull { it.value.size }?.let { (_, v) ->
            val months = IntArray(12); v.forEach { months[Instant.ofEpochMilli(it.ts).atZone(zone).monthValue - 1]++ }
            val pk = months.indices.maxByOrNull { months[it] }!!; val lastM = months.indexOfLast { it > 0 }
            val mx = months.max().toFloat()
            val pkName = java.time.Month.of(pk + 1).getDisplayName(TextStyle.FULL, Locale.getDefault())
            add(Kind.AREA, "BURNT-OUT BEAT", v[0].title, "Do you repeat repeat repeat until you're burnt out? This song suggests so…\nWhat did it do to you?", bg = Bg.EMBER, tone = 3,
                rows = listOf(Row(art(v[0]), "${v.size}×")), cover = v[0].cover, bars = months.map { it / mx }, labels = "JFMAMJJASOND".map { it.toString() }, frac = (lastM + 0.5f) / 12f,
                pill = "A LOT IN ${pkName.uppercase()}", song = songOf(v[0]),
                share = plain("BURNT-OUT BEAT", v[0].title, "${plural(v.size, "play")}, mostly in $pkName… and then never again."))
        }
        val skipped = tasteYear.groupBy { it.key }.entries
            .map { (_, v) -> Triple(v[0], v.count { it.outcome == 0 }, v.count { it.outcome == 2 }) }.filter { it.second >= 3 }.sortedByDescending { it.second }
        skipped.firstOrNull()?.let { (r, sk, full) ->
            add(Kind.STAT, "MOST SKIPPED", r.title, "${r.artist}\nSkipped ${plural(sk, "time")}. Let it finish ${plural(full, "time")}.", font = 2, bg = Bg.STRIPES,
                rows = skipped.drop(1).take(3).map { Row(it.first.title, "${it.second}×") })
        }
        run {
            val topG = genres.take(5).map { it.key }.toSet()
            val genreOf = HashMap<String, List<String>>(); tasteYear.forEach { genreOf[it.key] = it.genres }
            val strange = if (topG.size >= 3) bySong.filter { (k, v) -> v.size >= 2 && (genreOf[k] ?: emptyList()).let { g -> g.isNotEmpty() && g.none { it in topG } } }.maxByOrNull { it.value.size } else null
            val fallback = bySong.drop(10).filter { (_, v) -> v.size >= 3 && byArtist.firstOrNull { it.key == anorm(v[0]) }?.value?.size == v.size }.maxByOrNull { it.value.size }
            (strange ?: fallback)?.let { (_, v) ->
                add(Kind.RANSOM, "YOUR MOST RANDOM SONG", v[0].title, art(v[0]), bg = Bg.EMBER, tone = 3, cover = v[0].cover, pill = "WAIT, WHAT?", song = songOf(v[0]),
                    share = plain("YOUR MOST RANDOM SONG", v[0].title, art(v[0])))
            }
        }
        if (hasHistory) {
            val fresh = byArtist.filter { (k, v) -> (firstSeen[k] ?: 0L) in start until end && v.size >= 3 }
            if (fresh.isNotEmpty()) add(
                Kind.STAT, "NEW TO YOU", plural(fresh.size, "new artist"), "that you actually kept playing. Your best finds:", font = 0, bg = Bg.WAVES,
                rows = fresh.take(4).mapIndexed { i, (_, v) -> Row("${i + 1}  ${art(v[0])}", "${v.size}") }, song = topOf(fresh[0].value),
            )
            val songFirst = HashMap<String, Long>()
            all.forEach { p -> if ((songFirst[p.key] ?: Long.MAX_VALUE) > p.ts) songFirst[p.key] = p.ts }
            bySong.filter { (k, v) -> (songFirst[k] ?: 0L) in start until end && v.size >= 5 }.maxByOrNull { it.value.size }?.let { (k, v) ->
                val d0 = songFirst[k]!!
                val week = v.count { it.ts < d0 + 7 * dayMs }
                add(Kind.RECORD, "YOUR GREATEST FIND", v[0].title, "${art(v[0])}\nFound on ${dateText(day(d0))}. ${plural(v.size, "play")} since" + (if (week >= 3) ", $week in the first week alone." else "."),
                    font = 2, bg = Bg.BEAMS, cover = v.firstNotNullOfOrNull { it.cover }, song = songOf(v[0]))
            }
            byArtist.filter { (k, v) -> (firstSeen[k] ?: start) < start - 365L * dayMs && v.size >= 10 }
                .minByOrNull { firstSeen[it.key] ?: Long.MAX_VALUE }?.let { (k, v) ->
                    val since = day(firstSeen[k]!!)
                    add(Kind.STAT, "YOUR OLDEST FRIEND", art(v[0]), "In your listening since ${since.month.getDisplayName(TextStyle.FULL, Locale.getDefault())} ${since.year}, and still ${plural(v.size, "play")} this year.",
                        font = 1, bg = Bg.STARS, cover = v.firstNotNullOfOrNull { it.cover }, artists = true, song = topOf(v))
                }
        }

        // ===== chapter IV: your sound
        chapter(4, "Who you are, in songs.", 2)
        val useGenres = genres.size >= 4 && genres[0].value >= 20
        val bubbles = if (useGenres) genres.take(7).map { it.key.replaceFirstChar { c -> c.uppercase() } to it.value } else byArtist.take(7).map { art(it.value[0]) to it.value.size }
        if (bubbles.size >= 4) {
            val mx = bubbles.maxOf { it.second }.toFloat()
            add(Kind.BUBBLES, if (useGenres) "YOUR SOUND" else "YOUR CIRCLE", bubbles[0].first, "is the biggest bubble.", font = 3, bg = Bg.WAVES,
                rows = bubbles.map { Row(it.first, "${it.second}") }, bars = bubbles.map { Math.sqrt(it.second / mx.toDouble()).toFloat() },
                share = plain("YOUR SOUND", bubbles[0].first, "Then " + bubbles.drop(1).take(3).joinToString(", ") { it.first } + "."))
        }
        if (useGenres) {
            val secs = genres.take(3).mapNotNull { g ->
                val top = tasteYear.filter { g.key in it.genres }.groupBy { it.key }.entries.sortedByDescending { it.value.size }.take(5)
                if (top.size < 3) null else Section(
                    g.key.uppercase(), top.map { (_, v) -> Row(v[0].title, PlayStats.mainArtist(v[0].artist)) },
                    top[0].value.firstNotNullOfOrNull { it.artwork }, Song(top[0].value[0].title, PlayStats.mainArtist(top[0].value[0].artist)),
                )
            }
            if (secs.size >= 2) add(Kind.BOARD, "LEADERBOARDS", "Across genres.", "", bg = Bg.AURORA, tone = 2, sections = secs, song = secs[0].song,
                share = plain("LEADERBOARDS", secs[0].name, "", secs.map { Row(it.name, it.rows[0].left) }))
        }
        val moods = JwMood.all(c).filter { it.ts in start until end }
        if (moods.size >= 5) moods.groupBy { it.mood }.maxByOrNull { it.value.size }?.let { (id, v) ->
            JwMood.mood(id)?.let { add(Kind.STAT, "YOUR MOOD", "${it.emoji} ${it.label}", "was your most logged mood, ${plural(v.size, "time")} out of ${plural(moods.size, "check-in")}.", font = 3, bg = Bg.STARS) }
        }
        add(Kind.RING, if (top10 >= 50) "LOYALIST" else "EXPLORER", "$top10%", if (top10 >= 50) "of your plays went to just 10 artists. You know what you like." else "of your plays were your top 10 artists. The rest was wide open.", bg = Bg.ORBS, frac = top10 / 100f)
        run {
            val repeatRatio = yp.size.toDouble() / songs
            val skipRate = if (tasteYear.size >= 50) tasteYear.count { it.outcome == 0 }.toDouble() / tasteYear.size else 0.0
            val p = when {
                top10 >= 60 -> Triple("🫶", "The Loyalist", "$top10% of your plays went to just ten artists. When you love something, you really love it.")
                repeatRatio >= 8 -> Triple("🔁", "The Replayer", "Every song got about ${repeatRatio.toInt()} plays on average. Repeat is a lifestyle.")
                skipRate >= 0.35 -> Triple("⏭️", "The Skipper", "You skipped ${(skipRate * 100).toInt()}% of what you started. Life's too short for a bad intro.")
                songs.toDouble() / yp.size >= 0.5 -> Triple("🧭", "The Explorer", "${n(songs)} different songs. You rarely play the same one twice.")
                persona.first == "Night owl" -> Triple("🦉", "The Night Owl", "Your peak hour was ${hr(peak)}. The best music happens after dark.")
                best >= 30 -> Triple("🏃", "The Marathoner", "$best days in a row. You never miss a day.")
                persona.first == "Early bird" -> Triple("🐦", "The Early Bird", "Your peak hour was ${hr(peak)}. First coffee, first song.")
                else -> Triple("🎧", "The Regular", "Steady, balanced, always there with the headphones on.")
            }
            val ev = listOf(Row("MINUTES", n(minutes)), Row("ARTISTS", n(artists)), Row("TOP 10 SHARE", "$top10%"))
            add(Kind.PERSONA, "YOUR SOUND STATUS", p.second, p.third, bg = Bg.AURORA, tone = 2, rows = ev, pill = p.first,
                share = plain("YOUR SOUND STATUS", "${p.first}  ${p.second}", p.third, ev.map { Row(it.left, it.right) }))
        }

        // ===== the end
        chap = 5
        val tops = bySong.take(10).map { Song(it.value[0].title, art(it.value[0])) }
        val summary = "My $year in sound (Reverb): ${n(hours.toInt())} hours, ${n(yp.size)} plays. " +
            "Top artist: ${byArtist.firstOrNull()?.value?.get(0)?.let { art(it) } ?: "-"}. Top song: ${tops.firstOrNull()?.title ?: "-"}."
        val shareCard = plain(
            "REVERB $year", "${n(hours.toInt())} hours", "${n(yp.size)} plays · ${plural(artists, "artist")}\nTop artist: ${byArtist.firstOrNull()?.value?.get(0)?.let { art(it) } ?: "-"}",
            bySong.take(5).mapIndexed { i, (_, v) -> Row("${i + 1}  ${v[0].title}", "${v.size}") }, pal = 0,
        )
        add(Kind.WRAP, "THAT'S A WRAP", "$year", "See you next year.", bg = Bg.BEAMS, song = tops.firstOrNull(),
            covers = bySong.take(12).map { (_, v) -> v.firstNotNullOfOrNull { it.cover } }, coverSongs = bySong.take(12).map { (_, v) -> songOf(v[0]) })
        return Story(year, cards, tops, summary, shareCard, chapters)
    }
}

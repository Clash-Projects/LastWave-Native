package com.lastwave.app.data.dj

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import com.lastwave.app.data.jellyfin.JellyConnectivity
import com.lastwave.app.data.jellyfin.JellyfinRepository
import com.lastwave.app.data.jellyfin.jellyfinItemIdOrNull
import com.lastwave.app.data.taste.TasteEngine
import com.lastwave.app.playback.PlayableTrack
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import java.util.Calendar
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.random.Random

/**
 * Plans what the DJ plays. A request (or "pick for me") becomes a few categories, each pulling candidates from your
 * library; candidates are scored with your learned taste for this time of day, and now and then a stretch pick
 * (something unplayed) or a memory (what you played around now in earlier years) is mixed in.
 */
@Singleton
class DjEngine @Inject constructor(
    @ApplicationContext private val context: Context,
    private val taste: TasteEngine,
    private val repo: JellyfinRepository,
    private val connectivity: JellyConnectivity,
    private val energy: TrackEnergy,
    private val graph: com.lastwave.app.data.taste.ListeningGraph,
    private val ranker: com.lastwave.app.data.taste.Ranker,
    private val discovery: com.lastwave.app.data.taste.Discovery,
) {
    private class Cand(val track: PlayableTrack, val genres: List<String>, val favourite: Boolean, val note: String? = null)

    private class Seg(
        val tag: String, val why: String, val entities: List<String>, val count: Int, val explore: Boolean,
        val load: suspend () -> List<Cand>,
    )

    private val day = 86_400_000L

    // ---- understanding a typed request --------------------------------------------------------------------

    private val moods: Map<String, List<String>> = mapOf(
        "chill" to listOf("ambient", "chill", "lo-fi", "lofi", "downtempo", "acoustic", "jazz", "folk", "bossa"),
        "energetic" to listOf("rock", "metal", "punk", "electronic", "dance", "hip hop", "hip-hop", "drum and bass", "house", "edm"),
        "happy" to listOf("pop", "funk", "disco", "dance", "reggae", "soul", "ska"),
        "melancholy" to listOf("indie", "folk", "singer-songwriter", "blues", "emo", "shoegaze", "slowcore"),
        "focus" to listOf("ambient", "classical", "instrumental", "post-rock", "electronic", "soundtrack"),
        "party" to listOf("dance", "hip hop", "hip-hop", "pop", "house", "disco", "edm", "reggaeton"),
        "sleep" to listOf("ambient", "classical", "drone", "new age", "piano"),
    )
    private val moodAliases = mapOf(
        "relax" to "chill", "calm" to "chill", "mellow" to "chill", "cozy" to "chill", "workout" to "energetic", "gym" to "energetic",
        "hype" to "energetic", "upbeat" to "happy", "sad" to "melancholy", "moody" to "melancholy", "study" to "focus", "work" to "focus",
    )
    val moodNames: List<String> get() = moods.keys.toList()

    // ---- mood scoring ---------------------------------------------------------------------------------------
    // A genre fits a mood when it matches the mood's list and doesn't match its "wrong for this mood" list (post-rock is
    // not "energetic" just because it contains "rock"). What you thumb or skip while in a mood session adjusts it further.
    private val notMood: Map<String, List<String>> = mapOf(
        "chill" to listOf("metal", "punk", "hardcore", "drum and bass", "dubstep", "hard rock", "thrash", "grindcore", "trap", "edm", "hard"),
        "energetic" to listOf("ambient", "acoustic", "folk", "lo fi", "lofi", "downtempo", "slowcore", "post rock", "soft rock", "ballad", "easy listening", "new age", "sleep", "singer songwriter", "classical", "bossa"),
        "happy" to listOf("doom", "sad", "slowcore", "emo", "goth", "dark", "depress", "funeral"),
        "melancholy" to listOf("party", "dance", "edm", "ska", "disco", "reggaeton", "happy", "hype"),
        "focus" to listOf("metal", "punk", "hardcore", "party", "dance", "edm", "trap", "reggaeton", "pop"),
        "party" to listOf("ambient", "classical", "drone", "slowcore", "folk", "acoustic", "sleep", "new age", "post rock", "shoegaze", "doom"),
        "sleep" to listOf("metal", "punk", "hardcore", "dance", "edm", "hip hop", "rock", "party", "drum", "trap", "techno", "house", "funk"),
    )
    /** Measures a batch of downloaded songs in the background (no data used). */
    suspend fun analyzeEnergy() = energy.analyzePending(40)

    private val moodPrefs by lazy { context.getSharedPreferences("jw_mood", Context.MODE_PRIVATE) }
    private fun gn(s: String) = s.lowercase().replace(Regex("[^a-z0-9]+"), " ").trim()

    private fun moodScore(mood: String, genre: String): Double {
        val g = gn(genre)
        var s = 0.0
        if (moods[mood].orEmpty().any { g.contains(gn(it)) }) s += 1.0
        if (notMood[mood].orEmpty().any { g.contains(gn(it)) }) s -= 2.0
        return s + moodPrefs.getFloat("$mood|$g", 0f)
    }

    /** Keeps songs whose genres fit the mood; if that leaves too few, just drops the ones that clearly don't. */
    /** Where in your own library's energy ranking (0 calmest .. 1 liveliest) a mood lives. */
    private val energyBand: Map<String, ClosedFloatingPointRange<Float>> = mapOf(
        "chill" to 0f..0.42f, "sleep" to 0f..0.22f, "melancholy" to 0f..0.55f, "focus" to 0.1f..0.6f,
        "happy" to 0.4f..0.9f, "energetic" to 0.62f..1f, "party" to 0.55f..1f,
    )

    /**
     * Songs whose energy has been measured on the phone are judged by how they sound, relative to your own library;
     * songs not measured yet fall back to genre tags. If that leaves too few, the genre-only rule is used.
     */
    private val tempoBand: Map<String, IntRange> = mapOf(
        "chill" to 55..105, "sleep" to 40..90, "melancholy" to 55..115, "focus" to 65..125,
        "happy" to 95..140, "energetic" to 115..190, "party" to 105..145,
    )
    private fun trackKey(t: PlayableTrack) = com.lastwave.app.data.taste.PlayStats.trackKeyOf(t.title, t.artist)
    private fun artistKey(t: PlayableTrack) = TasteEngine.artistsOf(t.artist).firstOrNull() ?: TasteEngine.norm(t.artist)
    private val moodToCheckIn = mapOf("happy" to "happy", "energetic" to "energetic", "party" to "energetic", "chill" to "calm", "focus" to "focused", "melancholy" to "low", "sleep" to "calm")

    /** 1 inside the range, falling to -1 once it is [soft] outside. */
    private fun band(x: Double, lo: Double, hi: Double, soft: Double): Double {
        val d = if (x < lo) lo - x else if (x > hi) x - hi else 0.0
        return if (d == 0.0) 1.0 else (1.0 - 2.0 * d / soft).coerceAtLeast(-1.0)
    }

    /**
     * How well a song fits a mood, -1..1, from what is known about it: how it sounds (energy against your own library
     * and tempo, when measured), its genres, and what you've taught it (thumbs and skips in this mood for the song and
     * its artist, and who you actually play when you tap that mood on Home). The second value says whether it was measured.
     */
    private fun moodFit(mood: String, c: Cand, checkIn: Map<String, Int>?, useEnergy: Boolean): Pair<Double, Boolean> {
        val g = c.genres.map { moodScore(mood, it) }
        val genre = when { g.any { it <= -1.0 } -> -1.0; g.any { it > 0.0 } -> minOf(1.0, g.max()); else -> 0.0 }
        var learn = ((moodPrefs.getFloat("a|$mood|${artistKey(c.track)}", 0f) + moodPrefs.getFloat("t|$mood|${trackKey(c.track)}", 0f)) / 3.0)
        checkIn?.get(artistKey(c.track))?.takeIf { it >= 2 }?.let { learn += minOf(1.0, it / 4.0) }
        learn = learn.coerceIn(-1.0, 1.0)
        val e = if (useEnergy) energy.get(c.track.internalTrackId)?.takeIf { it.energy >= 0f } else null
        if (e == null) return (0.7 * genre + 0.3 * learn) to false
        val eb = energyBand[mood]!!
        val sound = band(energy.rank(e.energy).toDouble(), eb.start.toDouble(), eb.endInclusive.toDouble(), 0.25)
        val tb = tempoBand[mood]
        val tempo = if (tb != null && e.bpm > 0) band(e.bpm.toDouble(), tb.first.toDouble(), tb.last.toDouble(), 40.0) else null
        val heard = if (tempo == null) sound else (sound + 0.6 * tempo) / 1.6
        return (0.55 * heard + 0.2 * genre + 0.25 * learn) to true
    }

    private fun moodFilter(mood: String, cands: List<Cand>): List<Cand> {
        val useEnergy = energyBand[mood] != null && energy.usable()
        val checkIn = runCatching { com.lastwave.app.data.taste.JwMood.artistCounts(context)[moodToCheckIn[mood]] }.getOrNull()
        val scored = cands.map { it to moodFit(mood, it, checkIn, useEnergy) }
        // Measured songs need to clearly fit; unmeasured ones need a genre (or your own history) that says so.
        val fits = scored.filter { (_, f) -> f.first > if (f.second) 0.05 else 0.2 }.sortedByDescending { it.second.first }.map { it.first }
        if (fits.size >= 6) return fits
        return scored.filter { (_, f) -> f.first > -0.3 }.sortedByDescending { it.second.first }.map { it.first }
    }

    /** Learns from a thumb or a quick skip during a mood session: this genre does (or doesn't) belong to this mood for you. */
    fun learnMood(mood: String, genres: List<String>, delta: Float, track: PlayableTrack? = null) {
        val ed = moodPrefs.edit()
        if (track != null) {
            val ak = "a|$mood|${artistKey(track)}"; val tk = "t|$mood|${trackKey(track)}"
            ed.putFloat(ak, (moodPrefs.getFloat(ak, 0f) + delta * 0.6f).coerceIn(-3f, 3f))
            ed.putFloat(tk, (moodPrefs.getFloat(tk, 0f) + delta).coerceIn(-3f, 3f))
        }
        genres.map { gn(it) }.filter { it.isNotEmpty() }.forEach { g -> ed.putFloat("$mood|$g", (moodPrefs.getFloat("$mood|$g", 0f) + delta).coerceIn(-4f, 3f)) }
        ed.apply()
    }

    /** Turns what was typed into a request: decade, year, mood, genre, tops, new, memory, an artist, or a song. */
    suspend fun parse(text: String): DjRequest {
        val t = text.trim()
        val n = TasteEngine.norm(t)
        if (n.isBlank()) return DjRequest.Auto
        Regex("\\b(19|20)?(\\d)0s\\b").find(n)?.let { m ->
            val d = m.groupValues[2].toInt()
            val century = m.groupValues[1].ifBlank { if (d <= 2) "20" else "19" }
            val from = (century + d + "0").toInt()
            return DjRequest.Era(from, from + 9, "the ${from}s")
        }
        Regex("\\b(19[5-9]\\d|20[0-2]\\d)\\b").find(n)?.let { return DjRequest.Era(it.value.toInt(), it.value.toInt(), "the year ${it.value}") }
        if (Regex("\\b(top|favou?rites?|best of me|most played)\\b").containsMatchIn(n)) return DjRequest.Tops
        if (Regex("\\b(new|discover|surprise|something different|unplayed)\\b").containsMatchIn(n)) return DjRequest.Discover
        if (Regex("\\b(throwback|back in time|nostalgia|last year|remember|used to)\\b").containsMatchIn(n)) return DjRequest.BackInTime
        moods.keys.firstOrNull { it in n }?.let { return DjRequest.Mood(it) }
        moodAliases.entries.firstOrNull { it.key in n }?.let { return DjRequest.Mood(it.value) }
        val genres = runCatching { taste.genreNames() }.getOrDefault(emptyList())
        genres.firstOrNull { TasteEngine.norm(it) == n }?.let { return DjRequest.Genre(it) }
        genres.firstOrNull { val g = TasteEngine.norm(it); g.length > 2 && " $n ".contains(" $g ") }?.let { return DjRequest.Genre(it) }
        // A song or an artist name.
        val hits = runCatching { repo.searchSongs(t, 8) }.getOrDefault(emptyList())
        val top = hits.firstOrNull()
        if (top != null) {
            val titleMatch = TasteEngine.norm(top.title).let { it.isNotBlank() && (n.contains(it) || it.contains(n)) }
            if (titleMatch) return DjRequest.Song(top.title, top.artist, top.jellyfinItemIdOrNull())
            val artistMatch = hits.firstOrNull { TasteEngine.norm(it.artist).let { a -> a.isNotBlank() && (n.contains(a) || a.contains(n)) } }
            if (artistMatch != null) return DjRequest.Artist(artistMatch.artist)
            return DjRequest.Song(top.title, top.artist, top.jellyfinItemIdOrNull())
        }
        return DjRequest.Auto
    }

    // ---- planning ------------------------------------------------------------------------------------------

    /** A batch of picks for [request]. [queue] is what's already lined up (avoided), [avoidTags] categories skipped this session. */
    suspend fun plan(request: DjRequest, queue: List<PlayableTrack>, avoidTags: Set<String>, size: Int = 6, intro: Boolean = true): DjSet {
        var online = connectivity.online.value && serverReachable()
        val have = queue.map { keyOf(it) }.toHashSet()
        val profile = taste.profile()
        suspend fun load(on: Boolean): List<Pair<Seg, List<Cand>>> {
            val segs = segmentsFor(request, on, avoidTags, size).filter { it.tag !in avoidTags }
            return coroutineScope {
                segs.map { s -> async { s to (runCatching { kotlinx.coroutines.withTimeoutOrNull(8_000L) { s.load() } }.getOrNull() ?: emptyList()) } }
            }.map { it.await() }
        }
        var loaded = load(online)
        // The server answered slowly or not at all: use what's downloaded on the phone instead.
        if (online && loaded.all { it.second.isEmpty() }) { online = false; loaded = load(false) }
        else if (online && loaded.any { it.second.isEmpty() }) {
            // Only some categories came back empty (a slow query, nothing in the library for that genre): fill just those
            // from your downloads, so the set carries on instead of getting shorter.
            val local = runCatching { load(false) }.getOrDefault(emptyList()).associate { it.first.tag to it.second }
            loaded = loaded.map { (sg, c) -> if (c.isEmpty()) sg to (local[sg.tag] ?: emptyList()) else sg to c }
        }

        // Memory: nothing played in the last 6 hours or skipped in the last 4 days comes back, and "new to you" picks must never have been played before
        // (in any session, from any source). A category with nothing left falls back to its unfiltered list, except "new" ones.
        val seen = runCatching { discovery.snapshot() }.getOrNull()
        if (seen != null) loaded = loaded.map { (sg, c) ->
            val f = c.filter { x -> !seen.recent(x.track) && !(sg.explore && seen.heard(x.track)) }
            sg to (if (sg.explore || f.isNotEmpty()) f else c)
        }

        val used = HashSet<String>(have)
        val artistsUsed = HashMap<String, Int>()
        val maxPerArtist = if (request is DjRequest.Artist || request is DjRequest.Song) 3 else 1
        val picks = ArrayList<DjPick>()
        // Interleave: take each category's share in turn so a set mixes safe picks with the stretch / memory ones.
        val remaining = loaded.map { (s, c) -> Triple(s, c, s.count) }.toMutableList()
        val sampled = HashMap<Seg, List<Cand>>()
        for ((s, cands) in loaded) {
            ranker.ensureAsync()
            val fit = ranker.boost(cands.map { it.track })
            val scores = cands.mapIndexed { i, c ->
                profile.score(c.track, c.genres, c.favourite, explore = if (s.explore) 1.0 else 0.35) + (if (s.tag == "memory") 0.25 else 0.0) +
                    0.3 * (fit?.get(i) ?: 0.0)
            }
            sampled[s] = taste.weightedOrder(scores).map { cands[it] }
        }
        val cursor = HashMap<Seg, Int>()
        var guard = 0
        while (picks.size < size && remaining.any { it.third > 0 } && guard++ < size * 8) {
            for (i in remaining.indices) {
                val (s, _, left) = remaining[i]
                if (left <= 0 || picks.size >= size) continue
                val list = sampled[s].orEmpty()
                var idx = cursor[s] ?: 0
                var chosen: Cand? = null
                while (idx < list.size) {
                    val c = list[idx++]
                    val k = keyOf(c.track)
                    val a = TasteEngine.artistsOf(c.track.artist).firstOrNull().orEmpty()
                    if (k in used || (artistsUsed[a] ?: 0) >= maxPerArtist) continue
                    chosen = c; break
                }
                cursor[s] = idx
                val got = chosen
                if (got == null) { remaining[i] = Triple(s, remaining[i].second, 0); continue }
                used += keyOf(got.track)
                val a = TasteEngine.artistsOf(got.track.artist).firstOrNull().orEmpty()
                artistsUsed[a] = (artistsUsed[a] ?: 0) + 1
                val entities = s.entities.ifEmpty {
                    got.genres.take(2).map { "g:$it" } + taste.artistEntity(got.track.artist)
                }
                picks += DjPick(
                    track = localCopy(got.track), tag = s.tag, why = s.why, entities = entities, explore = s.explore, genres = got.genres,
                    line = DjScript.lineFor(s.tag, s.why, got.track, got.note, first = picks.isEmpty() && intro, request = request),
                )
                remaining[i] = Triple(s, remaining[i].second, left - 1)
            }
        }
        // Keep the stretch pick off the very start; the first song should feel safe.
        val ordered = if (picks.size > 2 && picks.first().explore) picks.drop(1).let { it.take(1) + picks.first() + it.drop(1) } else picks
        return DjSet(theme = DjScript.theme(request, ordered), picks = ordered)
    }

    private var dlAt = 0L
    private var dlMap: Map<String, PlayableTrack> = emptyMap()

    /** The downloaded copy of [t] if there is one (plays with no data and no network dependence), else [t] itself. */
    fun localCopy(t: PlayableTrack): PlayableTrack {
        if (t.playbackUrl?.startsWith("file://") == true) return t
        val now = System.currentTimeMillis()
        if (now - dlAt > 30_000L) {
            dlMap = runCatching { repo.downloadedTracks().mapNotNull { d -> d.internalTrackId?.let { it to d } }.toMap() }.getOrDefault(emptyMap())
            dlAt = now
        }
        return t.internalTrackId?.let { dlMap[it] } ?: t
    }

    fun hasConnection(): Boolean = connectivity.online.value

    @Volatile private var reachAt = 0L
    @Volatile private var reachOk = false

    /** Internet being up doesn't mean the Jellyfin server is: ping it briefly and remember the answer for a minute. */
    private suspend fun serverReachable(): Boolean {
        val now = System.currentTimeMillis()
        if (now - reachAt < 60_000L) return reachOk
        reachOk = runCatching { kotlinx.coroutines.withTimeoutOrNull(3_000L) { repo.genreNames(); true } }.getOrNull() == true
        reachAt = now
        return reachOk
    }

    private fun keyOf(t: PlayableTrack) = t.internalTrackId ?: (TasteEngine.norm(t.artist) + "|" + TasteEngine.norm(t.title))

    private fun hourNow() = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)

    private suspend fun segmentsFor(request: DjRequest, online: Boolean, avoid: Set<String>, size: Int): List<Seg> {
        val genresNow = runCatching { taste.topGenresNow(4) }.getOrDefault(emptyList()).filter { "genre:$it" !in avoid }
        val profile = taste.profile()
        val artistsNow = profile.artistScores.filter { it.value > 0.3 }.entries.sortedByDescending { it.value }.take(4).map { it.key }
        val hasHistory = taste.ready
        val oldHistory = (taste.firstPlayTs() ?: Long.MAX_VALUE) < System.currentTimeMillis() - 45 * day

        fun genreSeg(g: String, count: Int, why: String = "your usual $g around now") =
            Seg("genre:$g", why, listOf(taste.genreEntity(g)), count, false) { byGenres(listOf(g), online) }
        fun exploreSeg(count: Int, genres: List<String> = genresNow.take(3), why: String = "something from your library you haven't played") =
            Seg("explore", why, emptyList(), count, true) { explore(genres, online) }
        fun memorySeg(count: Int) = Seg("memory", "from your past listening", emptyList(), count, false) { memory(online) }
        fun artistSeg(name: String, count: Int, similar: Boolean) =
            Seg("artist:${TasteEngine.norm(name)}", "$name and artists like them", listOf(taste.artistEntity(name)), count, false) { byArtist(name, similar, online) }

        return when (request) {
            DjRequest.Auto -> buildList<Seg> {
                if (!hasHistory) {
                    add(Seg("favourites", "your favourites", emptyList(), 3, false) { favourites(online) })
                    add(exploreSeg(3, emptyList()))
                } else {
                    genresNow.take(2).forEachIndexed { i, g -> add(genreSeg(g, if (i == 0) 2 else 1)) }
                    artistsNow.randomOrNull()?.let { add(artistSeg(it.split(' ').joinToString(" ") { w -> w.replaceFirstChar { c -> c.uppercase() } }, 1, similar = false)) }
                    if (oldHistory && Random.nextFloat() < 0.4f) add(memorySeg(1))
                    if (Random.nextFloat() < 0.85f) add(exploreSeg(1))
                    if (total() < 3) add(Seg("favourites", "your favourites", emptyList(), 2, false) { favourites(online) })
                }
            }
            is DjRequest.Genre -> listOf(genreSeg(request.name, 4, "${request.name}, picked for you"), exploreSeg(1, listOf(request.name), "new to you in ${request.name}"), Seg("favourites", "a favourite", emptyList(), 1, false) { favourites(online, listOf(request.name)) })
            is DjRequest.Era -> listOf(
                Seg("era:${request.label}", request.label, emptyList(), 5, false) { byYears(request.fromYear..request.toYear, genresNow, online) },
                Seg("explore", "unplayed from ${request.label}", emptyList(), 1, true) { byYears(request.fromYear..request.toYear, emptyList(), online, unplayed = true) },
            )
            DjRequest.Tops -> listOf(Seg("tops", "one of your most played", emptyList(), 5, false) { tops(online) }, Seg("favourites", "a favourite", emptyList(), 1, false) { favourites(online) })
            is DjRequest.Mood -> {
                val library = runCatching { taste.genreNames() }.getOrDefault(emptyList())
                val matched = library.map { it to moodScore(request.name, it) }.filter { it.second > 0.0 }
                    .sortedByDescending { it.second }.map { it.first }.take(6)
                listOf(
                    Seg("mood:${request.name}", "a ${request.name} pick", matched.take(3).map { taste.genreEntity(it) }, 5, false) { moodFilter(request.name, byGenres(matched, online)) },
                    Seg("explore", "new to you, ${request.name}", emptyList(), 1, true) { moodFilter(request.name, explore(matched, online)) },
                )
            }
            is DjRequest.Song -> listOf(
                Seg("seed", "the song you asked for", emptyList(), 1, false) { seed(request, online) },
                artistSeg(request.artist, 2, similar = false),
                Seg("similar", "like ${request.title}", emptyList(), 3, false) { similarToSeed(request, online) },
            )
            is DjRequest.Artist -> listOf(artistSeg(request.name, 3, similar = false), artistSeg(request.name, 3, similar = true))
            DjRequest.Discover -> listOf(exploreSeg(5, genresNow, "new to you, in genres you like"), exploreSeg(1, emptyList(), "a wildcard"))
            DjRequest.BackInTime -> listOf(memorySeg(6), genresNow.firstOrNull()?.let { genreSeg(it, 1) } ?: memorySeg(1))
        }.filterNotNull()
    }

    private fun MutableList<Seg>.total() = this.sumOf { it.count }
    private fun <T> buildList(block: MutableList<T>.() -> Unit): List<T> = mutableListOf<T>().apply(block)

    // ---- candidate sources --------------------------------------------------------------------------------

    private suspend fun fromItems(items: List<com.lastwave.app.data.jellyfin.JfItem>, note: String? = null): List<Cand> =
        runCatching { repo.playablePairs(items) }.getOrDefault(emptyList()).map { (item, t) ->
            Cand(t, item.genres.map { TasteEngine.norm(it) }, item.isFavorite, note)
        }

    /** Songs you can play with no connection: finished downloads whose genre / artist fit. */
    private fun offline(match: (PlayableTrack) -> Boolean): List<Cand> =
        repo.downloadedTracks().filter(match).map { Cand(it, taste.cachedGenres(it), false) }

    private suspend fun byGenres(genres: List<String>, online: Boolean): List<Cand> {
        if (!online) {
            val want = genres.map { TasteEngine.norm(it) }.toSet()
            return offline { t -> taste.cachedGenres(t).any { it in want } }.ifEmpty { offline { true } }
        }
        return fromItems(repo.djSongs(genres = genres, limit = 40))
    }

    private suspend fun favourites(online: Boolean, genres: List<String> = emptyList()): List<Cand> =
        if (!online) offline { true } else fromItems(repo.djSongs(genres = genres, favouritesOnly = true, limit = 30))

    /** Library songs the server has never seen played and that aren't in your play log. */
    private suspend fun explore(genres: List<String>, online: Boolean): List<Cand> {
        if (!online) return offline { true }
        val playedKeys = taste.plays(0L, System.currentTimeMillis()).map { it.key }.toHashSet()
        val items = (if (genres.isEmpty()) repo.djSongs(unplayedOnly = true, limit = 50) else repo.djSongs(genres = genres, unplayedOnly = true, limit = 50))
            .filter { "jf:${it.id}" !in playedKeys }
        return fromItems(items)
    }

    private suspend fun byYears(years: IntRange, genres: List<String>, online: Boolean, unplayed: Boolean = false): List<Cand> {
        if (!online) return offline { true }
        val list = years.toList()
        val items = if (genres.isNotEmpty()) repo.djSongs(genres = genres, years = list, unplayedOnly = unplayed, limit = 40) else emptyList()
        return fromItems(items + repo.djSongs(years = list, unplayedOnly = unplayed, limit = 40)).distinctBy { it.track.internalTrackId }
    }

    private suspend fun byArtist(name: String, similar: Boolean, online: Boolean): List<Cand> {
        val key = TasteEngine.norm(name)
        if (!online) return offline { TasteEngine.artistsOf(it.artist).firstOrNull() == key }
        val artist = repo.findArtist(name) ?: return emptyList()
        val ids = if (similar) (runCatching { repo.similarArtists(artist.id, 6) }.getOrDefault(emptyList()).map { it.id } + yourCompany(name)).distinct() else listOf(artist.id)
        if (ids.isEmpty()) return emptyList()
        return fromItems(repo.djSongs(artistIds = ids, limit = 40))
    }

    /** Server ids of the artists you tend to play alongside [name] (from your own listening), when the history shows any. */
    private suspend fun yourCompany(name: String): List<String> {
        if (!runCatching { graph.ensure() }.getOrDefault(false)) return emptyList()
        return graph.similar(name, 5).mapNotNull { (n, _) -> runCatching { repo.findArtist(n)?.id }.getOrNull() }
    }

    private suspend fun seed(r: DjRequest.Song, online: Boolean): List<Cand> {
        val id = r.itemId ?: return runCatching { repo.findSong(r.title, r.artist) }.getOrNull()?.let { listOf(Cand(it, taste.cachedGenres(it), false)) }.orEmpty()
        val pair = runCatching { repo.playableByItemId(id) }.getOrNull() ?: return emptyList()
        return listOf(Cand(pair.second, pair.first.genres.map { TasteEngine.norm(it) }, pair.first.isFavorite))
    }

    private suspend fun similarToSeed(r: DjRequest.Song, online: Boolean): List<Cand> {
        if (!online) return offline { true }
        val pair = r.itemId?.let { runCatching { repo.playableByItemId(it) }.getOrNull() }
        val genres = pair?.first?.genres.orEmpty().take(2)
        val artistIds = (runCatching { repo.findArtist(r.artist)?.id?.let { repo.similarArtists(it, 5) } }.getOrNull().orEmpty().map { it.id } + yourCompany(r.artist)).distinct()
        val a = if (genres.isNotEmpty()) repo.djSongs(genres = genres, limit = 30) else emptyList()
        val b = if (artistIds.isNotEmpty()) repo.djSongs(artistIds = artistIds, limit = 30) else emptyList()
        return fromItems(a + b).distinctBy { it.track.internalTrackId }
    }

    /** Your most played songs from the last three months. */
    private suspend fun tops(online: Boolean): List<Cand> {
        val now = System.currentTimeMillis()
        val rows = taste.plays(now - 90 * day, now).filter { it.outcome == 2 }
        val top = rows.groupBy { it.key }.entries.sortedByDescending { it.value.size }.take(25)
        return resolve(top.map { it.key to it.value.first() }, online, "one of your most played")
    }

    /** Songs you played around now in earlier years, or a few months back: "same time last year" first. */
    private suspend fun memory(online: Boolean): List<Cand> {
        val now = System.currentTimeMillis()
        val windows = listOf(
            "around this time last year" to (now - 365 * day - 21 * day to now - 365 * day + 21 * day),
            "around this time two years ago" to (now - 730 * day - 21 * day to now - 730 * day + 21 * day),
            "a few months back" to (now - 150 * day to now - 60 * day),
        )
        for ((note, range) in windows) {
            val rows = taste.plays(range.first, range.second).filter { it.outcome >= 1 }
            if (rows.size < 5) continue
            val top = rows.groupBy { it.key }.entries.sortedByDescending { it.value.size }.take(25)
            val cands = resolve(top.map { it.key to it.value.first() }, online, note)
            if (cands.size >= 3) return cands
        }
        return emptyList()
    }

    private suspend fun resolve(rows: List<Pair<String, com.lastwave.app.data.taste.PlayRow>>, online: Boolean, note: String): List<Cand> {
        if (!online) {
            val keys = rows.map { it.first }.toSet()
            return offline { (it.internalTrackId ?: "") in keys || ("jf:" + (it.jellyfinItemIdOrNull() ?: "")) in keys }.map { Cand(it.track, it.genres, it.favourite, note) }
        }
        return coroutineScope {
            rows.map { (key, row) ->
                async {
                    runCatching {
                        if (key.startsWith("jf:")) repo.playableByItemId(key.removePrefix("jf:"))?.let { Cand(it.second, it.first.genres.map { g -> TasteEngine.norm(g) }, it.first.isFavorite, note) }
                        else repo.findSong(row.title, row.artist)?.let { Cand(it, row.genres, false, note) }
                    }.getOrNull()
                }
            }.mapNotNull { it.await() }
        }
    }
}

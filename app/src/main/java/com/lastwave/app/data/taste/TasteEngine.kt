package com.lastwave.app.data.taste

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.lastwave.app.data.jellyfin.JellyConnectivity
import com.lastwave.app.data.jellyfin.JellyfinRepository
import com.lastwave.app.data.jellyfin.jellyfinItemIdOrNull
import com.lastwave.app.playback.MediaType
import com.lastwave.app.playback.PlayableTrack
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import java.util.Calendar
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt
import kotlin.math.tanh
import kotlin.random.Random

/** Where the endless radio gets its songs. */
enum class RadioSource(val label: String) {
    LIBRARY("Your library"), DOWNLOADS("Your downloads"), YOUTUBE("YouTube");

    companion object {
        private fun prefs(c: Context) = c.getSharedPreferences("jw_radio", Context.MODE_PRIVATE)
        fun get(c: Context): RadioSource = runCatching { valueOf(prefs(c).getString("src", LIBRARY.name)!!) }.getOrDefault(LIBRARY)
        fun set(c: Context, s: RadioSource) = prefs(c).edit().putString("src", s.name).apply()
    }
}

/** One finished (or skipped) play. outcome: 2 = played through, 1 = partly, 0 = skipped early. */
private class Ev(val ts: Long, val key: String, val artists: List<String>, val genres: List<String>, val outcome: Int, val ratio: Float)

private class TasteDb(context: Context) : SQLiteOpenHelper(context, "jw_taste.db", null, 2) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE plays(id INTEGER PRIMARY KEY AUTOINCREMENT, ts INTEGER NOT NULL, key TEXT, title TEXT, artist TEXT, album TEXT, " +
                "genres TEXT, listened INTEGER, duration INTEGER, outcome INTEGER, source TEXT, tz INTEGER)",
        )
        db.execSQL("CREATE INDEX plays_ts ON plays(ts)")
    }
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) db.execSQL("ALTER TABLE plays ADD COLUMN tz INTEGER")
    }
}

/**
 * Learns what you like from what you actually do: finished songs raise artists and genres (more at the hours you
 * usually listen to them), early skips lower them. A skip fades after a few days, and fades slower each time you
 * skip the same thing again, so something you keep skipping stays away longer before it gets another chance.
 * Used by shuffle, the feed shelves and the library / downloads radio.
 */
@Singleton
class TasteEngine @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repo: JellyfinRepository,
    private val connectivity: JellyConnectivity,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val db = TasteDb(context)
    private val events = ArrayList<Ev>()
    private val genresByKey = ConcurrentHashMap<String, List<String>>()
    private val allGenres = java.util.concurrent.atomic.AtomicReference<List<String>>(emptyList())
    private val rawGenre = ConcurrentHashMap<String, String>()
    @Volatile private var loaded = false

    init { scope.launch { load() } }

    /** Enough history to say something useful. */
    val ready: Boolean get() = loaded && synchronized(events) { events.size >= MIN_EVENTS }
    fun eventCount(): Int = synchronized(events) { events.size }

    private fun load() {
        runCatching {
            db.readableDatabase.rawQuery(
                "SELECT ts, key, artist, genres, outcome, listened, duration FROM plays WHERE ts >= ? ORDER BY ts DESC LIMIT $MAX_EVENTS",
                arrayOf(context.getSharedPreferences("jw_taste", Context.MODE_PRIVATE).getLong("learnFrom", 0L).toString()),
            ).use { c ->
                val list = ArrayList<Ev>()
                while (c.moveToNext()) {
                    val genres = c.getString(3).orEmpty().split('|').filter { it.isNotBlank() }
                    val dur = c.getLong(6).coerceAtLeast(1L)
                    list += Ev(c.getLong(0), c.getString(1).orEmpty(), artistsOf(c.getString(2).orEmpty()), genres, c.getInt(4), (c.getLong(5).toFloat() / dur).coerceIn(0f, 1f))
                    if (genres.isNotEmpty()) genresByKey[c.getString(1).orEmpty()] = genres
                }
                list.reverse()
                synchronized(events) { events.clear(); events.addAll(list) }
            }
        }
        loaded = true
    }

    // ---- learning ----------------------------------------------------------------------------------------

    fun record(track: PlayableTrack, positionMs: Long, durationMs: Long, completed: Boolean) {
        if (track.mediaType != MediaType.SONG || positionMs <= 0L) return
        scope.launch {
            val ratio = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 1f
            val outcome = when {
                completed -> 2
                positionMs < 30_000L || ratio < 0.35f -> 0
                else -> 1
            }
            val key = keyOf(track)
            val genres = genresOf(track)
            val now = System.currentTimeMillis()
            synchronized(events) {
                events.add(Ev(now, key, artistsOf(track.artist), genres, outcome, ratio))
                if (events.size > MAX_EVENTS) events.removeAt(0)
            }
            runCatching {
                db.writableDatabase.insert("plays", null, ContentValues().apply {
                    put("ts", now); put("key", key); put("title", track.title); put("artist", track.artist); put("album", track.album)
                    put("genres", genres.joinToString("|")); put("listened", positionMs); put("duration", durationMs)
                    put("outcome", outcome); put("source", if (key.startsWith("jf:")) "jellyfin" else "other")
                    put("tz", java.util.TimeZone.getDefault().getOffset(now) / 60_000)
                })
            }
        }
    }

    /** Forgets what suggestions learned. The play log stays, so the stats pages keep their history. */
    fun reset() {
        synchronized(events) { events.clear() }
        genresByKey.clear()
        context.getSharedPreferences("jw_taste", Context.MODE_PRIVATE).edit().putLong("learnFrom", System.currentTimeMillis()).apply()
    }

    // ---- stats -------------------------------------------------------------------------------------------

    /** Every logged play between [from] and [to] (epoch ms), oldest first. */
    fun plays(from: Long, to: Long): List<PlayRow> = runCatching {
        db.readableDatabase.rawQuery(
            "SELECT ts, key, title, artist, album, genres, listened, duration, outcome, tz FROM plays WHERE ts >= ? AND ts < ? ORDER BY ts",
            arrayOf(from.toString(), to.toString()),
        ).use { c ->
            val out = ArrayList<PlayRow>()
            while (c.moveToNext()) {
                out += PlayRow(
                    c.getLong(0), c.getString(1).orEmpty(), c.getString(2).orEmpty(), c.getString(3).orEmpty(), c.getString(4).orEmpty(),
                    c.getString(5).orEmpty().split('|').filter { it.isNotBlank() }, c.getLong(6), c.getLong(7), c.getInt(8),
                    if (c.isNull(9)) null else c.getInt(9),
                )
            }
            out
        }
    }.getOrDefault(emptyList())

    /** Artists (normalised) played before [ts]; used to count how many are new in a period. */
    fun artistsBefore(ts: Long): Set<String> = runCatching {
        db.readableDatabase.rawQuery("SELECT DISTINCT artist FROM plays WHERE ts < ?", arrayOf(ts.toString())).use { c ->
            val out = HashSet<String>()
            while (c.moveToNext()) artistsOf(c.getString(0).orEmpty()).firstOrNull()?.let(out::add)
            out
        }
    }.getOrDefault(emptySet())

    fun firstPlayTs(): Long? = runCatching {
        db.readableDatabase.rawQuery("SELECT MIN(ts) FROM plays", null).use { c -> if (c.moveToFirst() && !c.isNull(0)) c.getLong(0) else null }
    }.getOrNull()

    // ---- genres ------------------------------------------------------------------------------------------

    private fun keyOf(t: PlayableTrack): String = t.jellyfinItemIdOrNull()?.let { "jf:$it" } ?: (norm(t.artist) + "|" + norm(t.title))

    fun cachedGenres(t: PlayableTrack): List<String> = genresByKey[keyOf(t)].orEmpty()

    private suspend fun genresOf(t: PlayableTrack): List<String> {
        val key = keyOf(t)
        genresByKey[key]?.let { return it }
        val id = t.jellyfinItemIdOrNull() ?: return emptyList()
        if (!connectivity.online.value) return emptyList()
        val s = repo.currentSession() ?: return emptyList()
        val g = runCatching { repo.api().item(s, id).genres.map { norm(it) }.filter { it.isNotBlank() } }.getOrNull() ?: return emptyList()
        genresByKey[key] = g
        return g
    }

    private suspend fun genreList(): List<String> {
        allGenres.get().takeIf { it.isNotEmpty() }?.let { return it }
        val g = runCatching { repo.genreNames() }.getOrNull().orEmpty()
        g.forEach { rawGenre[norm(it)] = it }
        allGenres.set(g)
        return g
    }

    // ---- scoring -----------------------------------------------------------------------------------------

    private class Acc { var pos = 0.0; var neg = 0.0 }

    inner class Profile internal constructor(private val now: Long) {
        private val artist = HashMap<String, Acc>()
        private val genre = HashMap<String, Acc>()
        private val lastArtist = HashMap<String, Long>()
        private val lastTrack = HashMap<String, Long>()
        val genreScores: Map<String, Double> get() = genre.mapValues { score(it.value) }

        init {
            val evs = synchronized(events) { ArrayList(events) }
            val cal = Calendar.getInstance().apply { timeInMillis = now }
            val nowHour = cal.get(Calendar.HOUR_OF_DAY) + cal.get(Calendar.MINUTE) / 60.0
            val nowWeekend = cal.get(Calendar.DAY_OF_WEEK).let { it == Calendar.SATURDAY || it == Calendar.SUNDAY }
            // Skip streaks (newest first): how many skips in a row, with no full listen in between.
            val streak = HashMap<String, Int>()
            val streakDone = HashSet<String>()
            for (e in evs.asReversed()) {
                for (k in entities(e)) {
                    if (k in streakDone) continue
                    if (e.outcome == 0) streak[k] = (streak[k] ?: 0) + 1 else streakDone += k
                }
            }
            val c = Calendar.getInstance()
            for (e in evs) {
                val ageDays = (now - e.ts) / 86_400_000.0
                c.timeInMillis = e.ts
                val h = c.get(Calendar.HOUR_OF_DAY) + c.get(Calendar.MINUTE) / 60.0
                val d = Math.abs(h - nowHour).let { min(it, 24 - it) }
                val weekend = c.get(Calendar.DAY_OF_WEEK).let { it == Calendar.SATURDAY || it == Calendar.SUNDAY }
                val cw = (0.35 + 0.65 * exp(-(d * d) / (2 * 2.5 * 2.5))) * (if (weekend == nowWeekend) 1.0 else 0.8)
                for (k in entities(e)) {
                    val acc = (if (k.startsWith("a:")) artist else genre).getOrPut(k.substring(2)) { Acc() }
                    if (e.outcome >= 1) {
                        acc.pos += (if (e.outcome == 2) 1.0 else 0.35) * 0.5.pow(ageDays / 45.0) * cw
                    } else {
                        // 3 days, then 6, 12, 24 as skips of the same thing pile up.
                        val halfLife = 3.0 * 2.0.pow((min(streak[k] ?: 1, 4) - 1).toDouble())
                        acc.neg += 0.5.pow(ageDays / halfLife) * sqrt(cw)
                    }
                }
                e.artists.forEach { lastArtist[it] = e.ts }
                lastTrack[e.key] = e.ts
            }
        }

        private fun entities(e: Ev) = e.artists.map { "a:$it" } + e.genres.map { "g:$it" }
        private fun score(a: Acc?) = if (a == null) 0.0 else tanh(a.pos / 2.5) - 0.9 * tanh(a.neg / 1.5)
        private fun evidence(a: Acc?) = if (a == null) 0.0 else a.pos + a.neg

        fun artistScore(name: String) = score(artist[name])
        fun genreScore(name: String) = score(genre[name])
        fun genreEvidence(name: String) = evidence(genre[name])

        /** Higher = more likely to be wanted right now. [explore] raises the pull of things you haven't heard much. */
        fun score(track: PlayableTrack, genres: List<String>, favourite: Boolean, explore: Double = 0.5): Double {
            val artists = artistsOf(track.artist)
            val a = artists.take(2).map { artistScore(it) }.maxOrNull() ?: 0.0
            val g = if (genres.isEmpty()) 0.0 else genres.map { genreScore(it) }.average()
            val base = if (genres.isEmpty()) a else 0.55 * a + 0.45 * g
            val evid = artists.take(1).sumOf { evidence(artist[it]) } + genres.take(2).sumOf { evidence(genre[it]) }
            var s = base + (if (favourite) 0.2 else 0.0) + explore * 0.35 / (1.0 + evid)
            artists.firstOrNull()?.let { lastArtist[it] }?.let { if (now - it < 45 * 60_000L) s -= 0.35 }
            lastTrack[keyOf(track)]?.let { if (now - it < 24 * 3_600_000L) s -= 1.2 }
            return s
        }
    }

    fun profile() = Profile(System.currentTimeMillis())

    /** Random order where higher scores tend to come first (weighted sampling without replacement). */
    private fun weightedOrder(scores: List<Double>): List<Int> {
        val keys = scores.map { ln(Random.nextDouble().coerceAtLeast(1e-12)) / exp(2.2 * it) }
        return scores.indices.sortedByDescending { keys[it] }
    }

    // ---- shuffle -----------------------------------------------------------------------------------------

    /** A taste-weighted shuffle of [indices], or null until there is enough history (then the plain shuffle is used). */
    fun shuffled(indices: List<Int>, trackAt: (Int) -> PlayableTrack?): List<Int>? {
        if (!ready || indices.size < 3) return null
        val p = profile()
        val tracks = indices.map { trackAt(it) ?: return null }
        val scores = tracks.map { p.score(it, cachedGenres(it), favourite = false, explore = 0.4) }
        return weightedOrder(scores).map { indices[it] }
    }

    // ---- feed shelves ------------------------------------------------------------------------------------

    /** Genres you tend to enjoy around this time of day, best first. */
    suspend fun topGenresNow(n: Int): List<String> {
        genreList()
        return profile().genreScores.filter { it.value > 0.15 }.entries.sortedByDescending { it.value }.take(n).map { raw(it.key) }
    }

    /** The server's spelling of a genre we only know in normalised form. */
    private fun raw(g: String) = rawGenre[g] ?: g

    /** A genre you haven't tried much (or whose skips have faded), for "something different". */
    suspend fun explorationGenre(): String? {
        val p = profile()
        val options = genreList().filter { p.genreScore(norm(it)) > -0.25 && p.genreEvidence(norm(it)) < 3.0 }
        return options.randomOrNull()
    }
    private suspend fun ensureGenres() { genreList() }

    // ---- radio -------------------------------------------------------------------------------------------

    fun radioTakesOver(): Boolean = RadioSource.get(context) != RadioSource.YOUTUBE || !connectivity.online.value

    /** The next [limit] songs for the endless radio from your library or downloads. */
    suspend fun radioBatch(queue: List<PlayableTrack>, limit: Int = 25): List<PlayableTrack> {
        val source = if (!connectivity.online.value) RadioSource.DOWNLOADS else RadioSource.get(context)
        val have = queue.mapNotNull { it.internalTrackId ?: (norm(it.artist) + "|" + norm(it.title)) }.toHashSet()
        val p = profile()
        val picked: List<Pair<PlayableTrack, Double>> = if (source == RadioSource.DOWNLOADS) {
            repo.downloadedTracks().filter { (it.internalTrackId ?: "") !in have }
                .map { it to p.score(it, cachedGenres(it), favourite = false) }
        } else {
            ensureGenres()
            val seed = queue.lastOrNull()
            val seedGenres = seed?.let { runCatching { genresOf(it) }.getOrNull() }.orEmpty()
            val pool = LinkedHashSet<String>()
            pool += seedGenres.take(2)
            val top = p.genreScores.filter { it.value > 0.1 }.entries.sortedByDescending { it.value }.map { it.key }
            pool += top.take(3)
            val genres = pool.toList().take(4)
            val fresh = explorationGenre()
            val items = coroutineScope {
                val byGenre = genres.map { g -> async { runCatching { repo.randomSongs(listOf(raw(g)), 40) }.getOrDefault(emptyList()) } }
                val extra = async { runCatching { repo.randomSongs(if (fresh != null) listOf(fresh) else emptyList(), 25) }.getOrDefault(emptyList()) }
                val fav = async { runCatching { repo.randomSongs(emptyList(), 20, favouritesOnly = true) }.getOrDefault(emptyList()) }
                byGenre.flatMap { it.await() } + extra.await() + fav.await()
            }.distinctBy { it.id }
            runCatching { repo.playablePairs(items) }.getOrDefault(emptyList())
                .filter { (_, t) -> (t.internalTrackId ?: "") !in have }
                .map { (item, t) ->
                    val g = item.genres.map { norm(it) }
                    item.genres.forEach { rawGenre[norm(it)] = it }
                    genresByKey["jf:${item.id}"] = g
                    t to p.score(t, g, favourite = item.isFavorite, explore = if (fresh != null && g.contains(norm(fresh))) 1.0 else 0.5)
                }
        }
        // Weighted pick, at most two songs per artist in one batch.
        val order = weightedOrder(picked.map { it.second })
        val perArtist = HashMap<String, Int>()
        val out = ArrayList<PlayableTrack>()
        for (i in order) {
            val t = picked[i].first
            val a = artistsOf(t.artist).firstOrNull() ?: ""
            if ((perArtist[a] ?: 0) >= 2) continue
            perArtist[a] = (perArtist[a] ?: 0) + 1
            out += t
            if (out.size >= limit) break
        }
        return out
    }

    companion object {
        private const val MAX_EVENTS = 6000
        private const val MIN_EVENTS = 20
        fun norm(s: String) = s.lowercase().replace(Regex("[^\\p{L}\\p{Nd}]+"), " ").trim()
        fun artistsOf(raw: String): List<String> =
            raw.split(Regex(",|&| feat\\.? | ft\\.? | x ", RegexOption.IGNORE_CASE)).map { norm(it) }.filter { it.isNotBlank() }.take(3)
    }
}

/** Reached from the player without changing its constructor. */
object TasteHook {
    @dagger.hilt.EntryPoint
    @dagger.hilt.InstallIn(dagger.hilt.components.SingletonComponent::class)
    interface Entry { fun taste(): TasteEngine }

    @Volatile private var engine: TasteEngine? = null
    fun get(context: Context): TasteEngine? = engine ?: runCatching {
        dagger.hilt.android.EntryPointAccessors.fromApplication(context.applicationContext, Entry::class.java).taste()
    }.getOrNull()?.also { engine = it }

    fun record(context: Context, t: PlayableTrack, positionMs: Long, durationMs: Long, completed: Boolean) {
        get(context)?.record(t, positionMs, durationMs, completed)
    }

    /** Taste-weighted order of [indices]; falls back to a plain shuffle. */
    fun shuffled(context: Context, indices: List<Int>, trackAt: (Int) -> PlayableTrack?): List<Int> =
        runCatching { get(context)?.shuffled(indices, trackAt) }.getOrNull() ?: indices.shuffled()

    /** Songs for the radio when it should come from the library or downloads; null = use YouTube as before. */
    suspend fun radio(context: Context, queue: List<PlayableTrack>): List<PlayableTrack>? {
        val e = get(context) ?: return null
        if (!e.radioTakesOver()) return null
        return runCatching { e.radioBatch(queue) }.getOrNull()
    }

    fun radioTakesOver(context: Context): Boolean = get(context)?.radioTakesOver() == true
}

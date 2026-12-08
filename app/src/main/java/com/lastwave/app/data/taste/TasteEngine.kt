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
/** [returned]: it was skipped, then you came back to it soon after, so it was the wrong moment rather than a bad song. */
private class Ev(
    val ts: Long, val key: String, val artists: List<String>, val genres: List<String>, val outcome: Int, val ratio: Float,
    val listenedMs: Long = 0L, var returned: Boolean = false, val activity: String? = null,
)

/** A thumb or category skip. [entities] are "a:artist" / "g:genre" keys; kind is up, down or cat. */
private class Fb(val ts: Long, val kind: String, val entities: List<String>)

private class TasteDb(context: Context) : SQLiteOpenHelper(context, "jw_taste.db", null, 6) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE plays(id INTEGER PRIMARY KEY AUTOINCREMENT, ts INTEGER NOT NULL, key TEXT, title TEXT, artist TEXT, album TEXT, " +
                "genres TEXT, listened INTEGER, duration INTEGER, outcome INTEGER, source TEXT, tz INTEGER, artwork TEXT)",
        )
        db.execSQL("CREATE INDEX plays_ts ON plays(ts)")
        db.execSQL("ALTER TABLE plays ADD COLUMN returned INTEGER DEFAULT 0")
        db.execSQL("ALTER TABLE plays ADD COLUMN activity TEXT")
        JwContext.COLUMNS.forEach { db.execSQL("ALTER TABLE plays ADD COLUMN $it") }
        createFeedback(db)
    }
    private fun createFeedback(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS feedback(id INTEGER PRIMARY KEY AUTOINCREMENT, ts INTEGER NOT NULL, kind TEXT, entities TEXT)")
    }
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) db.execSQL("ALTER TABLE plays ADD COLUMN tz INTEGER")
        if (oldVersion < 3) db.execSQL("ALTER TABLE plays ADD COLUMN artwork TEXT")
        if (oldVersion < 4) {
            db.execSQL("ALTER TABLE plays ADD COLUMN returned INTEGER DEFAULT 0")
            createFeedback(db)
        }
        if (oldVersion < 5) db.execSQL("ALTER TABLE plays ADD COLUMN activity TEXT")
        if (oldVersion < 6) JwContext.COLUMNS.forEach { db.execSQL("ALTER TABLE plays ADD COLUMN $it") }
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
    private val feedbackLog = ArrayList<Fb>()
    private val tastePrefs = context.getSharedPreferences("jw_taste", Context.MODE_PRIVATE)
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
                "SELECT ts, key, artist, genres, outcome, listened, duration, returned, activity FROM plays WHERE ts >= ? ORDER BY ts DESC LIMIT $MAX_EVENTS",
                arrayOf(context.getSharedPreferences("jw_taste", Context.MODE_PRIVATE).getLong("learnFrom", 0L).toString()),
            ).use { c ->
                val list = ArrayList<Ev>()
                while (c.moveToNext()) {
                    val genres = c.getString(3).orEmpty().split('|').filter { it.isNotBlank() }
                    val dur = c.getLong(6).coerceAtLeast(1L)
                    list += Ev(c.getLong(0), c.getString(1).orEmpty(), artistsOf(c.getString(2).orEmpty()), genres, c.getInt(4), (c.getLong(5).toFloat() / dur).coerceIn(0f, 1f), c.getLong(5), c.getInt(7) == 1, c.getString(8))
                    if (genres.isNotEmpty()) genresByKey[c.getString(1).orEmpty()] = genres
                }
                list.reverse()
                synchronized(events) { events.clear(); events.addAll(list) }
            }
            db.readableDatabase.rawQuery(
                "SELECT ts, kind, entities FROM feedback WHERE ts >= ? ORDER BY ts",
                arrayOf(tastePrefs.getLong("learnFrom", 0L).toString()),
            ).use { c ->
                val fbs = ArrayList<Fb>()
                while (c.moveToNext()) fbs += Fb(c.getLong(0), c.getString(1).orEmpty(), c.getString(2).orEmpty().split('|').filter { it.isNotBlank() })
                synchronized(feedbackLog) { feedbackLog.clear(); feedbackLog.addAll(fbs) }
            }
        }
        loaded = true
    }

    // ---- learning ----------------------------------------------------------------------------------------

    fun record(track: PlayableTrack, positionMs: Long, durationMs: Long, completed: Boolean) {
        if (track.mediaType != MediaType.SONG || positionMs <= 0L) return
        val src = PlaySource.label()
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
            val act = JwActivity.current(context)
            var returnedTs: Long? = null
            var prevKey: String? = null; var gapMs = 0L; var sess = 0L; var sidx = 0
            synchronized(events) {
                val pe = events.lastOrNull()
                prevKey = pe?.key; gapMs = if (pe != null) now - pe.ts else 0L
                JwContext.session(now, pe?.ts).let { sess = it.first; sidx = it.second }
                // Skipped this exact song in the last 20 minutes and now it's back: that skip was about the moment, not the song.
                val earlier = events.lastOrNull { it.key == key && it.outcome == 0 && !it.returned && now - it.ts < 20 * 60_000L }
                if (earlier != null && outcome >= 1) { earlier.returned = true; returnedTs = earlier.ts }
                events.add(Ev(now, key, artistsOf(track.artist), genres, outcome, ratio, positionMs, activity = act))
                if (events.size > MAX_EVENTS) events.removeAt(0)
            }
            returnedTs?.let { ts ->
                runCatching { db.writableDatabase.execSQL("UPDATE plays SET returned = 1 WHERE key = ? AND ts = ?", arrayOf<Any>(key, ts)) }
            }
            runCatching {
                db.writableDatabase.insert("plays", null, ContentValues().apply {
                    put("ts", now); put("key", key); put("title", track.title); put("artist", track.artist); put("album", track.album)
                    put("genres", genres.joinToString("|")); put("listened", positionMs); put("duration", durationMs)
                    put("outcome", outcome); put("source", if (key.startsWith("jf:")) "jellyfin" else "other")
                    put("tz", java.util.TimeZone.getDefault().getOffset(now) / 60_000); put("artwork", track.artworkUrl); put("activity", act)
                    JwContext.stamp(context, this, src, prevKey, gapMs, sess, sidx)
                })
            }
            runCatching { JwMood.maybePrompt(context) }
        }
    }

    /** Forgets what suggestions learned. The play log stays, so the stats pages keep their history. */
    fun reset() {
        synchronized(events) { events.clear() }
        synchronized(feedbackLog) { feedbackLog.clear() }
        tastePrefs.edit().remove("forgotten").apply()
        genresByKey.clear()
        context.getSharedPreferences("jw_taste", Context.MODE_PRIVATE).edit().putLong("learnFrom", System.currentTimeMillis()).apply()
    }

    // ---- stats -------------------------------------------------------------------------------------------

    /** Plays that have a place (for the listening map), newest first. */
    fun mapPlays(): List<MapPlay> = MapData.load(db.readableDatabase)

    /** Every logged play between [from] and [to] (epoch ms), oldest first. */
    fun plays(from: Long, to: Long): List<PlayRow> = runCatching {
        db.readableDatabase.rawQuery(
            "SELECT ts, key, title, artist, album, genres, listened, duration, outcome, tz, artwork FROM plays WHERE ts >= ? AND ts < ? ORDER BY ts",
            arrayOf(from.toString(), to.toString()),
        ).use { c ->
            val out = ArrayList<PlayRow>()
            while (c.moveToNext()) {
                out += PlayRow(
                    c.getLong(0), c.getString(1).orEmpty(), c.getString(2).orEmpty(), c.getString(3).orEmpty(), c.getString(4).orEmpty(),
                    c.getString(5).orEmpty().split('|').filter { it.isNotBlank() }, c.getLong(6), c.getLong(7), c.getInt(8),
                    if (c.isNull(9)) null else c.getInt(9), c.getString(10),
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

    // ---- feedback from the DJ, forgetting, and the "what I've learned" report ------------------------------

    /**
     * A thumb on a DJ pick ("up" / "down"), or a skipped category ("cat"). [entities] are "a:artist" / "g:genre"
     * keys, e.g. [genreEntity] for "rock". Down on a song you did enjoy means "good song, wrong idea".
     */
    fun feedback(kind: String, entities: List<String>) {
        if (entities.isEmpty()) return
        val now = System.currentTimeMillis()
        synchronized(feedbackLog) { feedbackLog.add(Fb(now, kind, entities)) }
        scope.launch {
            runCatching {
                db.writableDatabase.insert("feedback", null, ContentValues().apply {
                    put("ts", now); put("kind", kind); put("entities", entities.joinToString("|"))
                })
            }
        }
    }

    fun genreEntity(genre: String) = "g:" + norm(genre)
    fun artistEntity(artist: String) = "a:" + (artistsOf(artist).firstOrNull() ?: norm(artist))

    /** Stop letting this artist / genre influence suggestions (until restored). The play log itself is untouched. */
    fun forget(entity: String) {
        tastePrefs.edit().putStringSet("forgotten", (tastePrefs.getStringSet("forgotten", emptySet()).orEmpty() + entity)).apply()
    }

    fun restoreForgotten() { tastePrefs.edit().remove("forgotten").apply() }

    // Read-only hooks for the detailed "What I've learned" cards (TasteInsights.kt).
    internal fun insightDb() = db.readableDatabase
    internal fun forgottenKeys(): Set<String> = tastePrefs.getStringSet("forgotten", emptySet()).orEmpty()
    internal fun learnFromTs(): Long = tastePrefs.getLong("learnFrom", 0L)
    internal fun genreLabel(g: String): String = raw(g)

    /** A readable summary of what has been learned and why. Cheap enough to call when the screen opens. */
    suspend fun learned(): Learned {
        genreList()
        val evs = synchronized(events) { ArrayList(events) }
        val fbs = synchronized(feedbackLog) { ArrayList(feedbackLog) }
        val forgotten = tastePrefs.getStringSet("forgotten", emptySet()).orEmpty()
        val profile = profile()
        val cal = Calendar.getInstance()

        class Tally { var plays = 0; var full = 0; var skips = 0; var weight = 0.0 }
        val overall = HashMap<String, Tally>()
        val parts = DayPart.entries.associateWith { HashMap<String, Tally>() }
        val partPlays = HashMap<DayPart, Int>()
        for (e in evs) {
            cal.timeInMillis = e.ts
            val part = DayPart.of(cal.get(Calendar.HOUR_OF_DAY))
            partPlays[part] = (partPlays[part] ?: 0) + 1
            val keys = e.artists.take(1).map { "a:$it" } + e.genres.map { "g:$it" }
            for (k in keys) {
                if (k in forgotten) continue
                for (map in listOf(overall, parts.getValue(part))) {
                    val t = map.getOrPut(k) { Tally() }
                    t.plays++
                    if (e.outcome == 2) { t.full++; t.weight += 1.0 } else if (e.outcome == 1) t.weight += 0.35
                    else if (!e.returned) t.skips++
                }
            }
        }
        fun label(k: String) = pretty(k) { raw(it) }

        val dayParts = DayPart.entries.map { part ->
            val map = parts.getValue(part)
            fun top(prefix: String) = map.filter { it.key.startsWith(prefix) && it.value.weight > 0.5 }.entries
                .sortedByDescending { it.value.weight }.take(3)
                .map { LearnedItem(label(it.key), "${it.value.full} full plays", it.key) }
            DayLearned(part, partPlays[part] ?: 0, top("g:"), top("a:"))
        }

        val actTallies = JwActivity.labels.keys.associateWith { HashMap<String, Tally>() }
        val actPlays = HashMap<String, Int>()
        for (e in evs) {
            val a = e.activity ?: continue
            val map = actTallies[a] ?: continue
            actPlays[a] = (actPlays[a] ?: 0) + 1
            for (k in e.artists.take(1).map { "a:$it" } + e.genres.map { "g:$it" }) {
                if (k in forgotten) continue
                val t = map.getOrPut(k) { Tally() }
                t.plays++
                if (e.outcome == 2) { t.full++; t.weight += 1.0 } else if (e.outcome == 1) t.weight += 0.35 else if (!e.returned) t.skips++
            }
        }
        val activities = JwActivity.labels.map { (id, name) ->
            val map = actTallies.getValue(id)
            fun top(prefix: String) = map.filter { it.key.startsWith(prefix) && it.value.weight > 0.5 }.entries
                .sortedByDescending { it.value.weight }.take(3).map { LearnedItem(label(it.key), "${it.value.full} full plays", it.key) }
            ActivityLearned(id, name, actPlays[id] ?: 0, top("g:"), top("a:"))
        }

        val loved = overall.keys.filter { overall.getValue(it).plays >= 3 }
            .map { it to (if (it.startsWith("a:")) profile.artistScore(it.substring(2)) else profile.genreScore(it.substring(2))) }
            .filter { it.second > 0.4 }.sortedByDescending { it.second }.take(8)
            .map { (k, _) -> LearnedItem(label(k), "${overall.getValue(k).full} full plays, ${overall.getValue(k).skips} skips", k) }

        val avoided = overall.filter { (_, t) -> t.skips >= 3 && t.skips >= t.plays * 0.5 }.entries
            .sortedByDescending { it.value.skips }.take(8)
            .map { LearnedItem(label(it.key), "skipped ${it.value.skips} of ${it.value.plays} plays", it.key) }

        val returned = runCatching {
            db.readableDatabase.rawQuery(
                "SELECT title, artist, COUNT(*) c FROM plays WHERE returned = 1 GROUP BY key ORDER BY c DESC, MAX(ts) DESC LIMIT 8", null,
            ).use { c ->
                val out = ArrayList<LearnedItem>()
                while (c.moveToNext()) out += LearnedItem(c.getString(0).orEmpty(), "${c.getString(1).orEmpty()} · skipped, then came back")
                out
            }
        }.getOrDefault(emptyList())

        val catCounts = HashMap<String, Int>()
        for (f in fbs) if (f.kind == "cat") f.entities.forEach { catCounts[it] = (catCounts[it] ?: 0) + 1 }
        val categorySkips = catCounts.entries.sortedByDescending { it.value }.take(8)
            .map { LearnedItem(label(it.key), "skipped as a category ${it.value}×", it.key) }

        val firstTs = evs.firstOrNull()?.ts ?: System.currentTimeMillis()
        return Learned(
            plays = evs.size, days = ((System.currentTimeMillis() - firstTs) / 86_400_000L).toInt() + 1, ready = ready,
            dayParts = dayParts, activities = activities, loved = loved, avoided = avoided, returned = returned, categorySkips = categorySkips,
            thumbsUp = fbs.count { it.kind == "up" }, thumbsDown = fbs.count { it.kind == "down" }, forgotten = forgotten.toList(),
        )
    }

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

    /** How much a skip counts: dumped within seconds is a clear no; skipped late in the song is barely one. */
    private fun skipWeight(e: Ev): Double = when {
        e.listenedMs < 8_000L -> 1.0
        e.listenedMs < 30_000L -> 0.8
        else -> 0.5
    }

    inner class Profile internal constructor(private val now: Long) {
        private val artist = HashMap<String, Acc>()
        private val genre = HashMap<String, Acc>()
        private val lastArtist = HashMap<String, Long>()
        private val lastTrack = HashMap<String, Long>()
        val genreScores: Map<String, Double> get() = genre.mapValues { score(it.value) }
        val artistScores: Map<String, Double> get() = artist.mapValues { score(it.value) }

        init {
            val evs = synchronized(events) { ArrayList(events) }
            val cal = Calendar.getInstance().apply { timeInMillis = now }
            val nowHour = cal.get(Calendar.HOUR_OF_DAY) + cal.get(Calendar.MINUTE) / 60.0
            val nowWeekend = cal.get(Calendar.DAY_OF_WEEK).let { it == Calendar.SATURDAY || it == Calendar.SUNDAY }
            // Skip streaks (newest first): how many skips in a row, with no full listen in between.
            val forgotten = tastePrefs.getStringSet("forgotten", emptySet()).orEmpty()
            val streak = HashMap<String, Int>()
            val streakDone = HashSet<String>()
            for (e in evs.asReversed()) {
                for (k in entities(e)) {
                    if (k in streakDone) continue
                    if (e.outcome == 0 && !e.returned) streak[k] = (streak[k] ?: 0) + 1 else streakDone += k
                }
            }
            val c = Calendar.getInstance()
            // What you're doing now: plays from the same activity (driving, walking...) count for more, other activities for less.
            val nowAct = JwActivity.current(context)
            for (e in evs) {
                val ageDays = (now - e.ts) / 86_400_000.0
                c.timeInMillis = e.ts
                val h = c.get(Calendar.HOUR_OF_DAY) + c.get(Calendar.MINUTE) / 60.0
                val d = Math.abs(h - nowHour).let { min(it, 24 - it) }
                val weekend = c.get(Calendar.DAY_OF_WEEK).let { it == Calendar.SATURDAY || it == Calendar.SUNDAY }
                val actW = if (nowAct == null || e.activity == null) 1.0 else if (e.activity == nowAct) 1.3 else 0.65
                val cw = (0.35 + 0.65 * exp(-(d * d) / (2 * 2.5 * 2.5))) * (if (weekend == nowWeekend) 1.0 else 0.8) * actW
                for (k in entities(e)) {
                    if (k in forgotten) continue
                    val acc = (if (k.startsWith("a:")) artist else genre).getOrPut(k.substring(2)) { Acc() }
                    if (e.outcome >= 1) {
                        acc.pos += (if (e.outcome == 2) 1.0 else 0.35) * 0.5.pow(ageDays / 45.0) * cw
                    } else if (e.returned) {
                        // Skipped, then came back: not a dislike. A small plus for the artist, nothing against the genre.
                        if (k.startsWith("a:")) acc.pos += 0.15 * 0.5.pow(ageDays / 45.0)
                    } else {
                        // 3 days, then 6, 12, 24 as skips of the same thing pile up.
                        val halfLife = 3.0 * 2.0.pow((min(streak[k] ?: 1, 4) - 1).toDouble())
                        acc.neg += skipWeight(e) * 0.5.pow(ageDays / halfLife) * sqrt(cw)
                    }
                }
                e.artists.forEach { lastArtist[it] = e.ts }
                lastTrack[e.key] = e.ts
            }
            // Thumbs and category skips from the DJ. Category skips only count near the hour they happened ("not now"),
            // and pile up when the same category is skipped again within two weeks ("not this one").
            val fbs = synchronized(feedbackLog) { ArrayList(feedbackLog) }
            val catCount = HashMap<String, Int>()
            for (f in fbs) if (f.kind == "cat" && now - f.ts < 14 * 86_400_000L) f.entities.forEach { catCount[it] = (catCount[it] ?: 0) + 1 }
            for (f in fbs) {
                val ageDays = (now - f.ts) / 86_400_000.0
                c.timeInMillis = f.ts
                val h = c.get(Calendar.HOUR_OF_DAY) + c.get(Calendar.MINUTE) / 60.0
                val d = Math.abs(h - nowHour).let { min(it, 24 - it) }
                for (k in f.entities) {
                    if (k in forgotten) continue
                    val acc = (if (k.startsWith("a:")) artist else genre).getOrPut(k.substring(2)) { Acc() }
                    when (f.kind) {
                        "up" -> acc.pos += 0.6 * 0.5.pow(ageDays / 30.0) * (0.4 + 0.6 * exp(-(d * d) / 18.0))
                        "down" -> acc.neg += 0.8 * 0.5.pow(ageDays / 21.0) * (0.4 + 0.6 * exp(-(d * d) / 18.0))
                        "cat" -> acc.neg += 0.7 * min(1.0 + 0.5 * ((catCount[k] ?: 1) - 1), 2.5) * 0.5.pow(ageDays / 14.0) * exp(-(d * d) / 4.5)
                    }
                }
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

        /** When this song last played (ms), or null. */
        fun lastPlayed(track: PlayableTrack): Long? = lastTrack[keyOf(track)]
        val clock: Long get() = now
    }

    fun profile() = Profile(System.currentTimeMillis())

    /** Random order where higher scores tend to come first (weighted sampling without replacement). */
    internal fun weightedOrder(scores: List<Double>): List<Int> {
        val keys = scores.map { ln(Random.nextDouble().coerceAtLeast(1e-12)) / exp(2.2 * it) }
        return scores.indices.sortedByDescending { keys[it] }
    }

    // ---- shuffle -----------------------------------------------------------------------------------------

    /**
     * A shuffle that still feels like a shuffle: taste only tilts the odds gently (a loved song is at most a few times
     * likelier than a disliked one), songs you heard in the last days are strongly held back, and the same artist is
     * kept from playing back to back. Null until there is enough history (then the plain shuffle is used).
     */
    fun shuffled(indices: List<Int>, trackAt: (Int) -> PlayableTrack?): List<Int>? {
        if (!ready || indices.size < 3) return null
        val p = profile()
        val tracks = indices.map { trackAt(it) ?: return null }
        val weights = tracks.map { t ->
            val score = p.score(t, cachedGenres(t), favourite = false, explore = 0.4).coerceIn(-1.5, 1.5)
            val age = p.lastPlayed(t)?.let { p.clock - it }
            val recency = when {
                age == null -> 1.0
                age < 24 * 3_600_000L -> 0.06
                age < 3 * 24 * 3_600_000L -> 0.3
                age < 7 * 24 * 3_600_000L -> 0.65
                else -> 1.0
            }
            exp(0.55 * score) * recency
        }
        val keys = weights.map { ln(Random.nextDouble().coerceAtLeast(1e-12)) / it }
        val order = weights.indices.sortedByDescending { keys[it] }.toMutableList()
        // With a trained ranker, the first stretch is ordered so each song follows the last one well.
        runCatching {
            val rk = ranker(context); rk.ensureAsync()
            val head = order.take(120)
            rk.order(head.map { tracks[it] }, head.map { ln(weights[it]) })?.let { seq -> seq.forEachIndexed { i, j -> order[i] = head[j] } }
        }
        // Keep the same artist from playing twice in a row where another song is nearby.
        fun artistOf(i: Int) = norm(PlayStats.mainArtist(tracks[i].artist))
        for (pos in 1 until order.size) {
            if (artistOf(order[pos]) != artistOf(order[pos - 1])) continue
            val swap = (pos + 1 until minOf(order.size, pos + 8)).firstOrNull { artistOf(order[it]) != artistOf(order[pos - 1]) } ?: continue
            val t = order[pos]; order[pos] = order[swap]; order[swap] = t
        }
        return order.map { indices[it] }
    }

    // ---- feed shelves ------------------------------------------------------------------------------------

    /** Genres you tend to enjoy around this time of day, best first. */
    suspend fun topGenresNow(n: Int): List<String> {
        genreList()
        return profile().genreScores.filter { it.value > 0.15 }.entries.sortedByDescending { it.value }.take(n).map { raw(it.key) }
    }

    /** The server's spelling of a genre we only know in normalised form. */
    internal fun raw(g: String) = rawGenre[g] ?: g

    /** Every genre on the server (server spelling). */
    suspend fun genreNames(): List<String> = genreList()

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
        JwActivity.ensure(context)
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

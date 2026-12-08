package com.lastwave.app.data.taste

import android.content.Context
import com.lastwave.app.data.jellyfin.JellyfinRepository
import com.lastwave.app.data.stats.PlayHistory
import com.lastwave.app.playback.PlayableTrack
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * What you've already heard, and what to try next. "Heard" is everything in your play log (ListenBrainz history and this
 * phone, under any file) so nothing is called new when you've played it before. Suggestions are songs by artists that sit
 * next to your favourites in your own listening, that you haven't played.
 */
@Singleton
class Discovery @Inject constructor(
    private val history: PlayHistory,
    private val taste: TasteEngine,
    private val repo: JellyfinRepository,
    private val graph: ListeningGraph,
    private val ranker: Ranker,
) {
    /** [heard]: every song ever played (title|artist keys and library ids). [recent]: played in the last 6 hours, or skipped in the last 4 days (so a skipped song stays away longer). */
    class Seen(val heard: Set<String>, val recent: Set<String>) {
        fun keys(t: PlayableTrack): List<String> = listOfNotNull(t.internalTrackId?.let { "jf:$it" }, PlayStats.trackKeyOf(t.title, t.artist))
        fun heard(t: PlayableTrack) = keys(t).any { it in heard }
        fun recent(t: PlayableTrack) = keys(t).any { it in recent }
    }

    class Suggestion(val track: PlayableTrack, val why: String)
    class Report(val tried: Int, val kept: Int)

    @Volatile private var cached: Pair<Long, Seen>? = null

    /** Cheap enough to call per DJ batch; rebuilt at most once a minute. The same song twice in a day is fine, just not close together. */
    fun snapshot(): Seen {
        val now = System.currentTimeMillis()
        cached?.takeIf { now - it.first < 60_000L }?.let { return it.second }
        val heard = HashSet<String>(); val recent = HashSet<String>()
        val cut = now - 6 * 3_600_000L; val skipCut = now - 4 * 86_400_000L
        for (p in history.all()) {
            if (p.title.isBlank()) continue
            val k = PlayStats.trackKeyOf(p.title, p.artist)
            heard += k; if (p.ts >= cut) recent += k
        }
        for (r in taste.plays(0L, now)) {
            val k = PlayStats.trackKeyOf(r.title, r.artist)
            heard += k; heard += r.key
            if (r.ts >= cut || (r.outcome == 0 && r.ts >= skipCut)) { recent += k; recent += r.key }
        }
        return Seen(heard, recent).also { cached = now to it }
    }

    /** Of the songs you tried for the first time in the last 90 days, how many you kept (listened past the skip point). */
    fun report(): Report {
        val now = System.currentTimeMillis()
        val first = LinkedHashMap<String, PlayRow>()
        for (r in taste.plays(0L, now)) first.putIfAbsent(PlayStats.trackKeyOf(r.title, r.artist), r)
        val recent = first.values.filter { it.ts >= now - 90 * 86_400_000L }
        return Report(recent.size, recent.count { it.outcome >= 1 })
    }

    /** Up to [n] songs you haven't played, by artists near your favourites. Needs the server and some history. */
    suspend fun suggest(n: Int = 10): List<Suggestion> = withContext(Dispatchers.IO) {
        if (!runCatching { graph.ensure() }.getOrDefault(false)) return@withContext emptyList()
        val seen = snapshot()
        val plays = history.all()
        val artistPlays = HashMap<String, Int>()
        plays.forEach { p -> TasteEngine.artistsOf(p.artist).firstOrNull()?.let { artistPlays.merge(it, 1, Int::plus) } }
        val near = LinkedHashMap<String, Triple<String, String, Float>>() // artist key -> (name, seed, similarity)
        for (seed in graph.topArtists(10)) {
            for ((name, sim) in graph.similar(seed, 5)) {
                val k = TasteEngine.norm(name)
                if ((artistPlays[k] ?: 0) >= 10) continue
                val old = near[k]
                if (old == null || old.third < sim) near[k] = Triple(name, seed, sim)
            }
        }
        val out = ArrayList<Pair<Suggestion, Float>>()
        for ((k, v) in near.entries.sortedByDescending { it.value.third }.take(14)) {
            val hits = runCatching { repo.searchSongs(v.first, 15) }.getOrDefault(emptyList())
                .filter { h -> TasteEngine.artistsOf(h.artist).contains(k) && !seen.heard(h) }
            hits.take(2).forEach { out += Suggestion(it, "near ${v.second}") to v.third }
        }
        val tracks = out.map { it.first.track }
        val fit = ranker.boost(tracks)
        out.indices.sortedByDescending { out[it].second + 0.15 * (fit?.get(it)?.toFloat() ?: 0f) }.take(n).map { out[it].first }
    }
}

@EntryPoint
@InstallIn(SingletonComponent::class)
interface DiscoveryEntry { fun discovery(): Discovery }

fun discovery(context: Context): Discovery = EntryPointAccessors.fromApplication(context.applicationContext, DiscoveryEntry::class.java).discovery()

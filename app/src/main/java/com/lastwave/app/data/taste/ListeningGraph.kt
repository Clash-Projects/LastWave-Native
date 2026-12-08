package com.lastwave.app.data.taste

import android.content.Context
import com.lastwave.app.data.stats.PlayHistory
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.ln
import kotlin.math.sqrt

/**
 * What goes together in YOUR listening. Plays are cut into sessions (30 quiet minutes starts a new one); artists played
 * close together in a session are linked, closer ones more strongly, and the order is kept so it also knows what tends
 * to follow what. Built on the phone from the shared play history (your ListenBrainz listens plus this app's own log), so it
 * works for artists that Jellyfin's "similar" knows nothing about and reflects how you actually combine music.
 */
@Singleton
class ListeningGraph @Inject constructor(private val history: PlayHistory) {
    private class Data(
        val co: Map<String, Map<String, Float>>, val next: Map<String, Map<String, Float>>,
        val count: Map<String, Int>, val names: Map<String, String>, val pairTotal: Float, val signature: Long,
    )

    @Volatile private var data: Data? = null

    private fun artistOf(raw: String): String? = TasteEngine.artistsOf(raw).firstOrNull()

    /** (Re)builds when the history has changed. Cheap enough to call before every use. */
    suspend fun ensure(): Boolean = withContext(Dispatchers.Default) {
        val plays = history.all().asReversed() // oldest first
        if (plays.size < 50) return@withContext false
        val sig = plays.size * 31L + plays.last().ts
        if (data?.signature == sig) return@withContext true
        val co = HashMap<String, HashMap<String, Float>>()
        val next = HashMap<String, HashMap<String, Float>>()
        val count = HashMap<String, Int>()
        val names = HashMap<String, String>()
        var total = 0f
        var sessionStart = 0
        for (i in plays.indices) {
            val a = artistOf(plays[i].artist) ?: continue
            names.getOrPut(a) { com.lastwave.app.data.taste.PlayStats.mainArtist(plays[i].artist) }
            count[a] = (count[a] ?: 0) + 1
            if (i > 0 && plays[i].ts - plays[i - 1].ts > 30 * 60_000L) sessionStart = i
            for (j in i + 1..minOf(i + 4, plays.lastIndex)) {
                if (plays[j].ts - plays[j - 1].ts > 30 * 60_000L) break
                val b = artistOf(plays[j].artist) ?: continue
                if (a == b) continue
                val w = 1f / (j - i)
                co.getOrPut(a) { HashMap() }.merge(b, w, Float::plus)
                co.getOrPut(b) { HashMap() }.merge(a, w, Float::plus)
                next.getOrPut(a) { HashMap() }.merge(b, w, Float::plus)
                total += 2 * w
            }
        }
        data = Data(co, next, count, names, total.coerceAtLeast(1f), sig)
        true
    }

    private fun ppmi(d: Data, a: String): Map<String, Float> {
        val row = d.co[a] ?: return emptyMap()
        val ca = (d.count[a] ?: 1).toFloat()
        val out = HashMap<String, Float>()
        for ((b, w) in row) {
            val v = ln(w * d.pairTotal / (ca * (d.count[b] ?: 1)))
            if (v > 0f) out[b] = v
        }
        return out
    }

    /** Artists that sit in the same company as [artist] in your listening: (display name, similarity 0..1), best first. */
    fun similar(artist: String, n: Int): List<Pair<String, Float>> {
        val d = data ?: return emptyList()
        val a = artistOf(artist) ?: return emptyList()
        val va = ppmi(d, a)
        if (va.isEmpty()) return emptyList()
        val na = sqrt(va.values.sumOf { (it * it).toDouble() }).toFloat()
        val cands = HashSet<String>()
        va.entries.sortedByDescending { it.value }.take(30).forEach { (b, _) -> d.co[b]?.keys?.let { cands += it } }
        cands += va.keys
        cands.remove(a)
        return cands.filter { (d.count[it] ?: 0) >= 3 }.mapNotNull { c ->
            val vc = ppmi(d, c)
            var dot = 0f
            for ((k, x) in va) vc[k]?.let { dot += x * it }
            val nc = sqrt(vc.values.sumOf { (it * it).toDouble() }).toFloat()
            if (dot <= 0f || nc <= 0f) null else (d.names[c] ?: c) to dot / (na * nc)
        }.sortedByDescending { it.second }.take(n)
    }

    /** What you tend to play right after [artist]: (display name, share 0..1), most likely first. */
    fun after(artist: String, n: Int): List<Pair<String, Float>> {
        val d = data ?: return emptyList()
        val a = artistOf(artist) ?: return emptyList()
        val row = d.next[a] ?: return emptyList()
        val sum = row.values.sum().coerceAtLeast(1f)
        return row.entries.sortedByDescending { it.value }.take(n).map { (d.names[it.key] ?: it.key) to it.value / sum }
    }

    /** Your most played artists (display names), for showing what the graph found. */
    fun topArtists(n: Int): List<String> {
        val d = data ?: return emptyList()
        return d.count.entries.sortedByDescending { it.value }.take(n).map { d.names[it.key] ?: it.key }
    }
}

@EntryPoint
@InstallIn(SingletonComponent::class)
interface ListeningGraphEntry { fun graph(): ListeningGraph }

fun listeningGraph(context: Context): ListeningGraph =
    EntryPointAccessors.fromApplication(context.applicationContext, ListeningGraphEntry::class.java).graph()

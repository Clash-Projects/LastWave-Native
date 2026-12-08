package com.lastwave.app.data.taste

import android.content.Context
import com.lastwave.app.data.stats.PlayHistory
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Calendar
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.min

/**
 * Learns to predict what you'll play next, and checks itself honestly.
 *
 * It walks through your whole play history in order. At every play it asks "which of these 31 songs (the one you really
 * played plus 30 others from your library) would I have picked, knowing only what happened before?" and scores itself, THEN
 * learns from the answer. So the accuracy numbers are never from songs it has already seen. A small linear model over a
 * handful of signals does the ranking: how much and how recently you play the song and its artist, whether it fits this
 * hour and day, whether it goes with what you just played, and whether you just heard it. The learned weights say how much
 * each signal matters for you. More signals (place, headphones, activity, mood) slot in as columns once there is data.
 */
@Singleton
class Ranker @Inject constructor(private val history: PlayHistory) {
    class Metrics(val hit1: Double, val hit5: Double, val hit10: Double, val mrr: Double)
    class Report(
        val plays: Int, val tested: Int, val candidates: Int, val model: Metrics, val popular: Metrics, val recent: Metrics,
        val random: Metrics, val lately: Metrics?, val newShare: Double,
    )
    class Pick(val title: String, val artist: String, val why: String)

    @Volatile var report: Report? = null; private set
    @Volatile private var live: Live? = null
    @Volatile private var signature = 0L

    private class Acc {
        var n = 0; var h1 = 0.0; var h5 = 0.0; var h10 = 0.0; var mrr = 0.0
        /** [rank]: 1 = best; ties already counted as half a place each. */
        fun add(rank: Double) { n++; if (rank <= 1.0) h1++; if (rank <= 5.0) h5++; if (rank <= 10.0) h10++; mrr += 1.0 / rank }
        fun done(): Metrics = if (n == 0) Metrics(0.0, 0.0, 0.0, 0.0) else Metrics(h1 / n, h5 / n, h10 / n, mrr / n)
    }

    private class Live(val st: State, val w: DoubleArray)

    private class State {
        val trackCount = HashMap<String, Int>()
        val trackLast = HashMap<String, Long>()
        val artistCount = HashMap<String, Int>()
        val artistHot = HashMap<String, DoubleArray>()
        val artistHour = HashMap<String, IntArray>()
        val artistDay = HashMap<String, IntArray>()
        val artistNext = HashMap<String, HashMap<String, Int>>()
        val artistNextTotal = HashMap<String, Int>()
        val trackNext = HashMap<String, HashMap<String, Int>>()
        val trackNextTotal = HashMap<String, Int>()
        val trackList = ArrayList<String>()
        val info = HashMap<String, Pair<String, String>>()
        val artistOf = HashMap<String, String>()
        val recent = ArrayList<Pair<String, String>>() // newest last: (track key, artist key)
        var lastTs = 0L
    }

    private companion object {
        const val NF = 10
        const val K = 30
        const val SESSION_MS = 30 * 60_000L
        const val DAY = 86_400_000.0
        val WHY = arrayOf(
            "you play it a lot", "you played it recently", "you play this artist a lot", "this artist is hot for you lately",
            "fits this time of day", "fits this kind of day", "goes with what you just played", "often follows the last song",
            "same artist as the last song", "you just heard it",
        )
    }

    private fun feats(st: State, ts: Long, hour: Int, weekend: Boolean, t: String, a: String, out: DoubleArray, rec: List<Pair<String, String>> = st.recent) {
        val tc = st.trackCount[t] ?: 0
        out[0] = ln(1.0 + tc) / 5.0
        out[1] = st.trackLast[t]?.let { exp(-(ts - it) / (7 * DAY)) } ?: 0.0
        val ac = st.artistCount[a] ?: 0
        out[2] = ln(1.0 + ac) / 6.0
        out[3] = st.artistHot[a]?.let { min(1.0, it[0] * exp(-(ts - it[1]) / (30 * DAY / ln(2.0))) / 5.0) } ?: 0.0
        if (ac >= 3) {
            val bins = st.artistHour[a]!!
            val near = bins[hour] + bins[(hour + 23) % 24] + bins[(hour + 1) % 24]
            out[4] = (near.toDouble() / ac - 0.125).coerceIn(-0.5, 1.0)
            val d = st.artistDay[a]!!
            val share = d[if (weekend) 1 else 0].toDouble() / ac
            out[5] = (share - if (weekend) 2.0 / 7 else 5.0 / 7).coerceIn(-0.5, 0.5)
        } else { out[4] = 0.0; out[5] = 0.0 }
        var seq = 0.0
        for (i in 0 until min(3, rec.size)) {
            val l = rec[rec.size - 1 - i].second
            val tot = st.artistNextTotal[l] ?: continue
            val c = st.artistNext[l]?.get(a) ?: continue
            seq = maxOf(seq, c.toDouble() / tot)
        }
        out[6] = min(1.0, seq * 4)
        val lastT = rec.lastOrNull()?.first
        out[7] = if (lastT == null) 0.0 else {
            val tot = st.trackNextTotal[lastT] ?: 0
            if (tot == 0) 0.0 else min(1.0, (st.trackNext[lastT]?.get(t) ?: 0).toDouble() / tot * 2)
        }
        out[8] = if (rec.lastOrNull()?.second == a) 1.0 else 0.0
        out[9] = if (rec.any { it.first == t }) 1.0 else 0.0
    }

    private fun update(st: State, ts: Long, hour: Int, weekend: Boolean, t: String, a: String, title: String, artist: String) {
        if (st.lastTs != 0L && ts - st.lastTs > SESSION_MS) st.recent.clear()
        val lastA = st.recent.lastOrNull()?.second
        val lastT = st.recent.lastOrNull()?.first
        if (lastA != null && lastA != a) {
            st.artistNext.getOrPut(lastA) { HashMap() }.merge(a, 1, Int::plus)
            st.artistNextTotal.merge(lastA, 1, Int::plus)
        }
        if (lastT != null) {
            st.trackNext.getOrPut(lastT) { HashMap() }.merge(t, 1, Int::plus)
            st.trackNextTotal.merge(lastT, 1, Int::plus)
        }
        if (!st.trackCount.containsKey(t)) { st.trackList.add(t); st.info[t] = title to artist; st.artistOf[t] = a }
        st.trackCount.merge(t, 1, Int::plus); st.trackLast[t] = ts
        st.artistCount.merge(a, 1, Int::plus)
        val hot = st.artistHot.getOrPut(a) { doubleArrayOf(0.0, ts.toDouble()) }
        hot[0] = hot[0] * exp(-(ts - hot[1]) / (30 * DAY / ln(2.0))) + 1.0; hot[1] = ts.toDouble()
        st.artistHour.getOrPut(a) { IntArray(24) }[hour]++
        st.artistDay.getOrPut(a) { IntArray(2) }[if (weekend) 1 else 0]++
        st.recent.add(t to a); if (st.recent.size > 10) st.recent.removeAt(0)
        st.lastTs = ts
    }

    private fun hourOf(ts: Long): Pair<Int, Boolean> {
        val c = Calendar.getInstance().apply { timeInMillis = ts }
        return c.get(Calendar.HOUR_OF_DAY) to c.get(Calendar.DAY_OF_WEEK).let { it == Calendar.SATURDAY || it == Calendar.SUNDAY }
    }

    /** Replays the history (learning as it goes), updates the accuracy report and the live model. False when there isn't enough history. */
    suspend fun refresh(): Boolean = withContext(Dispatchers.Default) {
        val plays = history.all().asReversed().filter { it.title.isNotBlank() && it.artist.isNotBlank() }
        if (plays.size < 200) return@withContext false
        val sig = plays.size * 31L + plays.last().ts
        if (sig == signature && report != null) return@withContext true
        val st = State()
        val w = DoubleArray(NF)
        val rnd = java.util.Random(7)
        val x = Array(K + 1) { DoubleArray(NF) }
        val sc = DoubleArray(K + 1)
        val evalFrom = maxOf(100, plays.size - 1500)
        val lateFrom = maxOf(100, plays.size - 300)
        val mModel = Acc(); val mPop = Acc(); val mRec = Acc(); val mLate = Acc()
        var newCount = 0; var evalCount = 0
        for (i in plays.indices) {
            val p = plays[i]
            val t = PlayStats.trackKeyOf(p.title, p.artist)
            val a = TasteEngine.artistsOf(p.artist).firstOrNull() ?: TasteEngine.norm(p.artist)
            val (hour, weekend) = hourOf(p.ts)
            if (st.lastTs != 0L && p.ts - st.lastTs > SESSION_MS) st.recent.clear()
            val known = st.trackCount.containsKey(t)
            if (st.trackList.size > K + 10) {
                if (i >= evalFrom) { evalCount++; if (!known) newCount++ }
                if (known) {
                    feats(st, p.ts, hour, weekend, t, a, x[0])
                    for (j in 1..K) {
                        var c: String
                        do { c = st.trackList[rnd.nextInt(st.trackList.size)] } while (c == t)
                        feats(st, p.ts, hour, weekend, c, st.artistOf[c] ?: "", x[j])
                    }
                    var max = Double.NEGATIVE_INFINITY
                    for (j in 0..K) { var s = 0.0; for (f in 0 until NF) s += w[f] * x[j][f]; sc[j] = s; if (s > max) max = s }
                    if (i >= evalFrom) {
                        fun rank(v: (Int) -> Double): Double {
                            val mine = v(0); var gt = 0; var eq = 0
                            for (j in 1..K) { val o = v(j); if (o > mine) gt++ else if (o == mine) eq++ }
                            return 1.0 + gt + eq / 2.0
                        }
                        val rm = rank { sc[it] }
                        mModel.add(rm); if (i >= lateFrom) mLate.add(rm)
                        mPop.add(rank { x[it][0] }); mRec.add(rank { x[it][1] })
                    }
                    // Learn: raise the real song against the sampled ones (softmax cross-entropy).
                    var z = 0.0
                    for (j in 0..K) { sc[j] = exp(sc[j] - max); z += sc[j] }
                    for (f in 0 until NF) {
                        var expect = 0.0
                        for (j in 0..K) expect += sc[j] / z * x[j][f]
                        w[f] += 0.05 * (x[0][f] - expect) - 0.0005 * w[f]
                    }
                }
            }
            update(st, p.ts, hour, weekend, t, a, p.title, p.artist)
        }
        val n = (K + 1).toDouble()
        val harmonic = (1..(K + 1)).sumOf { 1.0 / it } / n
        val random = Metrics(1 / n, 5 / n, 10 / n, harmonic)
        report = Report(plays.size, mModel.n, K + 1, mModel.done(), mPop.done(), mRec.done(), random, if (mLate.n >= 30) mLate.done() else null, if (evalCount == 0) 0.0 else newCount.toDouble() / evalCount)
        live = Live(st, w)
        signature = sig
        true
    }

    /** The songs it expects you to want right now (from ones you've played at least twice), with the main reason for each. */
    fun now(n: Int, at: Long = System.currentTimeMillis()): List<Pick> {
        val l = live ?: return emptyList()
        val st = l.st
        val ts = at
        val rec = if (st.lastTs != 0L && System.currentTimeMillis() - st.lastTs > SESSION_MS) emptyList() else st.recent
        val (hour, weekend) = hourOf(ts)
        val f = DoubleArray(NF)
        val rows = st.trackList.asSequence().filter { (st.trackCount[it] ?: 0) >= 2 }.map { t ->
            feats(st, ts, hour, weekend, t, st.artistOf[t] ?: "", f, rec)
            var s = 0.0; var best = 0; var bestV = 0.0
            for (i in 0 until NF) { val c = l.w[i] * f[i]; s += c; if (c > bestV) { bestV = c; best = i } }
            Triple(t, s, WHY[best])
        }.sortedByDescending { it.second }.take(n).toList()
        return rows.mapNotNull { (t, _, why) -> st.info[t]?.let { Pick(it.first, it.second, why) } }
    }

    private val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.Default)
    @Volatile private var lastTry = 0L

    /** Refreshes the model in the background at most every 10 minutes, so shuffles and the DJ can use it without waiting. */
    fun ensureAsync() {
        val now = System.currentTimeMillis()
        if (now - lastTry < 10 * 60_000L) return
        lastTry = now
        scope.launch { runCatching { refresh() } }
    }

    private fun sessionRecent(st: State): List<Pair<String, String>> =
        if (st.lastTs != 0L && System.currentTimeMillis() - st.lastTs > SESSION_MS) emptyList() else st.recent

    /** How well each song fits right now, as a z-score (0 = typical, about +-2 at the extremes). Null until the model is ready. */
    fun boost(tracks: List<com.lastwave.app.playback.PlayableTrack>): DoubleArray? {
        val l = live ?: return null
        if (tracks.size < 2) return null
        val st = l.st; val ts = System.currentTimeMillis(); val rec = sessionRecent(st)
        val (hour, weekend) = hourOf(ts)
        val f = DoubleArray(NF)
        val raw = DoubleArray(tracks.size) { i ->
            val t = tracks[i]
            feats(st, ts, hour, weekend, PlayStats.trackKeyOf(t.title, t.artist), TasteEngine.artistsOf(t.artist).firstOrNull() ?: TasteEngine.norm(t.artist), f, rec)
            var s = 0.0; for (k in 0 until NF) s += l.w[k] * f[k]; s
        }
        val mean = raw.average(); val sd = Math.sqrt(raw.sumOf { (it - mean) * (it - mean) } / raw.size).coerceAtLeast(1e-6)
        return DoubleArray(raw.size) { ((raw[it] - mean) / sd).coerceIn(-2.5, 2.5) }
    }

    /**
     * Puts [tracks] in a sensible listening order: each next song is picked (with some randomness) for how well it follows
     * what came before, so the learned "goes with the previous song" signals shape the whole queue. [prior] adds your own
     * weighting per song (log scale). Returns indices into [tracks], or null when the model isn't ready.
     */
    fun order(tracks: List<com.lastwave.app.playback.PlayableTrack>, prior: List<Double>? = null): List<Int>? {
        val l = live ?: return null
        if (tracks.size < 3 || tracks.size > 250) return null
        val st = l.st; val ts = System.currentTimeMillis()
        val rec = sessionRecent(st).toMutableList()
        val (hour, weekend) = hourOf(ts)
        val keys = tracks.map { PlayStats.trackKeyOf(it.title, it.artist) }
        val arts = tracks.map { TasteEngine.artistsOf(it.artist).firstOrNull() ?: TasteEngine.norm(it.artist) }
        val left = tracks.indices.toMutableList(); val out = ArrayList<Int>(tracks.size)
        val f = DoubleArray(NF); val rnd = java.util.Random()
        while (left.isNotEmpty()) {
            val sc = DoubleArray(left.size) { j ->
                val i = left[j]
                feats(st, ts, hour, weekend, keys[i], arts[i], f, rec)
                var s = 0.0; for (k in 0 until NF) s += l.w[k] * f[k]
                s + 0.6 * (prior?.get(i) ?: 0.0)
            }
            val mx = sc.max(); val e = DoubleArray(sc.size) { exp((sc[it] - mx) / 0.8) }
            var r = rnd.nextDouble() * e.sum(); var pick = 0
            for (j in e.indices) { r -= e[j]; if (r <= 0) { pick = j; break } }
            val i = left.removeAt(pick); out += i
            rec.add(keys[i] to arts[i]); if (rec.size > 10) rec.removeAt(0)
        }
        return out
    }
}

@EntryPoint
@InstallIn(SingletonComponent::class)
interface RankerEntry { fun ranker(): Ranker }

fun ranker(context: Context): Ranker = EntryPointAccessors.fromApplication(context.applicationContext, RankerEntry::class.java).ranker()

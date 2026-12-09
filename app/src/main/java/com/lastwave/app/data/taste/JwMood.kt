package com.lastwave.app.data.taste

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.lastwave.app.R
import com.lastwave.app.data.stats.PlayHistory
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import org.json.JSONObject
import java.io.File
import kotlin.math.exp
import kotlin.math.ln

/**
 * How you feel, as you tell it: one tap on the home bar (or a notification button) logs a mood with the context of that
 * moment. From those check-ins it learns what each mood looks like (time, headphones, place, what you were playing)
 * and guesses your mood, then checks that guess against your next real check-in.
 */
object JwMood {
    class Mood(val id: String, val emoji: String, val label: String)
    val MOODS = listOf(
        Mood("happy", "😊", "Happy"), Mood("energetic", "⚡", "Energetic"), Mood("calm", "😌", "Calm"),
        Mood("focused", "🎯", "Focused"), Mood("low", "😔", "Low"), Mood("restless", "😤", "Restless"),
    )
    fun mood(id: String?) = MOODS.firstOrNull { it.id == id }

    class Check(val ts: Long, val mood: String, val route: String?, val place: Int?)
    class Guess(val mood: Mood, val p: Double)
    class Eval(val n: Int, val hit: Double, val baseline: Double)

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences("jw_mood", Context.MODE_PRIVATE)
    fun barOn(c: Context) = prefs(c).getBoolean("bar", true)
    fun setBar(c: Context, on: Boolean) = prefs(c).edit().putBoolean("bar", on).apply()
    fun promptOn(c: Context) = prefs(c).getBoolean("prompt", false)
    fun setPrompt(c: Context, on: Boolean) = prefs(c).edit().putBoolean("prompt", on).apply()
    fun everyMin(c: Context) = prefs(c).getInt("every", 120)
    fun setEvery(c: Context, m: Int) = prefs(c).edit().putInt("every", m).apply()

    private fun file(c: Context) = File(c.filesDir, "jw-stats/moods.jsonl").also { it.parentFile?.mkdirs() }

    /** Logs a check-in. Call off the main thread (it may ask for the location and weather). */
    @Synchronized
    fun log(c: Context, moodId: String) {
        val cv = ContentValues()
        runCatching { JwContext.stamp(c, cv, "", null, 0, 0, 0) }
        val o = JSONObject().put("ts", System.currentTimeMillis()).put("m", moodId)
        cv.getAsString("route")?.let { o.put("r", it) }
        cv.getAsInteger("place")?.let { o.put("p", it) }
        runCatching { file(c).appendText(o.toString() + "\n") }
        prefs(c).edit().putLong("last", System.currentTimeMillis()).apply()
    }

    fun all(c: Context): List<Check> = runCatching {
        file(c).takeIf { it.exists() }?.readLines().orEmpty().mapNotNull { l ->
            runCatching {
                val o = JSONObject(l)
                Check(o.getLong("ts"), o.getString("m"), o.optString("r").ifBlank { null }, if (o.has("p")) o.getInt("p") else null)
            }.getOrNull()
        }.sortedBy { it.ts }
    }.getOrDefault(emptyList())

    /** The mood you logged in the last 3 hours, if any. */
    fun current(c: Context): Check? = all(c).lastOrNull()?.takeIf { System.currentTimeMillis() - it.ts < 3 * 3_600_000L }

    @Synchronized fun undoLast(c: Context) {
        val l = file(c).takeIf { it.exists() }?.readLines().orEmpty()
        if (l.isNotEmpty()) runCatching { file(c).writeText(l.dropLast(1).joinToString("\n") + if (l.size > 1) "\n" else "") }
    }

    // ---- model -------------------------------------------------------------------------------------------

    @EntryPoint @InstallIn(SingletonComponent::class)
    interface Entry { fun history(): PlayHistory }
    private fun hist(c: Context) = runCatching { EntryPointAccessors.fromApplication(c.applicationContext, Entry::class.java).history() }.getOrNull()

    private class Row(val check: Check, val groups: List<String>, val artists: List<String>)

    private fun groupsOf(ts: Long, route: String?, place: Int?): List<String> {
        val cal = java.util.Calendar.getInstance().apply { timeInMillis = ts }
        val wk = cal.get(java.util.Calendar.DAY_OF_WEEK).let { it == java.util.Calendar.SATURDAY || it == java.util.Calendar.SUNDAY }
        return listOfNotNull("h:${cal.get(java.util.Calendar.HOUR_OF_DAY) / 4}", "w:$wk", route?.let { "r:$it" }, place?.let { "p:$it" })
    }

    private fun artistsBefore(plays: List<com.lastwave.app.data.stats.PlayHistory.Play>, ts: Long): List<String> =
        plays.filter { it.ts in (ts - 40 * 60_000L)..ts }.mapNotNull { TasteEngine.artistsOf(it.artist).firstOrNull() }.distinct().take(6)

    private class NB {
        val n = HashMap<String, Int>(); val f = HashMap<String, HashMap<String, Int>>(); var total = 0
        fun learn(r: Row) {
            val m = r.check.mood; n.merge(m, 1, Int::plus); total++
            val fm = f.getOrPut(m) { HashMap() }
            r.groups.forEach { fm.merge(it, 1, Int::plus) }
            r.artists.forEach { fm.merge("a:$it", 1, Int::plus) }
        }
        fun probs(groups: List<String>, artists: List<String>): Map<String, Double> {
            val lp = MOODS.associate { mo ->
                val nm = n[mo.id] ?: 0; val fm = f[mo.id]
                var s = ln((nm + 1.0) / (total + MOODS.size))
                groups.forEach { s += ln(((fm?.get(it) ?: 0) + 0.5) / (nm + 1.0)) }
                if (artists.isNotEmpty()) s += 1.5 * artists.sumOf { ln(((fm?.get("a:$it") ?: 0) + 0.5) / (nm + 1.0)) } / artists.size
                mo.id to s
            }
            val mx = lp.values.max()
            val e = lp.mapValues { exp(it.value - mx) }; val z = e.values.sum()
            return e.mapValues { it.value / z }
        }
    }

    private fun rows(c: Context): List<Row> {
        val plays = hist(c)?.all()?.asReversed().orEmpty()
        return all(c).map { Row(it, groupsOf(it.ts, it.route, it.place), artistsBefore(plays, it.ts)) }
    }

    /** Honest check: each check-in is guessed from the ones before it. Null with fewer than 15 check-ins. */
    fun eval(c: Context): Eval? {
        val r = rows(c)
        if (r.size < 15) return null
        val nb = NB(); var hit = 0; var base = 0; var tested = 0
        r.forEachIndexed { i, row ->
            if (i >= 10) {
                tested++
                val p = nb.probs(row.groups, row.artists)
                if (p.maxByOrNull { it.value }?.key == row.check.mood) hit++
                if (nb.n.maxByOrNull { it.value }?.key == row.check.mood) base++
            }
            nb.learn(row)
        }
        return Eval(tested, hit.toDouble() / tested, base.toDouble() / tested)
    }

    /** Likely moods right now, best first. Empty until there are 12 check-ins. Call off the main thread. */
    fun guess(c: Context): List<Guess> {
        val r = rows(c)
        if (r.size < 12) return emptyList()
        val nb = NB(); r.forEach { nb.learn(it) }
        val cv = ContentValues()
        runCatching { JwContext.stamp(c, cv, "", null, 0, 0, 0) }
        val now = System.currentTimeMillis()
        val plays = hist(c)?.all()?.asReversed().orEmpty()
        val p = nb.probs(groupsOf(now, cv.getAsString("route"), cv.getAsInteger("place")), artistsBefore(plays, now))
        return MOODS.map { Guess(it, p[it.id] ?: 0.0) }.sortedByDescending { it.p }
    }

    /** Artists you tend to play around each mood (a few per mood once it has 3 or more check-ins). */
    fun artistsByMood(c: Context): Map<String, List<String>> {
        val plays = hist(c)?.all().orEmpty()
        val checks = all(c)
        return MOODS.mapNotNull { mo ->
            val mine = checks.filter { it.mood == mo.id }
            if (mine.size < 3) return@mapNotNull null
            val tally = HashMap<String, Int>(); val shown = HashMap<String, String>()
            mine.forEach { ck ->
                plays.filter { it.ts in (ck.ts - 10 * 60_000L)..(ck.ts + 45 * 60_000L) }.forEach { p ->
                    val k = TasteEngine.artistsOf(p.artist).firstOrNull() ?: return@forEach
                    tally.merge(k, 1, Int::plus); shown.putIfAbsent(k, p.artist.split(Regex("[,;&]")).first().trim())
                }
            }
            val top = tally.entries.filter { it.value >= 2 }.sortedByDescending { it.value }.take(3).mapNotNull { shown[it.key] }
            if (top.isEmpty()) null else mo.id to top
        }.toMap()
    }

    @Volatile private var countsCache: Pair<Long, Map<String, Map<String, Int>>>? = null

    /** For each mood you've tapped: how often each artist (normalised) played within 10 min before to 45 min after the tap. */
    fun artistCounts(c: Context): Map<String, Map<String, Int>> {
        val now = System.currentTimeMillis()
        countsCache?.takeIf { now - it.first < 10 * 60_000L }?.let { return it.second }
        val plays = hist(c)?.all().orEmpty()
        val out = HashMap<String, HashMap<String, Int>>()
        all(c).forEach { ck ->
            val m = out.getOrPut(ck.mood) { HashMap() }
            plays.filter { it.ts in (ck.ts - 10 * 60_000L)..(ck.ts + 45 * 60_000L) }
                .mapNotNull { TasteEngine.artistsOf(it.artist).firstOrNull() }.distinct().forEach { m.merge(it, 1, Int::plus) }
        }
        return out.also { countsCache = now to it }
    }

    // ---- notification prompt (only when switched on in Settings) -----------------------------------------

    private const val CHANNEL = "jw_mood"
    const val ACTION = "com.lastwave.app.MOOD_CHECKIN"

    /** After a song starts: asks how you feel, at most once per chosen interval. Quiet notification with one-tap buttons. */
    fun maybePrompt(c: Context) {
        if (!promptOn(c)) return
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(c, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val p = prefs(c); val now = System.currentTimeMillis()
        if (now - maxOf(p.getLong("last", 0), p.getLong("asked", 0)) < everyMin(c) * 60_000L) return
        p.edit().putLong("asked", now).apply()
        val nm = c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Mood check-in", NotificationManager.IMPORTANCE_LOW))
        val order = guess(c).map { it.mood }.take(3).ifEmpty { listOf(MOODS[0], MOODS[2], MOODS[1]) }
        val b = NotificationCompat.Builder(c, CHANNEL).setSmallIcon(R.drawable.ic_launcher_logo)
            .setContentTitle("How are you feeling?").setContentText("One tap helps it learn your music").setAutoCancel(true).setTimeoutAfter(20 * 60_000L)
            .setOnlyAlertOnce(true).setPriority(NotificationCompat.PRIORITY_LOW)
        c.packageManager.getLaunchIntentForPackage(c.packageName)?.let { b.setContentIntent(PendingIntent.getActivity(c, 0, it, PendingIntent.FLAG_IMMUTABLE)) }
        order.forEachIndexed { i, m ->
            val i2 = Intent(c, MoodReceiver::class.java).setAction(ACTION).putExtra("mood", m.id)
            b.addAction(0, m.emoji + " " + m.label, PendingIntent.getBroadcast(c, 100 + i, i2, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        }
        runCatching { nm.notify(4711, b.build()) }
    }
}

class MoodReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val mood = intent.getStringExtra("mood") ?: return
        val pending = goAsync()
        Thread {
            runCatching { JwMood.log(context, mood) }
            runCatching { (context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).cancel(4711) }
            pending.finish()
        }.start()
    }
}

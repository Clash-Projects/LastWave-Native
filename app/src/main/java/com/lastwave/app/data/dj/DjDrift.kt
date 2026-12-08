package com.lastwave.app.data.dj

import android.content.Context

/**
 * Lets a mood session wander: after a few songs the DJ may move into a neighbouring mood (happy into energetic or
 * chill, sometimes a contrasting one) and learns which moves you accept. If you skip a lot it moves sooner. A move you
 * keep listening through is remembered as a good one; one you skip through is chosen less.
 */
object DjDrift {
    private val near = mapOf(
        "happy" to listOf("energetic", "chill", "party"), "energetic" to listOf("happy", "party", "focus"),
        "party" to listOf("energetic", "happy"), "chill" to listOf("focus", "happy", "melancholy", "sleep"),
        "focus" to listOf("chill", "energetic"), "melancholy" to listOf("chill", "sleep", "happy"), "sleep" to listOf("chill", "melancholy"),
    )
    private val far = mapOf(
        "happy" to listOf("melancholy"), "melancholy" to listOf("energetic"), "chill" to listOf("energetic"),
        "energetic" to listOf("chill"), "party" to listOf("chill"), "focus" to listOf("happy"), "sleep" to listOf("happy"),
    )

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences("jw_dj_drift", Context.MODE_PRIVATE)
    fun enabled(c: Context) = prefs(c).getBoolean("on", true)
    fun setEnabled(c: Context, on: Boolean) = prefs(c).edit().putBoolean("on", on).apply()

    private var plays = 0
    private var skips = 0
    private var pending: Pair<String, String>? = null

    @Synchronized fun reset() { plays = 0; skips = 0; pending = null }
    @Synchronized fun played() { plays++ }
    @Synchronized fun skipped() { skips++ }

    private fun rate(c: Context, from: String, to: String): Double {
        val p = prefs(c)
        val a = p.getInt("$from>$to:a", 0); val r = p.getInt("$from>$to:r", 0)
        return (a + 1.0) / (a + r + 2.0)
    }

    private fun learn(c: Context, from: String, to: String, accepted: Boolean) {
        val k = "$from>$to:" + if (accepted) "a" else "r"
        prefs(c).let { it.edit().putInt(k, it.getInt(k, 0) + 1).apply() }
    }

    /** The mood to move into now, or null to stay. Called each time the DJ tops up its queue. */
    @Synchronized
    fun maybe(c: Context, base: DjRequest): DjRequest? {
        if (!enabled(c)) return null
        val mood = (base as? DjRequest.Mood)?.name ?: return null
        val key = mood.lowercase()
        pending?.let { (f, t) -> if (plays >= 3) { learn(c, f, t, skips.toDouble() / plays < 0.4); pending = null } }
        if (plays < 6) return null
        val restless = skips.toDouble() / plays >= 0.4
        // What fits this time of day and activity (or your usual mood now) is favoured, and added as an option if it isn't a neighbour.
        val fit = runCatching { Scenes.fit(c).mood }.getOrNull()?.takeIf { it != key }
        if (Math.random() > if (restless) 0.9 else if (fit != null) 0.65 else 0.45) return null
        val base2 = near[key].orEmpty().map { it to 1.0 } + far[key].orEmpty().map { it to 0.35 }
        val options = if (fit != null && base2.none { it.first == fit }) base2 + (fit to 1.2) else base2
        if (options.isEmpty()) return null
        val weights = options.map { (m, w) -> w * rate(c, key, m) * (if (m == fit) 3.0 else 1.0) }
        var pick = Math.random() * weights.sum()
        var chosen = options.last().first
        for (i in options.indices) { pick -= weights[i]; if (pick <= 0) { chosen = options[i].first; break } }
        pending = key to chosen; plays = 0; skips = 0
        return DjRequest.Mood(if (mood.firstOrNull()?.isUpperCase() == true) chosen.replaceFirstChar { it.uppercase() } else chosen)
    }
}

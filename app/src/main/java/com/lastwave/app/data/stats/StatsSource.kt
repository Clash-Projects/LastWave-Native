package com.lastwave.app.data.stats

import android.content.Context

/** Where the Stats pages get their numbers: ListenBrainz (default) or Last.fm. */
object StatsSource {
    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences("jw_stats", Context.MODE_PRIVATE)
    fun isLastFm(c: Context): Boolean = prefs(c).getString("source", "listenbrainz") == "lastfm"
    fun set(c: Context, lastFm: Boolean) { prefs(c).edit().putString("source", if (lastFm) "lastfm" else "listenbrainz").apply() }
}

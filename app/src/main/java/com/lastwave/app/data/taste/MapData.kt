package com.lastwave.app.data.taste

import android.database.sqlite.SQLiteDatabase

/** One play with a place, for the listening map. */
class MapPlay(
    val ts: Long, val key: String, val title: String, val artist: String, val album: String, val artwork: String?,
    val lat: Double, val lng: Double, val place: Int?, val route: String?, val temp: Double?, val wcode: Int?,
    val src: String?, val prev: String?,
)

object MapData {
    fun load(db: SQLiteDatabase): List<MapPlay> = runCatching {
        db.rawQuery(
            "SELECT ts, key, title, artist, album, artwork, lat, lng, place, route, temp, wcode, src, prev FROM plays " +
                "WHERE lat IS NOT NULL AND lng IS NOT NULL ORDER BY ts DESC LIMIT 20000", null,
        ).use { c ->
            val out = ArrayList<MapPlay>()
            while (c.moveToNext()) out += MapPlay(
                c.getLong(0), c.getString(1).orEmpty(), c.getString(2).orEmpty(), c.getString(3).orEmpty(), c.getString(4).orEmpty(), c.getString(5),
                c.getDouble(6), c.getDouble(7), if (c.isNull(8)) null else c.getInt(8), c.getString(9), if (c.isNull(10)) null else c.getDouble(10),
                if (c.isNull(11)) null else c.getInt(11), c.getString(12), c.getString(13),
            )
            out
        }
    }.getOrDefault(emptyList())

    /** Rough words for an Open-Meteo weather code. */
    fun weather(code: Int?): String? = when (code) {
        null -> null; 0 -> "clear"; 1, 2 -> "partly cloudy"; 3 -> "overcast"; 45, 48 -> "fog"
        in 51..57 -> "drizzle"; in 61..67 -> "rain"; in 71..77 -> "snow"; in 80..82 -> "showers"; in 95..99 -> "storm"; else -> null
    }
}

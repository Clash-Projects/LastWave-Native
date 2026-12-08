package com.lastwave.app.data.taste

import android.Manifest
import android.app.UiModeManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import androidx.core.content.ContextCompat
import androidx.media3.common.Player
import com.google.android.gms.location.LocationServices
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sqrt

/** How the song now playing began: picked by you, played on automatically, or chosen by the DJ. */
object PlaySource {
    @Volatile var reason: String = "manual"
    @Volatile var dj: Boolean = false
    fun started(transitionReason: Int) { reason = if (transitionReason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) "auto" else "manual" }
    fun label(): String = if (dj) "dj" else reason
}

/**
 * Everything around a play that can later explain it, all stored on the phone with the play itself: where (a coarse,
 * named place), the weather there, how you're listening (headphones, speaker, car), charging, network, volume, how the
 * song started, what played just before and where it sits in the listening session.
 */
object JwContext {
    val COLUMNS = listOf(
        "lat REAL", "lng REAL", "place INTEGER", "route TEXT", "charging INTEGER", "net TEXT", "vol INTEGER",
        "src TEXT", "prev TEXT", "gap INTEGER", "sess INTEGER", "sidx INTEGER", "temp REAL", "wcode INTEGER",
    )

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences("jw_ctx", Context.MODE_PRIVATE)
    fun placesOn(c: Context) = prefs(c).getBoolean("places", false) &&
        ContextCompat.checkSelfPermission(c, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
    fun setPlaces(c: Context, on: Boolean) = prefs(c).edit().putBoolean("places", on).apply()
    fun weatherOn(c: Context) = prefs(c).getBoolean("weather", true)
    fun setWeather(c: Context, on: Boolean) = prefs(c).edit().putBoolean("weather", on).apply()

    private var sessStart = 0L
    private var sessIdx = 0

    /** A new session starts after 30 quiet minutes. Returns its start time and this song's position in it. */
    @Synchronized
    fun session(now: Long, prevTs: Long?): Pair<Long, Int> {
        if (prevTs == null || sessStart == 0L || now - prevTs > 30 * 60_000L) { sessStart = now; sessIdx = 0 } else sessIdx++
        return sessStart to sessIdx
    }

    /** Adds the context of this moment to a play row. Call off the main thread (it may ask the network for the weather). */
    fun stamp(c: Context, cv: ContentValues, src: String, prevKey: String?, gapMs: Long, sess: Long, sidx: Int) {
        cv.put("src", src); cv.put("prev", prevKey); cv.put("gap", gapMs); cv.put("sess", sess); cv.put("sidx", sidx)
        runCatching {
            val audio = c.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            cv.put("route", route(c, audio))
            cv.put("vol", audio.getStreamVolume(AudioManager.STREAM_MUSIC) * 100 / audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1))
            val bat = c.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val st = bat?.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
            cv.put("charging", if (st == BatteryManager.BATTERY_STATUS_CHARGING || st == BatteryManager.BATTERY_STATUS_FULL) 1 else 0)
            val cm = c.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val caps = cm.getNetworkCapabilities(cm.activeNetwork)
            cv.put("net", when {
                caps == null -> "none"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "wifi"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "cell"
                else -> "other"
            })
        }
        if (!placesOn(c)) return
        val here = location(c) ?: return
        // Stored rounded to about 100 m; the place is a cluster of nearby plays you can name.
        cv.put("lat", Math.round(here.first * 1000) / 1000.0); cv.put("lng", Math.round(here.second * 1000) / 1000.0)
        val place = JwPlaces.assign(c, here.first, here.second)
        cv.put("place", place.id)
        if (weatherOn(c)) weather(c, here.first, here.second)?.let { cv.put("temp", it.first); cv.put("wcode", it.second) }
    }

    private fun route(c: Context, audio: AudioManager): String {
        val types = audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).map { it.type }
        val car = (c.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager)?.currentModeType == Configuration.UI_MODE_TYPE_CAR
        return when {
            car -> "car"
            types.any { it == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || it == AudioDeviceInfo.TYPE_BLE_HEADSET || it == AudioDeviceInfo.TYPE_BLE_SPEAKER } -> "bluetooth"
            types.any { it == AudioDeviceInfo.TYPE_WIRED_HEADPHONES || it == AudioDeviceInfo.TYPE_WIRED_HEADSET || it == AudioDeviceInfo.TYPE_USB_HEADSET } -> "wired"
            types.any { it == AudioDeviceInfo.TYPE_USB_DEVICE || it == AudioDeviceInfo.TYPE_USB_ACCESSORY } -> "usb"
            else -> "speaker"
        }
    }

    /** The last place the phone knew about (coarse, from Google's location service) if it's under two hours old. */
    private fun location(c: Context): Pair<Double, Double>? = runCatching {
        val loc = com.google.android.gms.tasks.Tasks.await(LocationServices.getFusedLocationProviderClient(c).lastLocation, 2, TimeUnit.SECONDS)
        if (loc != null && System.currentTimeMillis() - loc.time < 2 * 3_600_000L) loc.latitude to loc.longitude else null
    }.getOrNull()

    /** Temperature and WMO weather code from Open-Meteo (free, no key), cached for 3 hours per area. */
    private fun weather(c: Context, lat: Double, lng: Double): Pair<Double, Int>? {
        val p = prefs(c)
        val key = "%.1f,%.1f,%d".format(lat, lng, System.currentTimeMillis() / (3 * 3_600_000L))
        if (p.getString("w_key", null) == key) return p.getFloat("w_temp", 0f).toDouble() to p.getInt("w_code", 0)
        return runCatching {
            val conn = URL("https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lng&current=temperature_2m,weather_code").openConnection() as HttpURLConnection
            conn.connectTimeout = 3000; conn.readTimeout = 3000
            val cur = JSONObject(conn.inputStream.bufferedReader().use { it.readText() }).getJSONObject("current")
            val t = cur.getDouble("temperature_2m"); val code = cur.getInt("weather_code")
            p.edit().putString("w_key", key).putFloat("w_temp", t.toFloat()).putInt("w_code", code).apply()
            t to code
        }.getOrNull()
    }
}

/** Places you listen at: plays near each other are one place; frequent ones can be named (Home, Work...). Kept on the phone. */
object JwPlaces {
    class Place(val id: Int, var lat: Double, var lng: Double, var label: String, var visits: Int)

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences("jw_places", Context.MODE_PRIVATE)

    @Synchronized
    fun all(c: Context): List<Place> = runCatching {
        val a = JSONArray(prefs(c).getString("list", "[]"))
        (0 until a.length()).map { a.getJSONObject(it) }.map { Place(it.getInt("id"), it.getDouble("lat"), it.getDouble("lng"), it.optString("label"), it.optInt("visits")) }
    }.getOrDefault(emptyList())

    private fun save(c: Context, l: List<Place>) {
        val a = JSONArray(); l.forEach { a.put(JSONObject().put("id", it.id).put("lat", it.lat).put("lng", it.lng).put("label", it.label).put("visits", it.visits)) }
        prefs(c).edit().putString("list", a.toString()).apply()
    }

    private fun metres(aLat: Double, aLng: Double, bLat: Double, bLng: Double): Double {
        val dy = (aLat - bLat) * 111_320.0
        val dx = (aLng - bLng) * 111_320.0 * cos(Math.toRadians(aLat))
        return sqrt(dx * dx + dy * dy)
    }

    /** The place within 350 m (its centre drifts towards the new point), or a new one. */
    @Synchronized
    fun assign(c: Context, lat: Double, lng: Double): Place {
        val l = all(c).toMutableList()
        val near = l.minByOrNull { metres(it.lat, it.lng, lat, lng) }?.takeIf { metres(it.lat, it.lng, lat, lng) < 350.0 }
        val p = near ?: Place((l.maxOfOrNull { it.id } ?: 0) + 1, lat, lng, "", 0).also { l += it }
        p.lat += (lat - p.lat) / (p.visits + 1); p.lng += (lng - p.lng) / (p.visits + 1); p.visits++
        save(c, l)
        return p
    }

    @Synchronized fun rename(c: Context, id: Int, label: String) { val l = all(c); l.firstOrNull { it.id == id }?.label = label.trim(); save(c, l) }
    @Synchronized fun remove(c: Context, id: Int) { save(c, all(c).filter { it.id != id }) }
    fun label(c: Context, id: Int): String? = all(c).firstOrNull { it.id == id }?.label?.takeIf { it.isNotBlank() }
}

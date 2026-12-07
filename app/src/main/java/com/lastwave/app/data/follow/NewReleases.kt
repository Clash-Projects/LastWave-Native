package com.lastwave.app.data.follow

import android.content.Context
import com.lastwave.app.data.jellyfin.importer.ImportMatcher
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

data class Release(val artist: String, val title: String, val dateMs: Long, val cover: String?, val url: String?)

/**
 * Latest releases of the artists you follow, from Apple's free public catalogue (iTunes Search, no account or key).
 * A few small requests at most every 12 hours, remembered on the phone so the shelf still shows offline.
 */
@Singleton
class NewReleases @Inject constructor(
    @ApplicationContext context: Context,
    private val followed: FollowedArtists,
) {
    private val prefs = context.getSharedPreferences("jw_releases", Context.MODE_PRIVATE)
    private val http by lazy { OkHttpClient.Builder().callTimeout(10, TimeUnit.SECONDS).build() }
    private val lock = Mutex()

    private val _releases = MutableStateFlow(load())
    val releases: StateFlow<List<Release>> = _releases.asStateFlow()

    private fun load(): List<Release> = runCatching {
        val a = JSONArray(prefs.getString("list", "[]"))
        (0 until a.length()).map { i ->
            val o = a.getJSONObject(i)
            Release(o.getString("a"), o.getString("t"), o.getLong("d"), o.optString("c").ifBlank { null }, o.optString("u").ifBlank { null })
        }
    }.getOrDefault(emptyList())

    /** The cached releases of one artist, newest first. */
    fun of(name: String): List<Release> {
        val k = ImportMatcher.norm(name)
        return _releases.value.filter { ImportMatcher.norm(it.artist) == k }.sortedByDescending { it.dateMs }
    }

    suspend fun refresh(force: Boolean = false) = lock.withLock {
        val names = followed.names.value
        if (names.isEmpty()) { _releases.value = emptyList(); return@withLock }
        val signature = names.sorted().joinToString("|")
        val fresh = System.currentTimeMillis() - prefs.getLong("at", 0L) < 12 * 3_600_000L
        if (!force && fresh && prefs.getString("sig", "") == signature) return@withLock
        withContext(Dispatchers.IO) {
            val all = ArrayList<Release>()
            var failed = false
            for (name in names) {
                val got = runCatching { fetch(name) }.getOrNull()
                if (got == null) { failed = true; all += _releases.value.filter { ImportMatcher.norm(it.artist) == ImportMatcher.norm(name) } } else all += got
            }
            val sorted = all.distinctBy { ImportMatcher.norm(it.artist) + "|" + ImportMatcher.norm(it.title) }.sortedByDescending { it.dateMs }
            val arr = JSONArray()
            sorted.forEach { r ->
                arr.put(JSONObject().put("a", r.artist).put("t", r.title).put("d", r.dateMs).put("c", r.cover.orEmpty()).put("u", r.url.orEmpty()))
            }
            prefs.edit().putString("list", arr.toString()).apply {
                if (!failed) { putLong("at", System.currentTimeMillis()); putString("sig", signature) }
            }.apply()
            _releases.value = sorted
        }
    }

    private fun get(url: String): JSONObject? =
        http.newCall(Request.Builder().url(url).build()).execute().use { if (it.isSuccessful) it.body?.string()?.let(::JSONObject) else null }

    private fun artistId(name: String): Long? {
        prefs.getLong("id_" + ImportMatcher.norm(name), 0L).takeIf { it > 0 }?.let { return it }
        val res = get("https://itunes.apple.com/search?media=music&entity=musicArtist&limit=5&term=${URLEncoder.encode(name, "UTF-8")}")
            ?.optJSONArray("results") ?: return null
        val want = ImportMatcher.norm(name)
        for (i in 0 until res.length()) {
            val o = res.getJSONObject(i)
            if (ImportMatcher.norm(o.optString("artistName")) == want) {
                val id = o.optLong("artistId")
                if (id > 0) { prefs.edit().putLong("id_$want", id).apply(); return id }
            }
        }
        return null
    }

    private fun fetch(name: String): List<Release> {
        val id = artistId(name) ?: return emptyList()
        val res = get("https://itunes.apple.com/lookup?id=$id&entity=album&limit=30&sort=recent")?.optJSONArray("results") ?: error("no answer")
        val out = ArrayList<Release>()
        for (i in 0 until res.length()) {
            val o = res.getJSONObject(i)
            if (o.optString("wrapperType") != "collection") continue
            val date = runCatching { java.time.Instant.parse(o.getString("releaseDate")).toEpochMilli() }.getOrNull() ?: continue
            val cover = o.optString("artworkUrl100").ifBlank { null }?.replace("100x100", "400x400")
            out += Release(name, o.optString("collectionName"), date, cover, o.optString("collectionViewUrl").ifBlank { null })
        }
        return out.sortedByDescending { it.dateMs }.take(8)
    }
}

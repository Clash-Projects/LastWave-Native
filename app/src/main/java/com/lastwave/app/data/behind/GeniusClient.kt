package com.lastwave.app.data.behind

import android.content.Context
import com.lastwave.app.data.taste.PlayStats
import com.lastwave.app.data.taste.TasteEngine
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

/** A line (or lines) of the lyrics with the explanation Genius has for it. */
data class Annotation(val fragment: String, val text: String, val verified: Boolean = false)

class GeniusInfo(
    val url: String?, val description: String?, val credits: List<Credit>, val annotations: List<Annotation>,
)

/**
 * Genius: the song's description, its writers and producers, and the lyric annotations. Needs a free client access
 * token (genius.com/api-clients) pasted into Settings. Genius doesn't serve lyrics through its API, only the
 * annotations, which are matched to your own lyrics by their quoted text.
 */
@Singleton
class GeniusClient @Inject constructor(
    @ApplicationContext context: Context,
    private val http: OkHttpClient,
) {
    private val prefs = context.getSharedPreferences("jw_genius", Context.MODE_PRIVATE)
    private val _connected = MutableStateFlow(!prefs.getString("token", null).isNullOrBlank())
    val connected: StateFlow<Boolean> = _connected
    val hasToken: Boolean get() = _connected.value

    private fun token() = prefs.getString("token", null)?.takeIf { it.isNotBlank() }

    /** Checks the token against Genius and saves it. Returns an error message, or null on success. */
    suspend fun connect(raw: String): String? = withContext(Dispatchers.IO) {
        val t = raw.trim()
        if (t.isBlank()) return@withContext "Paste your client access token"
        try {
            val url = "$API/search".toHttpUrl().newBuilder().addQueryParameter("q", "hello").build()
            http.newCall(Request.Builder().url(url).header("Authorization", "Bearer $t").get().build()).execute().use { r ->
                if (r.code == 401) return@withContext "That token isn't valid"
                if (!r.isSuccessful) return@withContext "Genius answered ${r.code}"
            }
            prefs.edit().putString("token", t).apply(); _connected.value = true
            null
        } catch (e: Exception) {
            "Couldn't reach Genius: ${e.message ?: "network error"}"
        }
    }

    fun disconnect() { prefs.edit().remove("token").apply(); _connected.value = false }

    private fun get(path: String, vararg params: Pair<String, String>): JSONObject? {
        val t = token() ?: return null
        val url = "$API$path".toHttpUrl().newBuilder().apply { params.forEach { addQueryParameter(it.first, it.second) } }.build()
        return http.newCall(Request.Builder().url(url).header("Authorization", "Bearer $t").get().build()).execute().use { r ->
            if (!r.isSuccessful) null else JSONObject(r.body?.string().orEmpty()).optJSONObject("response")
        }
    }

    /** Finds the song on Genius and reads its page. Null when there's no token or no confident match. */
    suspend fun lookup(title: String, artist: String): GeniusInfo? = withContext(Dispatchers.IO) {
        if (token() == null) return@withContext null
        val clean = title.replace(Regex("\\s*[\\(\\[].*?[\\)\\]]\\s*"), " ").trim().ifBlank { title }
        val main = PlayStats.mainArtist(artist)
        val wantT = TasteEngine.norm(clean); val wantA = TasteEngine.norm(main)
        var id: Long? = null
        // Exact title first, then a title that contains the other (remasters, "- Single Version"); a second search by title alone as a last try.
        for (q in listOf("$clean $main", clean)) {
            val hits = get("/search", "q" to q)?.optJSONArray("hits") ?: continue
            var loose: Long? = null
            for (i in 0 until hits.length()) {
                val r = hits.getJSONObject(i).optJSONObject("result") ?: continue
                val t = TasteEngine.norm(r.optString("title").replace(Regex("\\s*[\\(\\[].*?[\\)\\]]\\s*"), " "))
                val a = TasteEngine.norm(r.optJSONObject("primary_artist")?.optString("name").orEmpty())
                val artistOk = a.isNotBlank() && (a.contains(wantA) || wantA.contains(a))
                if (!artistOk) continue
                if (t == wantT) { id = r.optLong("id"); break }
                if (loose == null && t.isNotBlank() && wantT.isNotBlank() && (t.contains(wantT) || wantT.contains(t))) loose = r.optLong("id")
            }
            if (id == null) id = loose
            if (id != null) break
        }
        val songId = id ?: return@withContext null

        val song = get("/songs/$songId", "text_format" to "plain")?.optJSONObject("song")
        val credits = ArrayList<Credit>()
        var description: String? = null
        var url: String? = null
        if (song != null) {
            url = song.optString("url").takeIf { it.isNotBlank() }
            description = song.optJSONObject("description")?.optString("plain")?.trim()?.takeIf { it.length > 30 && it != "?" }
            fun names(key: String) = song.optJSONArray(key)?.let { a -> (0 until a.length()).mapNotNull { a.getJSONObject(it).optString("name").takeIf { n -> n.isNotBlank() } } }.orEmpty()
            names("writer_artists").forEach { credits += Credit("Written by", it) }
            names("producer_artists").forEach { credits += Credit("Produced by", it) }
            names("featured_artists").forEach { credits += Credit("Performed by", it) }
            song.optJSONArray("custom_performances")?.let { perf ->
                for (i in 0 until perf.length()) {
                    val p = perf.getJSONObject(i)
                    val label = when (p.optString("label").lowercase()) {
                        "mixing" -> "Mixed by"; "mastering" -> "Mastered by"; "recording engineer", "engineer" -> "Engineered by"
                        "arranger" -> "Arranged by"; "vocals", "background vocals" -> "Vocals"; else -> p.optString("label")
                    }
                    val artists = p.optJSONArray("artists") ?: continue
                    for (j in 0 until artists.length()) {
                        val n = artists.getJSONObject(j).optString("name")
                        if (n.isNotBlank() && label.isNotBlank()) credits += Credit(label, n)
                    }
                }
            }
        }

        val notes = ArrayList<Annotation>()
        var page = 1
        while (page <= 2 && notes.size < 60) {
            val resp = get("/referents", "song_id" to songId.toString(), "text_format" to "plain", "per_page" to "50", "page" to page.toString()) ?: break
            val refs = resp.optJSONArray("referents")
            if (refs != null) for (i in 0 until refs.length()) {
                val ref = refs.getJSONObject(i)
                val fragment = ref.optString("fragment").trim()
                val ann = ref.optJSONArray("annotations")?.optJSONObject(0) ?: continue
                val body = ann.optJSONObject("body")?.optString("plain")?.trim().orEmpty()
                if (fragment.isBlank() || body.length < 8) continue
                notes += Annotation(fragment, body, ann.optBoolean("verified"))
            }
            if (resp.isNull("next_page")) break
            page++
        }
        GeniusInfo(url, description, credits, notes)
    }

    private companion object { const val API = "https://api.genius.com" }
}

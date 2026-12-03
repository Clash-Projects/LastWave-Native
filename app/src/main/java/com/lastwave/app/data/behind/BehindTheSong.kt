package com.lastwave.app.data.behind

import android.content.Context
import com.lastwave.app.data.jellyfin.JellyConnectivity
import com.lastwave.app.data.jellyfin.JellyfinRepository
import com.lastwave.app.data.jellyfin.jellyfinItemIdOrNull
import com.lastwave.app.data.local.SessionPreferences
import com.lastwave.app.data.local.awaitLoadedSession
import com.lastwave.app.data.network.LastFmApiService
import com.lastwave.app.data.taste.TasteEngine
import com.lastwave.app.playback.PlayableTrack
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs

/** One person on a song. [role] is already a readable label like "Written by". */
data class Credit(val role: String, val name: String, val detail: String? = null)

/** Where the story text came from, so the sheet can say so (and link to it). */
data class Story(val text: String, val source: String, val url: String? = null)

data class Behind(
    val story: Story?,
    val credits: List<Credit>,
    val album: String?,
    val released: String?,
    val genres: List<String>,
    val fetchedAt: Long,
    val annotations: List<Annotation> = emptyList(),
    val geniusUrl: String? = null,
    /** Whether a Genius token was set when this was fetched, so adding one later triggers a refresh. */
    val geniusChecked: Boolean = false,
) {
    val isEmpty: Boolean get() = story == null && credits.isEmpty() && album == null && annotations.isEmpty()
}

/**
 * "Behind the song": who made it and what it's about. Credits come from the tags in your own files (Jellyfin)
 * and MusicBrainz; the story from Last.fm or Wikipedia. Everything is saved on the phone after the first look, so
 * it works offline. Nothing is looked up when you're offline or on a weak connection unless you open the sheet.
 */
@Singleton
class BehindRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val http: OkHttpClient,
    private val repo: JellyfinRepository,
    private val connectivity: JellyConnectivity,
    private val lastFm: LastFmApiService,
    private val session: SessionPreferences,
    private val genius: GeniusClient,
) {
    val hasGenius: Boolean get() = genius.hasToken

    private val dir = File(context.filesDir, "behind").apply { mkdirs() }
    private val mbMutex = Mutex()
    @Volatile private var lastMb = 0L

    /** Saved result if there is one (any age), without touching the network. */
    suspend fun cached(t: PlayableTrack): Behind? = withContext(Dispatchers.IO) { read(file(t)) }

    /** Saved result, or a fresh lookup. Returns null when offline with nothing saved. */
    suspend fun load(t: PlayableTrack, force: Boolean = false): Behind? = withContext(Dispatchers.IO) {
        val f = file(t)
        val saved = read(f)
        val ttl = if (saved?.isEmpty == true) 7L * DAY else 90L * DAY
        if (saved != null && !force && System.currentTimeMillis() - saved.fetchedAt < ttl && (saved.geniusChecked || !genius.hasToken) &&
            !(genius.hasToken && saved.geniusUrl == null && System.currentTimeMillis() - saved.fetchedAt > 6L * 3_600_000L)) return@withContext saved
        if (!connectivity.online.value) return@withContext saved
        val fresh = runCatching { fetch(t) }.getOrNull() ?: return@withContext saved
        runCatching { f.writeText(toJson(fresh).toString()) }
        fresh
    }

    private fun file(t: PlayableTrack): File {
        val k = TasteEngine.norm(t.title) + "|" + TasteEngine.norm(com.lastwave.app.data.taste.PlayStats.mainArtist(t.artist))
        val h = MessageDigest.getInstance("SHA-1").digest(k.toByteArray()).joinToString("") { "%02x".format(it) }
        return File(dir, "$h.json")
    }

    // ---- fetching ----------------------------------------------------------------------------------------

    private suspend fun fetch(t: PlayableTrack): Behind {
        val credits = LinkedHashMap<String, Credit>()
        fun add(c: Credit) { credits.putIfAbsent(c.role + "|" + TasteEngine.norm(c.name), c) }

        // 1) Tags in your own file, via Jellyfin.
        t.jellyfinItemIdOrNull()?.let { id -> runCatching { jellyfinPeople(id) }.getOrNull()?.forEach(::add) }

        // 2) MusicBrainz: performers, producers, writers.
        var album: String? = null; var released: String? = null; var genres = emptyList<String>()
        runCatching { musicBrainz(t) }.getOrNull()?.let { mb ->
            mb.credits.forEach(::add); album = mb.album; released = mb.released; genres = mb.genres
        }

        // 3) Genius: description, credits and lyric annotations (needs a token from Settings).
        val g = if (genius.hasToken) runCatching { genius.lookup(t.title, t.artist) }.getOrNull() else null
        g?.credits?.forEach(::add)

        // 4) The story: Genius first, then Last.fm, then Wikipedia.
        val story = g?.description?.let { Story(it, "Genius", g?.url) }
            ?: runCatching { lastFmStory(t) }.getOrNull() ?: runCatching { wikipediaStory(t) }.getOrNull()

        val ordered = credits.values.sortedBy { ROLE_ORDER.indexOf(it.role).let { i -> if (i < 0) 99 else i } }
        return Behind(story, ordered, album, released, genres, System.currentTimeMillis(), g?.annotations.orEmpty(), g?.url, genius.hasToken)
    }

    private suspend fun jellyfinPeople(id: String): List<Credit> {
        val s = repo.currentSession() ?: return emptyList()
        val json = JSONObject(repo.api().itemWithPeopleJson(s, id))
        val people = json.optJSONArray("People") ?: return emptyList()
        val out = ArrayList<Credit>()
        for (i in 0 until people.length()) {
            val p = people.getJSONObject(i)
            val name = p.optString("Name").takeIf { it.isNotBlank() } ?: continue
            val role = when (p.optString("Type").lowercase()) {
                "composer" -> "Composed by"
                "lyricist", "writer" -> "Written by"
                "producer" -> "Produced by"
                "mixer", "mix" -> "Mixed by"
                "engineer" -> "Engineered by"
                "arranger" -> "Arranged by"
                "conductor" -> "Conducted by"
                else -> null
            } ?: continue
            out += Credit(role, name)
        }
        return out
    }

    private class Mb(val credits: List<Credit>, val album: String?, val released: String?, val genres: List<String>)

    /** MusicBrainz asks for at most one request a second and an identifying User-Agent. */
    private suspend fun mbGet(url: String): JSONObject = mbMutex.withLock {
        val wait = 1100L - (System.currentTimeMillis() - lastMb)
        if (wait > 0) delay(wait)
        try {
            val req = Request.Builder().url(url).header("User-Agent", UA).header("Accept", "application/json").get().build()
            http.newCall(req).execute().use { r ->
                if (!r.isSuccessful) error("MusicBrainz ${r.code}")
                JSONObject(r.body?.string().orEmpty())
            }
        } finally {
            lastMb = System.currentTimeMillis()
        }
    }

    private suspend fun musicBrainz(t: PlayableTrack): Mb? {
        val title = t.title.replace(Regex("\\s*[\\(\\[].*?[\\)\\]]\\s*"), " ").trim().ifBlank { t.title }
        val artist = com.lastwave.app.data.taste.PlayStats.mainArtist(t.artist)
        val q = "recording:\"${title.replace("\"", "")}\" AND artist:\"${artist.replace("\"", "")}\""
        val search = "$MB/recording".toHttpUrl().newBuilder()
            .addQueryParameter("query", q).addQueryParameter("fmt", "json").addQueryParameter("limit", "6").build().toString()
        val recs = mbGet(search).optJSONArray("recordings") ?: return null
        val wantT = TasteEngine.norm(title); val wantA = TasteEngine.norm(artist)
        var best: JSONObject? = null; var bestScore = -1
        for (i in 0 until recs.length()) {
            val r = recs.getJSONObject(i)
            if (TasteEngine.norm(r.optString("title")) != wantT) continue
            val credit = r.optJSONArray("artist-credit")
            var artistOk = false
            if (credit != null) for (j in 0 until credit.length()) {
                if (TasteEngine.norm(credit.getJSONObject(j).optString("name")).contains(wantA) ||
                    TasteEngine.norm(credit.getJSONObject(j).optJSONObject("artist")?.optString("name").orEmpty()).contains(wantA)
                ) artistOk = true
            }
            if (!artistOk) continue
            var score = r.optInt("score")
            val len = r.optLong("length", 0L)
            val dur = t.durationMs ?: 0L
            if (len > 0 && dur > 0 && abs(len - dur) < 4_000) score += 20
            if (score > bestScore) { best = r; bestScore = score }
        }
        val rec = best ?: return null
        val id = rec.getString("id")

        val full = mbGet("$MB/recording/$id?inc=artist-rels+work-rels+releases+genres&fmt=json")
        val credits = ArrayList<Credit>()
        // Main performers from the artist credit.
        full.optJSONArray("artist-credit")?.let { ac ->
            val names = (0 until ac.length()).mapNotNull { ac.getJSONObject(it).optString("name").takeIf { n -> n.isNotBlank() } }
            names.forEach { credits += Credit("Performed by", it) }
        }
        var workId: String? = null
        full.optJSONArray("relations")?.let { rels ->
            for (i in 0 until rels.length()) {
                val rel = rels.getJSONObject(i)
                val type = rel.optString("type").lowercase()
                if (type == "performance") { rel.optJSONObject("work")?.optString("id")?.takeIf { it.isNotBlank() }?.let { workId = it }; continue }
                val name = rel.optJSONObject("artist")?.optString("name").orEmpty()
                if (name.isBlank()) continue
                val attrs = rel.optJSONArray("attributes")?.let { a -> (0 until a.length()).map { a.getString(it) } }.orEmpty()
                roleFor(type)?.let { role ->
                    credits += Credit(role, name, if (role == "Instruments" || role == "Vocals") attrs.joinToString(", ").takeIf { it.isNotBlank() } else null)
                }
            }
        }
        // Writers live on the song itself (the "work"), not the recording.
        workId?.let { w ->
            runCatching { mbGet("$MB/work/$w?inc=artist-rels&fmt=json") }.getOrNull()?.optJSONArray("relations")?.let { rels ->
                for (i in 0 until rels.length()) {
                    val rel = rels.getJSONObject(i)
                    val name = rel.optJSONObject("artist")?.optString("name").orEmpty()
                    if (name.isBlank()) continue
                    when (rel.optString("type").lowercase()) {
                        "composer" -> credits += Credit("Composed by", name)
                        "lyricist" -> credits += Credit("Lyrics by", name)
                        "writer" -> credits += Credit("Written by", name)
                        "arranger" -> credits += Credit("Arranged by", name)
                    }
                }
            }
        }
        val release = full.optJSONArray("releases")?.optJSONObject(0)
        val genres = full.optJSONArray("genres")?.let { g ->
            (0 until g.length()).map { g.getJSONObject(it) }.sortedByDescending { it.optInt("count") }.take(4).map { it.optString("name") }
        }.orEmpty()
        return Mb(credits, release?.optString("title")?.takeIf { it.isNotBlank() }, release?.optString("date")?.takeIf { it.isNotBlank() }, genres)
    }

    private fun roleFor(type: String): String? = when (type) {
        "producer" -> "Produced by"
        "mix" -> "Mixed by"
        "engineer", "recording", "sound" -> "Engineered by"
        "mastering" -> "Mastered by"
        "arranger" -> "Arranged by"
        "composer" -> "Composed by"
        "lyricist" -> "Lyrics by"
        "writer" -> "Written by"
        "vocal" -> "Vocals"
        "instrument" -> "Instruments"
        "performer" -> "Performed by"
        else -> null
    }

    private suspend fun lastFmStory(t: PlayableTrack): Story? {
        val s = session.awaitLoadedSession()
        if (s.apiKey.isBlank()) return null
        val resp = lastFm.get(
            mapOf("method" to "track.getInfo", "track" to t.title, "artist" to t.artist, "autocorrect" to "1", "api_key" to s.apiKey, "format" to "json"),
        )
        if (!resp.isSuccessful) return null
        val wiki = JSONObject(resp.body()?.string().orEmpty()).optJSONObject("track")?.optJSONObject("wiki") ?: return null
        val raw = wiki.optString("content").ifBlank { wiki.optString("summary") }
        val text = raw.replace(Regex("<[^>]*>"), "").replace(Regex("Read more on Last\\.fm.*", RegexOption.DOT_MATCHES_ALL), "")
            .replace("&quot;", "\"").replace("&amp;", "&").trim()
        if (text.length < 40) return null
        return Story(text, "Last.fm", null)
    }

    private fun getText(url: String): String? {
        val req = Request.Builder().url(url).header("User-Agent", UA).get().build()
        return http.newCall(req).execute().use { r -> if (r.isSuccessful) r.body?.string() else null }
    }

    private fun wikipediaStory(t: PlayableTrack): Story? {
        val artist = com.lastwave.app.data.taste.PlayStats.mainArtist(t.artist)
        val q = "${t.title} $artist song"
        val search = "https://en.wikipedia.org/w/rest.php/v1/search/page".toHttpUrl().newBuilder()
            .addQueryParameter("q", q).addQueryParameter("limit", "5").build().toString()
        val pages = JSONObject(getText(search) ?: return null).optJSONArray("pages") ?: return null
        val wantT = TasteEngine.norm(t.title.replace(Regex("\\s*[\\(\\[].*?[\\)\\]]\\s*"), " "))
        val wantA = TasteEngine.norm(artist)
        for (i in 0 until pages.length()) {
            val p = pages.getJSONObject(i)
            val desc = p.optString("description").lowercase()
            val title = TasteEngine.norm(p.optString("title").replace(Regex("\\s*\\(.*?\\)"), ""))
            if (title != wantT) continue
            if (!(desc.contains("song") || desc.contains("single"))) continue
            val about = TasteEngine.norm(desc + " " + p.optString("excerpt").replace(Regex("<[^>]*>"), ""))
            if (!about.contains(wantA)) continue
            val key = p.optString("key")
            val extractUrl = "https://en.wikipedia.org/w/api.php".toHttpUrl().newBuilder()
                .addQueryParameter("action", "query").addQueryParameter("prop", "extracts").addQueryParameter("exintro", "1")
                .addQueryParameter("explaintext", "1").addQueryParameter("redirects", "1").addQueryParameter("titles", p.optString("title"))
                .addQueryParameter("format", "json").build().toString()
            val pagesObj = JSONObject(getText(extractUrl) ?: continue).optJSONObject("query")?.optJSONObject("pages") ?: continue
            val first = pagesObj.keys().asSequence().firstOrNull()?.let { pagesObj.optJSONObject(it) } ?: continue
            val text = first.optString("extract").trim()
            if (text.length < 60) continue
            return Story(trimAtParagraph(text, 1600), "Wikipedia", "https://en.wikipedia.org/wiki/$key")
        }
        return null
    }

    private fun trimAtParagraph(text: String, max: Int): String {
        if (text.length <= max) return text
        val cut = text.lastIndexOf("\n", max).takeIf { it > max / 2 } ?: text.lastIndexOf(". ", max).takeIf { it > max / 2 }?.plus(1) ?: max
        return text.substring(0, cut).trim()
    }

    // ---- cache -------------------------------------------------------------------------------------------

    private fun toJson(b: Behind) = JSONObject().apply {
        b.story?.let { put("story", JSONObject().put("text", it.text).put("source", it.source).put("url", it.url)) }
        put("credits", JSONArray().also { a -> b.credits.forEach { a.put(JSONObject().put("role", it.role).put("name", it.name).put("detail", it.detail)) } })
        put("album", b.album); put("released", b.released)
        put("genres", JSONArray(b.genres)); put("at", b.fetchedAt)
        put("annotations", JSONArray().also { a -> b.annotations.forEach { a.put(JSONObject().put("f", it.fragment).put("t", it.text).put("v", it.verified)) } })
        put("geniusUrl", b.geniusUrl); put("geniusChecked", b.geniusChecked)
    }

    private fun read(f: File): Behind? = runCatching {
        if (!f.exists()) return null
        val j = JSONObject(f.readText())
        val st = j.optJSONObject("story")
        val cr = j.optJSONArray("credits")
        Behind(
            st?.let { Story(it.getString("text"), it.getString("source"), it.optString("url").takeIf { u -> u.isNotBlank() && u != "null" }) },
            (0 until (cr?.length() ?: 0)).map { i -> cr!!.getJSONObject(i).let { Credit(it.getString("role"), it.getString("name"), it.optString("detail").takeIf { d -> d.isNotBlank() && d != "null" }) } },
            j.optString("album").takeIf { it.isNotBlank() && it != "null" },
            j.optString("released").takeIf { it.isNotBlank() && it != "null" },
            j.optJSONArray("genres")?.let { g -> (0 until g.length()).map { g.getString(it) } }.orEmpty(),
            j.optLong("at"),
            j.optJSONArray("annotations")?.let { a -> (0 until a.length()).map { a.getJSONObject(it).let { o -> Annotation(o.getString("f"), o.getString("t"), o.optBoolean("v")) } } }.orEmpty(),
            j.optString("geniusUrl").takeIf { it.isNotBlank() && it != "null" },
            j.optBoolean("geniusChecked"),
        )
    }.getOrNull()

    private companion object {
        const val MB = "https://musicbrainz.org/ws/2"
        const val UA = "JellyWave/1.0 (https://github.com/pinesicles/LastWave-JF)"
        const val DAY = 86_400_000L
        val ROLE_ORDER = listOf("Performed by", "Written by", "Lyrics by", "Composed by", "Arranged by", "Produced by", "Mixed by", "Engineered by", "Mastered by", "Vocals", "Instruments", "Conducted by")
    }
}

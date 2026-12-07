package com.lastwave.app.data.follow

import android.net.Uri
import com.lastwave.app.data.jellyfin.importer.ImportMatcher
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

data class OnlineTrack(val title: String, val album: String?, val cover: String?, val url: String?)
data class OnlineAlbum(val title: String, val cover: String?, val year: String?, val url: String?, val type: String?)
data class ArtistProfile(
    val name: String, val image: String?, val fans: Long, val bio: String?, val bioUrl: String?,
    val deezerUrl: String?, val appleUrl: String?, val tracks: List<OnlineTrack>, val albums: List<OnlineAlbum>,
) {
    /** Where to open this artist in the big services. Apple and Deezer link straight to them; the rest open a search. */
    fun links(): List<Pair<String, String>> {
        val q = Uri.encode(name)
        return listOfNotNull(
            "YT Music" to "https://music.youtube.com/search?q=$q",
            "Apple Music" to (appleUrl ?: "https://music.apple.com/search?term=$q"),
            "Spotify" to "https://open.spotify.com/search/$q",
            "Tidal" to "https://tidal.com/search?q=$q",
            "Deezer" to (deezerUrl ?: "https://www.deezer.com/search/$q"),
        )
    }
}

/** An artist's public profile from the free Deezer, Apple (iTunes) and Wikipedia APIs. No accounts or keys; cached for the session. */
@Singleton
class ArtistProfiles @Inject constructor() {
    private val http by lazy { OkHttpClient.Builder().callTimeout(12, TimeUnit.SECONDS).build() }
    private val cache = HashMap<String, ArtistProfile>()

    private fun json(url: String): JSONObject? = runCatching {
        http.newCall(Request.Builder().url(url).header("User-Agent", "JellyWave/1.0").build()).execute().use { r ->
            if (!r.isSuccessful) null else JSONObject(r.body?.string().orEmpty())
        }
    }.getOrNull()

    suspend fun get(name: String): ArtistProfile? = withContext(Dispatchers.IO) {
        val key = ImportMatcher.norm(name)
        cache[key]?.let { return@withContext it }
        runCatching { fetch(name) }.getOrNull()?.also { cache[key] = it }
    }

    private fun fetch(name: String): ArtistProfile? {
        val q = Uri.encode(name)
        val want = ImportMatcher.norm(name)
        val found = json("https://api.deezer.com/search/artist?q=$q&limit=5")?.optJSONArray("data")
        val hits = found?.let { a -> (0 until a.length()).map { a.getJSONObject(it) } }.orEmpty()
        val dz = hits.firstOrNull { ImportMatcher.norm(it.optString("name")) == want } ?: hits.firstOrNull()
        val id = dz?.optLong("id", 0L) ?: 0L
        val tracks = if (id > 0) json("https://api.deezer.com/artist/$id/top?limit=10")?.optJSONArray("data")?.let { a ->
            (0 until a.length()).map { a.getJSONObject(it) }.map {
                OnlineTrack(it.optString("title"), it.optJSONObject("album")?.optString("title"), it.optJSONObject("album")?.optString("cover_medium"), it.optString("link").ifBlank { null })
            }
        }.orEmpty() else emptyList()
        val albums = if (id > 0) json("https://api.deezer.com/artist/$id/albums?limit=100")?.optJSONArray("data")?.let { a ->
            (0 until a.length()).map { a.getJSONObject(it) }.map {
                OnlineAlbum(it.optString("title"), it.optString("cover_medium").ifBlank { null }, it.optString("release_date").take(4).ifBlank { null }, it.optString("link").ifBlank { null }, it.optString("record_type").ifBlank { null })
            }.sortedByDescending { it.year.orEmpty() }
        }.orEmpty() else emptyList()
        val apple = json("https://itunes.apple.com/search?term=$q&entity=musicArtist&limit=1")
            ?.optJSONArray("results")?.optJSONObject(0)?.optString("artistLinkUrl")?.ifBlank { null }
        var bio: String? = null; var bioUrl: String? = null
        for (title in listOf(name, "$name (band)", "$name (musician)", "$name (singer)", "$name (rapper)")) {
            val o = json("https://en.wikipedia.org/api/rest_v1/page/summary/" + Uri.encode(title.replace(' ', '_'))) ?: continue
            val text = o.optString("extract")
            val music = Regex("band|singer|musician|rapper|duo|group|composer|songwriter|producer|\\bDJ\\b", RegexOption.IGNORE_CASE)
            if (o.optString("type") != "disambiguation" && text.isNotBlank() && music.containsMatchIn(text.take(400))) {
                bio = text; bioUrl = o.optJSONObject("content_urls")?.optJSONObject("mobile")?.optString("page"); break
            }
        }
        if (dz == null && bio == null && apple == null) return null
        return ArtistProfile(
            dz?.optString("name")?.ifBlank { null } ?: name, dz?.optString("picture_xl")?.ifBlank { null }, dz?.optLong("nb_fan", 0L) ?: 0L,
            bio, bioUrl, dz?.optString("link")?.ifBlank { null }, apple, tracks, albums,
        )
    }
}

@EntryPoint
@InstallIn(SingletonComponent::class)
interface ProfilesEntry { fun profiles(): ArtistProfiles }

fun profilesEntry(context: android.content.Context): ProfilesEntry =
    EntryPointAccessors.fromApplication(context.applicationContext, ProfilesEntry::class.java)

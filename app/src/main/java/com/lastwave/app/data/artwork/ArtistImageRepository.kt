package com.lastwave.app.data.artwork

import android.content.Context
import com.lastwave.app.data.jellyfin.JellyConnectivity
import com.lastwave.app.data.jellyfin.JellyfinRepository
import com.lastwave.app.data.taste.PlayStats
import com.lastwave.app.data.taste.TasteEngine
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Artist photos for anywhere in the app. Looks in your Jellyfin library first (its own artist picture), then Deezer's
 * public artist search (no key needed). Answers are saved, so a photo is looked up once and then costs nothing; a miss
 * is remembered for two weeks. Offline it only answers from what is saved.
 */
@Singleton
class ArtistImageRepository @Inject constructor(
    @ApplicationContext context: Context,
    private val http: OkHttpClient,
    private val repo: JellyfinRepository,
    private val connectivity: JellyConnectivity,
) {
    private val prefs = context.getSharedPreferences("jw_artist_img", Context.MODE_PRIVATE)
    private val memory = ConcurrentHashMap<String, String>()   // key -> url, "" = known miss
    private val gate = Semaphore(2)

    private fun keyOf(name: String) = TasteEngine.norm(PlayStats.mainArtist(name))

    /** A saved answer without any network, or null when unknown (or when the photo lives in your library, which needs a lookup). */
    fun peek(name: String): String? {
        val key = keyOf(name).ifBlank { return null }
        memory[key]?.let { return it.ifBlank { null } }
        val saved = prefs.getString(key, null) ?: return null
        val value = saved.substringBefore("|")
        if (value == "-" || value == "jf") return null
        return value.also { memory[key] = it }
    }

    /** Saved answer, or a fresh lookup. Null when there's no photo (or it's offline and nothing is saved). */
    suspend fun url(name: String): String? {
        val key = keyOf(name).ifBlank { return null }
        peek(name)?.let { return it }
        val saved = prefs.getString(key, null)
        val value = saved?.substringBefore("|")
        val at = saved?.substringAfter("|", "")?.toLongOrNull() ?: 0L
        val now = System.currentTimeMillis()
        if (value == "-" && now - at < MISS_TTL) return null
        val mainName = PlayStats.mainArtist(name)
        return withContext(Dispatchers.IO) {
            gate.withPermit {
                // 1) Your own library (works on your server even without internet).
                val jf = runCatching {
                    val item = repo.findArtist(mainName)
                    if (item?.imageTags?.get("Primary") != null) repo.imageUrl(item, 400) else null
                }.getOrNull()
                if (jf != null) { prefs.edit().putString(key, "jf|$now").apply(); memory[key] = jf; return@withPermit jf }
                // 2) Deezer.
                if (!connectivity.online.value) return@withPermit null
                val deezer = runCatching { deezer(mainName, key) }.getOrNull()
                if (deezer != null) { prefs.edit().putString(key, "$deezer|$now").apply(); memory[key] = deezer; deezer }
                else { prefs.edit().putString(key, "-|$now").apply(); memory[key] = ""; null }
            }
        }
    }

    private fun deezer(name: String, key: String): String? {
        val url = "https://api.deezer.com/search/artist".toHttpUrl().newBuilder().addQueryParameter("q", name).addQueryParameter("limit", "5").build()
        val body = http.newCall(Request.Builder().url(url).get().build()).execute().use { r -> if (r.isSuccessful) r.body?.string() else null } ?: return null
        val data = JSONObject(body).optJSONArray("data") ?: return null
        for (i in 0 until data.length()) {
            val a = data.getJSONObject(i)
            if (TasteEngine.norm(a.optString("name")) != key) continue
            val pic = a.optString("picture_xl").ifBlank { a.optString("picture_big") }
            // Deezer serves a blank placeholder for artists without a photo.
            if (pic.isNotBlank() && !pic.contains("/artist//")) return pic
        }
        return null
    }

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Entry { fun artistImages(): ArtistImageRepository }

    companion object {
        private const val MISS_TTL = 14L * 86_400_000L
        fun get(context: Context): ArtistImageRepository =
            EntryPointAccessors.fromApplication(context.applicationContext, Entry::class.java).artistImages()
    }
}

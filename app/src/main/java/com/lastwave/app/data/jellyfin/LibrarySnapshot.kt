package com.lastwave.app.data.jellyfin

import android.content.Context
import android.net.ConnectivityManager
import com.lastwave.app.data.jellyfin.importer.ImportMatcher
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * A copy of the server's library index (albums, artists, playlists, songs: names and ids, no audio) kept on the phone,
 * so the whole library can be browsed and searched with no server. Refreshed on Wi-Fi at most every 3 days.
 * Songs that aren't downloaded still can't be played offline.
 */
@Singleton
class LibrarySnapshot @Inject constructor(
    @ApplicationContext private val context: Context,
    private val api: JellyfinApi,
    private val store: JellyfinSessionStore,
    private val connectivity: JellyConnectivity,
) {
    private class Data(
        val albums: List<JfItem>, val artists: List<JfItem>, val playlists: List<JfItem>, val songs: List<JfItem>,
        val playlistSongs: Map<String, List<String>>,
    ) {
        val songById: Map<String, JfItem> by lazy { songs.associateBy { it.id } }
        val songsByAlbum: Map<String, List<JfItem>> by lazy {
            songs.filter { it.albumId != null }.groupBy { it.albumId!! }
                .mapValues { e -> e.value.sortedWith(compareBy({ it.discNumber ?: 0 }, { it.trackNumber ?: 0 }, { it.name.orEmpty() })) }
        }
    }

    private val dir = File(context.filesDir, "jw-library")
    private val json = Json { ignoreUnknownKeys = true }
    private val list = ListSerializer(JfItem.serializer())
    private val mutex = Mutex()
    private val prefs = context.getSharedPreferences("jw_library_snapshot", Context.MODE_PRIVATE)
    @Volatile private var data: Data? = null

    val hasData: Boolean get() = data() != null

    private fun read(name: String): List<JfItem> =
        runCatching { json.decodeFromString(list, File(dir, "$name.json").readText()) }.getOrDefault(emptyList())

    private fun data(): Data? {
        data?.let { return it }
        if (!File(dir, "albums.json").exists()) return null
        val ps = runCatching {
            val o = JSONObject(File(dir, "playlist-songs.json").readText())
            o.keys().asSequence().associateWith { k -> o.getJSONArray(k).let { a -> (0 until a.length()).map { a.getString(it) } } }
        }.getOrDefault(emptyMap())
        return Data(read("albums"), read("artists"), read("playlists"), read("songs"), ps).also { data = it }
    }

    private fun trim(i: JfItem) = i.copy(mediaSources = emptyList(), providerIds = emptyMap())

    private fun metered(): Boolean = runCatching {
        (context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager).isActiveNetworkMetered
    }.getOrDefault(true)

    suspend fun syncIfDue(force: Boolean = false) = mutex.withLock {
        val s = store.current() ?: return@withLock
        if (!connectivity.online.value) return@withLock
        val last = prefs.getLong("at", 0L)
        if (!force && (metered() || System.currentTimeMillis() - last < 3 * 86_400_000L)) return@withLock
        withContext(Dispatchers.IO) {
            runCatching {
                suspend fun all(fetch: suspend (Int) -> JfPage): List<JfItem> {
                    val out = ArrayList<JfItem>()
                    while (true) {
                        val p = fetch(out.size)
                        out += p.items
                        if (p.items.isEmpty() || !p.hasMore) break
                    }
                    return out.map(::trim)
                }
                val albums = all { api.albums(s, it, 500) }
                val artists = all { api.albumArtists(s, it, 500) }
                val songs = all { api.tracks(s, it, 500) }
                val playlists = api.playlists(s).items.map(::trim)
                val ps = JSONObject()
                playlists.forEach { p ->
                    val ids = runCatching { api.playlistTracks(s, p.id).items.map { it.id } }.getOrNull() ?: return@forEach
                    ps.put(p.id, JSONArray(ids))
                }
                dir.mkdirs()
                File(dir, "albums.json").writeText(json.encodeToString(list, albums))
                File(dir, "artists.json").writeText(json.encodeToString(list, artists))
                File(dir, "songs.json").writeText(json.encodeToString(list, songs))
                File(dir, "playlists.json").writeText(json.encodeToString(list, playlists))
                File(dir, "playlist-songs.json").writeText(ps.toString())
                data = null
                prefs.edit().putLong("at", System.currentTimeMillis()).apply()
            }
        }
    }

    // ---- reading ----------------------------------------------------------------------------

    private fun page(items: List<JfItem>, start: Int, limit: Int) =
        JfPage(items.drop(start).take(limit), items.size, start)

    fun albumsPage(start: Int, limit: Int, favouritesOnly: Boolean): JfPage? =
        data()?.let { d -> page(if (favouritesOnly) d.albums.filter { it.isFavorite } else d.albums, start, limit) }

    fun artistsPage(start: Int, limit: Int, favouritesOnly: Boolean): JfPage? =
        data()?.let { d -> page(if (favouritesOnly) d.artists.filter { it.isFavorite } else d.artists, start, limit) }

    fun playlistsPage(): JfPage? = data()?.let { page(it.playlists, 0, Int.MAX_VALUE) }

    fun songsPage(start: Int, limit: Int): JfPage? = data()?.let { page(it.songs, start, limit) }

    fun albumSongs(albumId: String): List<JfItem> = data()?.songsByAlbum?.get(albumId).orEmpty()

    fun playlistSongs(id: String): List<JfItem> = data()?.let { d -> d.playlistSongs[id].orEmpty().mapNotNull { d.songById[it] } }.orEmpty()

    fun artistAlbums(artist: JfItem): List<JfItem> {
        val n = ImportMatcher.norm(artist.name.orEmpty())
        return data()?.albums.orEmpty().filter { ImportMatcher.norm(it.albumArtist.orEmpty()) == n }.sortedByDescending { it.year ?: 0 }
    }

    /** An album of yours matching an online release (title may carry " - Single" / " - EP"). */
    fun findAlbum(title: String, artist: String): JfItem? {
        val t = ImportMatcher.norm(title.replace(Regex("\\s+-\\s+(Single|EP)$", RegexOption.IGNORE_CASE), ""))
        val a = ImportMatcher.norm(artist)
        if (t.isBlank()) return null
        return data()?.albums?.firstOrNull { al ->
            val n = ImportMatcher.norm(al.name.orEmpty())
            (n == t || n.startsWith(t) || t.startsWith(n)) && ImportMatcher.norm(al.albumArtist.orEmpty()).let { it == a || it.contains(a) || a.contains(it) }
        }
    }

    fun findArtist(name: String): JfItem? {
        val n = ImportMatcher.norm(name)
        return data()?.artists?.firstOrNull { ImportMatcher.norm(it.name.orEmpty()) == n }
    }

    fun search(q: String): Result? = data()?.let { d ->
        val t = q.trim()
        fun JfItem.hit() = name.orEmpty().contains(t, true) || albumArtist.orEmpty().contains(t, true) || artists.any { it.contains(t, true) }
        Result(
            albums = d.albums.filter { it.hit() }.take(60),
            artists = d.artists.filter { it.name.orEmpty().contains(t, true) }.take(40),
            playlists = d.playlists.filter { it.name.orEmpty().contains(t, true) },
            songs = d.songs.filter { it.hit() || it.album.orEmpty().contains(t, true) }.take(100),
        )
    }

    class Result(val albums: List<JfItem>, val artists: List<JfItem>, val playlists: List<JfItem>, val songs: List<JfItem>)

    /** "3 days ago" style note for settings or messages; null when nothing has been saved yet. */
    fun savedAt(): Long? = prefs.getLong("at", 0L).takeIf { it > 0 }
}

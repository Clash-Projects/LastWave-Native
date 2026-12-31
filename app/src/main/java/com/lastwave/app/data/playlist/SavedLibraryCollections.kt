package com.lastwave.app.data.playlist

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Persistent library store for saved albums and followed artists, mirroring
 * [LocalOfflineRepository]. Keeps local-only entries working when signed out
 * and merges fresh YouTube Music library lists cleanly without duplicates.
 */
@Singleton
class SavedLibraryCollections @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    @Serializable
    data class SavedLibraryAlbum(
        val id: String,
        val title: String,
        val artist: String,
        val artworkUrl: String? = null,
        val browseId: String? = null,
        val playlistId: String? = null,
        val year: String? = null,
        val fromYouTube: Boolean = false,
        val savedAtMs: Long = System.currentTimeMillis(),
    )

    @Serializable
    data class SavedLibraryArtist(
        val id: String,
        val name: String,
        val artworkUrl: String? = null,
        val browseId: String? = null,
        val fromYouTube: Boolean = false,
        val savedAtMs: Long = System.currentTimeMillis(),
    )

    @Serializable
    private data class Snapshot(
        val albums: List<SavedLibraryAlbum> = emptyList(),
        val artists: List<SavedLibraryArtist> = emptyList(),
        // An explicit unfollow wins over local play counts and stale subscription responses.
        val unfollowed: Set<String> = emptySet(),
    )

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
    private val mutex = Mutex()
    private var snapshot = Snapshot()

    private val storeFile: File
        get() = File(File(context.filesDir, "library").apply { mkdirs() }, "saved_collections.json")

    private val _albums = MutableStateFlow<List<SavedLibraryAlbum>>(emptyList())
    val albums: StateFlow<List<SavedLibraryAlbum>> = _albums.asStateFlow()

    private val _artists = MutableStateFlow<List<SavedLibraryArtist>>(emptyList())
    val artists: StateFlow<List<SavedLibraryArtist>> = _artists.asStateFlow()

    init {
        check(mutex.tryLock())
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val loaded = loadFromDisk()
                snapshot = loaded
                _albums.value = loaded.albums
                _artists.value = loaded.artists
            } finally {
                mutex.unlock()
            }
        }
    }

    fun isAlbumSaved(title: String, artist: String, browseId: String?): Boolean {
        val key = albumKey(title, artist, browseId)
        return _albums.value.any { it.id == key }
    }

    fun isArtistSaved(name: String, browseId: String?): Boolean {
        val key = artistKey(name, browseId)
        return _artists.value.any { it.id == key }
    }

    suspend fun saveAlbum(
        title: String,
        artist: String,
        artworkUrl: String? = null,
        browseId: String? = null,
        playlistId: String? = null,
        year: String? = null,
        fromYouTube: Boolean = false,
    ): SavedLibraryAlbum = withContext(Dispatchers.IO) {
        val key = albumKey(title, artist, browseId)
        val entry = SavedLibraryAlbum(
            id = key,
            title = title.trim().ifBlank { "Album" },
            artist = artist.trim(),
            artworkUrl = artworkUrl?.takeIf { it.isNotBlank() },
            browseId = browseId?.takeIf { it.isNotBlank() },
            playlistId = playlistId?.removePrefix("VL")?.takeIf { it.isNotBlank() },
            year = year?.takeIf { it.isNotBlank() },
            fromYouTube = fromYouTube,
        )
        mutex.withLock {
            val next = (listOf(entry) + snapshot.albums.filterNot { it.id == key })
            commitLocked(snapshot.copy(albums = next))
        }
        entry
    }

    suspend fun removeAlbum(id: String) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val next = snapshot.albums.filterNot { it.id == id }
            if (next.size != snapshot.albums.size) {
                commitLocked(snapshot.copy(albums = next))
            }
        }
    }

    internal suspend fun releaseAudience() = mutex.withLock {
        snapshot.artists.filterNot { it.fromYouTube } to snapshot.unfollowed
    }

    suspend fun saveArtist(
        name: String,
        artworkUrl: String? = null,
        browseId: String? = null,
        fromYouTube: Boolean = false,
    ): SavedLibraryArtist = withContext(Dispatchers.IO) {
        val key = artistKey(name, browseId)
        val entry = SavedLibraryArtist(
            id = key,
            name = name.trim().ifBlank { "Artist" },
            artworkUrl = artworkUrl?.takeIf { it.isNotBlank() },
            browseId = browseId?.takeIf { it.isNotBlank() },
            fromYouTube = fromYouTube,
        )
        mutex.withLock {
            val next = (listOf(entry) + snapshot.artists.filterNot { it.id == key })
            commitLocked(snapshot.copy(artists = next, unfollowed = snapshot.unfollowed - key))
        }
        entry
    }

    suspend fun removeArtist(id: String) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val next = snapshot.artists.filterNot { it.id == id }
            if (next.size != snapshot.artists.size) {
                commitLocked(snapshot.copy(artists = next, unfollowed = snapshot.unfollowed + id))
            }
        }
    }

    /** Merges a fresh YouTube Music saved-albums list while preserving local-only saves. */
    suspend fun replaceYouTubeAlbums(ytAlbums: List<SavedLibraryAlbum>) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val byId = LinkedHashMap<String, SavedLibraryAlbum>()
            val existingById = snapshot.albums.associateBy { it.id }
            for (album in ytAlbums) {
                val prev = existingById[album.id]
                byId[album.id] = album.copy(
                    fromYouTube = true,
                    playlistId = album.playlistId ?: prev?.playlistId,
                    artworkUrl = album.artworkUrl ?: prev?.artworkUrl,
                    artist = album.artist.ifBlank { prev?.artist.orEmpty() },
                    year = album.year ?: prev?.year,
                )
            }
            for (local in snapshot.albums) {
                if (!local.fromYouTube && local.id !in byId) {
                    byId[local.id] = local
                }
            }
            commitLocked(snapshot.copy(albums = byId.values.toList()))
        }
    }

    /** Merges a fresh YouTube Music subscribed-artists list while preserving local-only follows. */
    suspend fun replaceYouTubeArtists(ytArtists: List<SavedLibraryArtist>) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val byId = LinkedHashMap<String, SavedLibraryArtist>()
            val existingById = snapshot.artists.associateBy { it.id }
            for (artist in ytArtists) {
                val prev = existingById[artist.id]
                byId[artist.id] = artist.copy(
                    fromYouTube = true,
                    artworkUrl = artist.artworkUrl ?: prev?.artworkUrl,
                )
            }
            for (local in snapshot.artists) {
                if (!local.fromYouTube && local.id !in byId) {
                    byId[local.id] = local
                }
            }
            commitLocked(snapshot.copy(artists = byId.values.toList()))
        }
    }

    private fun commitLocked(next: Snapshot) {
        snapshot = next
        _albums.value = next.albums
        _artists.value = next.artists
        runCatching {
            val target = storeFile
            val tmp = File(target.parentFile, "${target.name}.tmp")
            tmp.writeText(json.encodeToString(next))
            if (!tmp.renameTo(target)) {
                target.writeText(json.encodeToString(next))
                tmp.delete()
            }
        }
    }

    private fun loadFromDisk(): Snapshot = runCatching {
        val file = storeFile
        if (!file.exists()) return@runCatching Snapshot()
        json.decodeFromString<Snapshot>(file.readText())
    }.getOrDefault(Snapshot())

    companion object {
        fun albumKey(title: String, artist: String, browseId: String?): String {
            val cleanBrowse = browseId?.trim()?.removePrefix("VL")?.takeIf { it.isNotBlank() }
            if (cleanBrowse != null) return cleanBrowse
            return "${title.trim().lowercase()}|${artist.trim().lowercase()}"
        }

        fun artistKey(name: String, browseId: String?): String {
            val cleanBrowse = browseId?.trim()?.takeIf { it.isNotBlank() }
            if (cleanBrowse != null) return cleanBrowse
            return name.trim().lowercase()
        }
    }
}

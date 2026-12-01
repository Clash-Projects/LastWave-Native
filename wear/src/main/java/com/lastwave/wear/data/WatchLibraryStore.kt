package com.lastwave.wear.data

import android.content.Context
import com.lastwave.core.sync.WearPlaylistItem
import com.lastwave.core.sync.WearTrackItem
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

/**
 * Lightweight JSON disk store for synced playlists, track snapshots, and recent
 * searches so the watch retains its library across reboots and phone disconnects.
 */
class WatchLibraryStore(rootDir: File) {

    constructor(context: Context) : this(File(context.filesDir, "wear_library"))

    private val dir: File = rootDir.apply { mkdirs() }
    private val json = Json { ignoreUnknownKeys = true }

    private val playlistsFile get() = File(dir, "playlists.json")
    private val recentSearchesFile get() = File(dir, "recent_searches.json")

    fun loadPlaylists(): List<WearPlaylistItem> = runCatching {
        if (!playlistsFile.exists()) return emptyList()
        json.decodeFromString<List<WearPlaylistItem>>(playlistsFile.readText())
    }.getOrDefault(emptyList())

    fun savePlaylists(playlists: List<WearPlaylistItem>) {
        runCatching {
            dir.mkdirs()
            playlistsFile.writeText(json.encodeToString(playlists))
        }
    }

    fun loadAllPlaylistTracks(): Map<String, List<WearTrackItem>> = runCatching {
        val files = dir.listFiles { file ->
            file.isFile && file.name.startsWith(TRACK_FILE_PREFIX) && file.name.endsWith(".json")
        } ?: return emptyMap()
        buildMap {
            for (file in files) {
                val id = file.name
                    .removePrefix(TRACK_FILE_PREFIX)
                    .removeSuffix(".json")
                    .let(::unsanitizeId)
                val tracks = runCatching {
                    json.decodeFromString<List<WearTrackItem>>(file.readText())
                }.getOrNull()
                if (id.isNotBlank() && tracks != null) {
                    put(id, tracks)
                }
            }
        }
    }.getOrDefault(emptyMap())

    fun savePlaylistTracks(playlistId: String, tracks: List<WearTrackItem>) {
        if (playlistId.isBlank()) return
        runCatching {
            dir.mkdirs()
            trackFile(playlistId).writeText(json.encodeToString(tracks))
        }
    }

    fun loadRecentSearches(): List<String> = runCatching {
        if (!recentSearchesFile.exists()) return emptyList()
        json.decodeFromString<List<String>>(recentSearchesFile.readText())
    }.getOrDefault(emptyList())

    fun addRecentSearch(query: String): List<String> {
        val trimmed = query.trim()
        if (trimmed.isBlank()) return loadRecentSearches()
        val updated = (listOf(trimmed) + loadRecentSearches().filterNot { it.equals(trimmed, ignoreCase = true) })
            .take(MAX_RECENT_SEARCHES)
        runCatching {
            dir.mkdirs()
            recentSearchesFile.writeText(json.encodeToString(updated))
        }
        return updated
    }

    fun clearRecentSearches() {
        runCatching {
            if (recentSearchesFile.exists()) recentSearchesFile.delete()
        }
    }

    private fun trackFile(playlistId: String): File =
        File(dir, "$TRACK_FILE_PREFIX${sanitizeId(playlistId)}.json")

    private fun sanitizeId(id: String): String =
        id.replace("%", "%25").replace("/", "%2F")

    private fun unsanitizeId(encoded: String): String =
        encoded.replace("%2F", "/").replace("%25", "%")

    private companion object {
        const val TRACK_FILE_PREFIX = "tracks_"
        const val MAX_RECENT_SEARCHES = 12
    }
}

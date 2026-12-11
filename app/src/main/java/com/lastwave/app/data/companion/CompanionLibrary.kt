package com.lastwave.app.data.companion

import androidx.room.withTransaction
import com.lastwave.app.data.generate.StoredTrack
import com.lastwave.app.data.generate.toGenerated
import com.lastwave.app.data.generate.youtubeVideoIdOrNull
import com.lastwave.app.data.local.db.AppDatabase
import com.lastwave.app.data.local.db.SavedPlaylistEntity
import com.lastwave.app.data.local.db.listeningTrackKey
import com.lastwave.app.data.local.db.scrobbleListen
import com.lastwave.app.data.playlist.LIKED_SONGS_MODE
import com.lastwave.app.data.playlist.LIKED_SONGS_TITLE
import com.lastwave.app.data.playlist.LOCAL_SONGS_MODE
import com.lastwave.app.data.playlist.PlaylistRepository
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import java.util.UUID
import javax.inject.Inject

internal const val LIBRARY_BODY_LIMIT = 16 * 1024 * 1024

@Serializable
internal data class CompanionLibrarySnapshot(
    val playlists: List<CompanionPlaylist>,
    val likes: List<CompanionLibraryTrack>,
    val history: List<CompanionListen>,
    val nextCursor: String? = null,
)

@Serializable
internal data class CompanionPlaylist(val id: String, val title: String, val tracks: List<CompanionLibraryTrack>)

@Serializable
internal data class CompanionLibraryTrack(
    val videoId: String,
    val name: String,
    val artist: String,
    val album: String,
    val durationSeconds: Long,
)

@Serializable
internal data class CompanionListen(
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val playedAtMillis: Long,
) {
    fun key() = listeningTrackKey(title, artist) to (playedAtMillis / 1_000)
}

internal class CompanionLibrary @Inject constructor(
    private val db: AppDatabase,
    private val repository: PlaylistRepository,
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val portableId = Regex("[A-Za-z0-9_-]{11}")

    suspend fun snapshot(): CompanionLibrarySnapshot = db.withTransaction {
        val dao = db.savedPlaylistDao()
        val playlists = mutableListOf<CompanionPlaylist>()
        val likes = mutableListOf<CompanionLibraryTrack>()
        for (row in dao.getAll()) {
            if (row.mode == LOCAL_SONGS_MODE) continue
            val tracks = storedTracks(row).mapNotNull(::toWire)
            if (row.mode == LIKED_SONGS_MODE) {
                likes += tracks
            } else if (row.title.isNotBlank()) {
                val id = row.companionId ?: UUID.randomUUID().toString().also {
                    dao.assignCompanionId(row.id, it)
                }
                playlists += CompanionPlaylist(id, row.title, tracks)
            }
        }
        val history = db.listeningHistoryDao().getTimelineEvents().map {
            CompanionListen(it.title, it.artist, it.album, it.durationMs.coerceAtLeast(0L), it.listenedAtMillis)
        }
        CompanionLibrarySnapshot(playlists, likes, history)
    }

    suspend fun merge(incoming: CompanionLibrarySnapshot) {
        require(incoming.playlists.distinctBy { it.id }.size == incoming.playlists.size)
        require(incoming.playlists.all { it.title.isNotBlank() && UUID.fromString(it.id).toString() == it.id })
        db.withTransaction {
            val dao = db.savedPlaylistDao()
            val local = dao.getAll()
            val byId = local.filter { it.mode != LOCAL_SONGS_MODE }.associateBy { it.companionId }
            var nextId = maxOf(System.currentTimeMillis(), (local.maxOfOrNull { it.id } ?: 0) + 1)
            for (remote in incoming.playlists) {
                val row = byId[remote.id] ?: SavedPlaylistEntity(
                    id = nextId++, title = remote.title, subtitle = "", mode = "custom",
                    tracksJson = "[]", createdAtMillis = System.currentTimeMillis(), companionId = remote.id,
                )
                val merged = mergeTracks(row, remote.tracks)
                if (byId[remote.id] == null || merged != row.tracksJson) dao.upsert(row.copy(tracksJson = merged))
            }
            if (incoming.likes.isNotEmpty()) {
                val liked = local.firstOrNull { it.mode == LIKED_SONGS_MODE } ?: SavedPlaylistEntity(
                    id = nextId, title = LIKED_SONGS_TITLE, subtitle = "", mode = LIKED_SONGS_MODE,
                    tracksJson = "[]", createdAtMillis = System.currentTimeMillis(), isPinned = true,
                )
                val merged = mergeTracks(liked, incoming.likes)
                if (merged != liked.tracksJson) dao.upsert(liked.copy(tracksJson = merged))
            }
            val history = db.listeningHistoryDao()
            if (incoming.history.isNotEmpty()) {
                val seen = history.getTimelineEvents().mapTo(HashSet()) { it.trackKey to (it.listenedAtMillis / 1_000) }
                val fresh = incoming.history.filter {
                    it.playedAtMillis > 0 && it.title.isNotBlank() && seen.add(it.key())
                }.map { scrobbleListen("local", "", it.title, it.artist, it.album, it.playedAtMillis, it.durationMs) }
                if (fresh.isNotEmpty()) history.insert(fresh)
            }
        }
        repository.notifyCompanionLibraryChanged()
    }

    private fun storedTracks(row: SavedPlaylistEntity): List<StoredTrack> =
        (json.parseToJsonElement(row.tracksJson) as JsonArray).mapNotNull { element ->
            runCatching { json.decodeFromJsonElement<StoredTrack>(element) }.getOrNull()
        }

    private fun toWire(track: StoredTrack): CompanionLibraryTrack? {
        val id = track.toGenerated().youtubeVideoIdOrNull()?.takeIf(portableId::matches) ?: return null
        val name = track.name?.takeIf(String::isNotBlank) ?: return null
        return CompanionLibraryTrack(id, name, track.artist.orEmpty(), track.album.orEmpty(), (track.durationMs ?: 0L).coerceAtLeast(0L) / 1_000)
    }

    private fun mergeTracks(row: SavedPlaylistEntity, incoming: List<CompanionLibraryTrack>): String {
        val current = json.parseToJsonElement(row.tracksJson) as JsonArray
        val seen = storedTracks(row).mapNotNullTo(HashSet()) { toWire(it)?.videoId }
        val additions = incoming.filter {
            portableId.matches(it.videoId) && it.name.isNotBlank() && seen.add(it.videoId)
        }.map {
            json.encodeToJsonElement(StoredTrack(
                name = it.name, artist = it.artist, album = it.album,
                url = "https://music.youtube.com/watch?v=${it.videoId}",
                image = "https://i.ytimg.com/vi/${it.videoId}/hqdefault.jpg",
                durationMs = it.durationSeconds.coerceIn(0, Long.MAX_VALUE / 1_000) * 1_000,
            ))
        }
        return if (additions.isEmpty()) row.tracksJson else JsonArray(current + additions).toString()
    }

}

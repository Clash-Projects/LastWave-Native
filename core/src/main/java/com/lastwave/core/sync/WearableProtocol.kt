@file:OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)

package com.lastwave.core.sync

import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Shared Wearable Data Layer contract between LastWave Phone (:app) and Watch (:wear).
 */
object WearableProtocol {
    // Message paths
    const val PATH_COMMAND = "/lastwave/cmd"
    const val PATH_STATE_REQUEST = "/lastwave/req/state"
    const val PATH_PLAYBACK_MESSAGE = "/lastwave/msg/playback"
    const val PATH_QUEUE_MESSAGE = "/lastwave/msg/queue"
    const val PATH_PLAYLISTS_REQUEST = "/lastwave/req/playlists"
    const val PATH_PLAYLISTS_RESPONSE = "/lastwave/resp/playlists"
    const val PATH_PLAYLIST_TRACKS_REQUEST = "/lastwave/req/playlist_tracks"
    const val PATH_PLAYLIST_TRACKS_RESPONSE = "/lastwave/resp/playlist_tracks"
    const val PATH_LYRICS_REQUEST = "/lastwave/req/lyrics"
    const val PATH_LYRICS_RESPONSE = "/lastwave/resp/lyrics"
    const val PATH_LIKE_REQUEST = "/lastwave/req/like"
    const val PATH_LIKE_RESPONSE = "/lastwave/resp/like"
    const val PATH_VISIBILITY = "/lastwave/sys/visibility"
    const val PATH_PING = "/lastwave/sys/ping"
    const val PATH_PING_ACK = "/lastwave/sys/ping_ack"

    // DataClient Item paths
    const val PATH_PLAYBACK_STATE = "/lastwave/data/playback_state"
    const val PATH_SYNCED_PLAYLISTS = "/lastwave/data/synced_playlists"
    const val PATH_QUEUE_STATE = "/lastwave/data/queue_state"
    const val PATH_PLAYLIST_SNAPSHOT_PREFIX = "/lastwave/data/playlist_tracks/"

    // Capabilities
    const val CAPABILITY_PHONE_APP = "lastwave_phone_app"
    const val CAPABILITY_WEAR_APP = "lastwave_wear_app"
}

@Serializable
data class PlaybackCommand(
    val action: Action,
    val positionMs: Long? = null,
    val volumeDelta: Float? = null,
    val songId: String? = null,
    val title: String? = null,
    val artist: String? = null,
    val playlistId: String? = null,
    val trackIndex: Int? = null,
    @EncodeDefault
    val timestamp: Long = System.currentTimeMillis(),
) {
    enum class Action {
        PLAY,
        PAUSE,
        TOGGLE_PLAY_PAUSE,
        SKIP_NEXT,
        SKIP_PREVIOUS,
        SEEK,
        TOGGLE_LIKE,
        ADJUST_VOLUME,
        PLAY_TRACK,
        PLAY_PLAYLIST,
        PLAY_QUEUE_INDEX,
        TOGGLE_SHUFFLE,
        CYCLE_REPEAT,
        /** The watch stops and the phone goes on with the same song at the same place. */
        CONTINUE_ON_PHONE,
    }
}

@Serializable
data class WearPlaybackState(
    val songId: String? = null,
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    val artworkUrl: String? = null,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val playbackSpeed: Float = 1f,
    val isLiked: Boolean = false,
    val shuffleEnabled: Boolean = false,
    val repeatMode: Int = 0,
    val volumeFraction: Float = 0.7f,
    val queueIndex: Int = -1,
    val queueSize: Int = 0,
    val updatedAtEpochMs: Long = 0L,
) {
    fun extrapolatedPositionMs(nowEpochMs: Long = System.currentTimeMillis()): Long {
        if (!isPlaying || isBuffering || updatedAtEpochMs <= 0L) return positionMs.coerceAtLeast(0L)
        val elapsed = (nowEpochMs - updatedAtEpochMs).coerceAtLeast(0L)
        val advanced = positionMs + (elapsed * playbackSpeed).toLong()
        return if (durationMs > 0L) advanced.coerceIn(0L, durationMs) else advanced.coerceAtLeast(0L)
    }
}

@Serializable
data class WearTrackItem(
    val id: String,
    val title: String,
    val artist: String,
    val album: String = "",
    val artworkUrl: String? = null,
    val durationMs: Long = 0L,
    /** Set by the watch: where the full-size cover is once [artworkUrl] points at the small copy it received. */
    val remoteArtworkUrl: String? = null,
)

@Serializable
data class WearPlaylistItem(
    val id: String,
    val title: String,
    val subtitle: String = "",
    val artworkUrl: String? = null,
    val trackCount: Int = 0,
    val contentVersion: Int = 0,
    val isRadio: Boolean = false,
    val source: String = "LastWave",
    val remotePlaylistId: String? = null,
)

@Serializable
data class WearPlaylistsPayload(
    val playlists: List<WearPlaylistItem> = emptyList(),
    @EncodeDefault
    val timestamp: Long = System.currentTimeMillis(),
)

@Serializable
data class WearPlaylistTracksRequest(
    val playlistId: String,
    val offset: Int = 0,
)

@Serializable
data class WearPlaylistTracksResponse(
    val playlistId: String,
    val playlistTitle: String,
    val offset: Int = 0,
    val totalCount: Int = 0,
    val tracks: List<WearTrackItem> = emptyList(),
    @EncodeDefault
    val timestamp: Long = System.currentTimeMillis(),
)

@Serializable
data class WearQueuePayload(
    val startIndex: Int = 0,
    val currentIndex: Int = -1,
    val tracks: List<WearTrackItem> = emptyList(),
    val sourceLabel: String = "",
    @EncodeDefault
    val timestamp: Long = System.currentTimeMillis(),
)

@Serializable
data class WearLyricLine(
    val timeMs: Long,
    val text: String,
)

@Serializable
data class WearLyricsRequest(
    val songId: String,
    val title: String,
    val artist: String,
    val album: String? = null,
    val durationSec: Int? = null,
    val positionMs: Long = 0L,
)

@Serializable
data class WearLyricsPayload(
    val songId: String,
    val isSynced: Boolean = false,
    val startIndex: Int = 0,
    val totalLines: Int = 0,
    val lines: List<WearLyricLine> = emptyList(),
    val plainLyrics: String? = null,
    val isInstrumental: Boolean = false,
    val source: String? = null,
)

/** Asks whether a song is liked, for songs the phone is not playing itself. [toggle] changes it first. */
@Serializable
data class WearLikeRequest(val songId: String, val title: String, val artist: String, val toggle: Boolean = false)

@Serializable
data class WearLikeState(val songId: String, val isLiked: Boolean)

@Serializable
data class WearVisibility(val isVisible: Boolean)

/** Keep one bounded neighbourhood; the watch asks again as playback leaves it. */
fun WearLyricsPayload.windowAt(positionMs: Long, before: Int = 4, after: Int = 8): WearLyricsPayload {
    if (!isSynced || lines.isEmpty()) return copy(lines = emptyList(), startIndex = 0, totalLines = 0,
        plainLyrics = (plainLyrics ?: lines.joinToString("\n") { it.text }).take(16_000))
    val current = lines.indexOfLast { it.timeMs <= positionMs }.coerceAtLeast(0)
    val first = (current - before).coerceAtLeast(0)
    val end = (current + after + 1).coerceAtMost(lines.size)
    return copy(startIndex = first, totalLines = lines.size, lines = lines.subList(first, end), plainLyrics = null)
}

fun queueWindowStart(size: Int, currentIndex: Int, limit: Int = 40): Int =
    (currentIndex - limit / 2).coerceAtLeast(0).coerceAtMost((size - limit).coerceAtLeast(0))

fun selectWatchPlaylists(available: List<WearPlaylistItem>, selectedIds: Set<String>): List<WearPlaylistItem> =
    available.filter { it.id in selectedIds }

/** URLs are optional when compact artwork Assets accompany the DataItem. */
fun WearPlaylistsPayload.forWearTransport(): WearPlaylistsPayload {
    val bounded = copy(playlists = playlists.map { it.copy(title = it.title.take(120), subtitle = it.subtitle.take(80)) })
    if (Json.encodeToString(bounded).toByteArray(Charsets.UTF_8).size <= 90_000) return bounded
    return bounded.copy(playlists = bounded.playlists.map {
        it.copy(title = it.title.take(80), subtitle = it.subtitle.take(40), artworkUrl = it.artworkUrl?.let { _ -> "wear-art:${it.id}" },
            remotePlaylistId = null, source = "LastWave")
    })
}

fun WearQueuePayload.forWearTransport(): WearQueuePayload {
    val bounded = copy(sourceLabel = sourceLabel.take(160), tracks = tracks.map {
        it.copy(title = it.title.take(80), artist = it.artist.take(80), album = it.album.take(40))
    })
    if (Json.encodeToString(bounded).toByteArray(Charsets.UTF_8).size <= 90_000) return bounded
    return bounded.copy(tracks = bounded.tracks.map { it.copy(artworkUrl = null) })
}

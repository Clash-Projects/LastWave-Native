package com.lastwave.core.sync

import kotlinx.serialization.Serializable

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
    const val PATH_STREAM_RESOLVE_REQUEST = "/lastwave/req/resolve_stream"
    const val PATH_STREAM_RESOLVE_RESPONSE = "/lastwave/resp/resolve_stream"
    const val PATH_CACHE_SETTINGS = "/lastwave/settings/cache"
    const val PATH_PING = "/lastwave/sys/ping"
    const val PATH_PING_ACK = "/lastwave/sys/ping_ack"

    // DataClient Item paths
    const val PATH_PLAYBACK_STATE = "/lastwave/data/playback_state"
    const val PATH_SYNCED_PLAYLISTS = "/lastwave/data/synced_playlists"
    const val PATH_QUEUE_STATE = "/lastwave/data/queue_state"
    const val PATH_YT_AUTH = "/lastwave/data/yt_auth"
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
    val volumeFraction: Float? = null,
    val songId: String? = null,
    val title: String? = null,
    val artist: String? = null,
    val playlistId: String? = null,
    val trackIndex: Int? = null,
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
        SET_VOLUME,
        PLAY_TRACK,
        PLAY_PLAYLIST,
        PLAY_QUEUE_INDEX,
        PLAY_RADIO,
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
    val qualityBadge: String = "",
    val isLossless: Boolean = false,
    val isLiked: Boolean = false,
    val volumeFraction: Float = 0.7f,
    val queueIndex: Int = -1,
    val queueSize: Int = 0,
    val updatedAtEpochMs: Long = 0L,
) {
    fun extrapolatedPositionMs(nowEpochMs: Long = System.currentTimeMillis()): Long {
        if (!isPlaying || updatedAtEpochMs <= 0L) return positionMs.coerceAtLeast(0L)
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
    val isLossless: Boolean = false,
    val qualityBadge: String = "",
)

@Serializable
data class WearPlaylistItem(
    val id: String,
    val title: String,
    val subtitle: String = "",
    val artworkUrl: String? = null,
    val trackCount: Int = 0,
    val isRadio: Boolean = false,
    val source: String = "LastWave",
    val remotePlaylistId: String? = null,
)

@Serializable
data class WearPlaylistsPayload(
    val playlists: List<WearPlaylistItem> = emptyList(),
    val timestamp: Long = System.currentTimeMillis(),
)

@Serializable
data class WearPlaylistTracksRequest(
    val playlistId: String,
)

@Serializable
data class WearPlaylistTracksResponse(
    val playlistId: String,
    val playlistTitle: String,
    val tracks: List<WearTrackItem> = emptyList(),
    val timestamp: Long = System.currentTimeMillis(),
)

@Serializable
data class WearQueuePayload(
    val currentIndex: Int = -1,
    val tracks: List<WearTrackItem> = emptyList(),
    val sourceLabel: String = "",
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
)

@Serializable
data class WearLyricsPayload(
    val songId: String,
    val isSynced: Boolean = false,
    val lines: List<WearLyricLine> = emptyList(),
    val plainLyrics: String? = null,
    val isInstrumental: Boolean = false,
    val source: String? = null,
)

@Serializable
data class WearStreamResolveRequest(
    val requestId: String,
    val songId: String,
    val title: String = "",
    val artist: String = "",
)

@Serializable
data class WearStreamResolveResponse(
    val requestId: String,
    val songId: String,
    val streamUrl: String? = null,
    val mimeType: String? = null,
    val requestHeaders: Map<String, String> = emptyMap(),
    val bitrateKbps: Int? = null,
    val audioCodec: String? = null,
    val isLossless: Boolean = false,
    val error: String? = null,
)

@Serializable
data class WearCachePreferences(
    val maxCacheSizeBytes: Long = DEFAULT_CACHE_CAP_BYTES,
) {
    companion object {
        const val CAP_250_MB = 250_000_000L
        const val CAP_500_MB = 500_000_000L
        const val CAP_1_GB = 1_000_000_000L
        const val CAP_2_GB = 2_000_000_000L
        const val DEFAULT_CACHE_CAP_BYTES = CAP_500_MB
    }
}

@Serializable
data class WearStorageStats(
    val usedCacheBytes: Long = 0L,
    val maxCacheBytes: Long = WearCachePreferences.DEFAULT_CACHE_CAP_BYTES,
    val availableDiskBytes: Long = 0L,
    val isCriticallyLowSpace: Boolean = false,
)

@Serializable
data class WearYtAuthPayload(
    val cookies: Map<String, String> = emptyMap(),
    val accountName: String = "",
    val pageId: String = "",
    val authUserIndex: Int? = null,
    val onBehalfOfUser: String? = null,
    val updatedAtEpochMs: Long = System.currentTimeMillis(),
) {
    val isConnected: Boolean
        get() = cookies.isNotEmpty() && accountName.isNotBlank()
}

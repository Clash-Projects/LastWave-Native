package com.lastwave.wear.data

import android.content.ComponentName
import android.content.Context
import androidx.wear.tiles.TileService
import androidx.wear.watchface.complications.datasource.ComplicationDataSourceUpdateRequester
import com.lastwave.core.sync.WearLyricsPayload
import com.lastwave.core.sync.WearPlaybackState
import com.lastwave.core.sync.WearPlaylistItem
import com.lastwave.core.sync.WearPlaylistTracksResponse
import com.lastwave.core.sync.WearQueuePayload
import com.lastwave.core.sync.WearTrackItem
import com.lastwave.wear.complication.NowPlayingComplicationService
import com.lastwave.wear.tile.NowPlayingTileService
import com.lastwave.wear.sync.WearPayloadReceiver
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.concurrent.ConcurrentHashMap

class WearRepository(private val context: Context) : WearPayloadReceiver {
    private val artworkUris = ConcurrentHashMap<String, String>()
    private val json = Json { ignoreUnknownKeys = true }
    private val snapshotPrefs = context.getSharedPreferences("wear_playback_snapshot", Context.MODE_PRIVATE)
    private val _activePlaybackState = MutableStateFlow(loadPersistedSnapshot())
    val activePlaybackState = _activePlaybackState.asStateFlow()
    private val _activeQueue = MutableStateFlow(WearQueuePayload(timestamp = 0L))
    val activeQueue = _activeQueue.asStateFlow()
    private val _syncedPlaylists = MutableStateFlow<List<WearPlaylistItem>>(emptyList())
    val syncedPlaylists = _syncedPlaylists.asStateFlow()
    private val _playlistTracks = MutableStateFlow<Map<String, List<WearTrackItem>>>(emptyMap())
    val playlistTracks = _playlistTracks.asStateFlow()
    private val _playlistTotalCounts = MutableStateFlow<Map<String, Int>>(emptyMap())
    val playlistTotalCounts = _playlistTotalCounts.asStateFlow()
    private val _lyricsCache = MutableStateFlow<Map<String, WearLyricsPayload>>(emptyMap())
    val lyricsCache = _lyricsCache.asStateFlow()
    private val _isPhoneConnected = MutableStateFlow(false)
    val isPhoneConnected = _isPhoneConnected.asStateFlow()

    override fun updatePhonePlaybackState(state: WearPlaybackState) {
        if (state.updatedAtEpochMs < _activePlaybackState.value.updatedAtEpochMs) return
        val previous = _activePlaybackState.value
        _activePlaybackState.value = state.copy(artworkUrl = localArtwork(state.artworkUrl))
        if (previous.songId != state.songId) _lyricsCache.value = emptyMap()
        updatePersistedSnapshot(state)
        if (previous.songId != state.songId || previous.title != state.title || previous.isPlaying != state.isPlaying) {
            requestWearSurfaceUpdates()
        }
    }

    override fun updatePhoneQueue(queue: WearQueuePayload) {
        if (queue.timestamp >= _activeQueue.value.timestamp) _activeQueue.value = queue
    }

    override fun updateSyncedPlaylists(playlists: List<WearPlaylistItem>) {
        _syncedPlaylists.value = playlists.map { it.copy(artworkUrl = localArtwork(it.artworkUrl)) }
        val selected = playlists.mapTo(mutableSetOf()) { it.id }
        _playlistTracks.update { it.filterKeys(selected::contains) }
        _playlistTotalCounts.update { it.filterKeys(selected::contains) }
    }

    override fun updatePlaylistPage(page: WearPlaylistTracksResponse) {
        _playlistTracks.update { current ->
            val merged = mergePlaylistPage(current[page.playlistId].orEmpty(), page)
                .map { it.copy(artworkUrl = localArtwork(it.artworkUrl)) }
            current + (page.playlistId to merged)
        }
        _playlistTotalCounts.update { it + (page.playlistId to page.totalCount) }
    }

    fun updatePlaylistTracks(playlistId: String, tracks: List<WearTrackItem>) {
        updatePlaylistPage(WearPlaylistTracksResponse(playlistId, "", totalCount = tracks.size, tracks = tracks))
    }

    override fun updateLyrics(payload: WearLyricsPayload) {
        if (payload.songId == _activePlaybackState.value.songId) _lyricsCache.value = mapOf(payload.songId to payload)
    }

    fun registerArtwork(source: String, local: String) {
        val old = artworkUris.put(source, local)
        fun replace(uri: String?): String? = if (uri == source || (old != null && uri == old)) local else uri
        _activePlaybackState.update { it.copy(artworkUrl = replace(it.artworkUrl)) }
        _syncedPlaylists.update { list -> list.map { it.copy(artworkUrl = replace(it.artworkUrl)) } }
        _playlistTracks.update { map -> map.mapValues { (_, list) -> list.map { it.copy(artworkUrl = replace(it.artworkUrl)) } } }
    }

    private fun localArtwork(uri: String?): String? = uri?.let { artworkUris[it] ?: it }

    fun setPhoneConnected(connected: Boolean) {
        _isPhoneConnected.value = connected
    }

    fun getLatestSnapshot(): WearPlaybackState = _activePlaybackState.value

    private fun updatePersistedSnapshot(state: WearPlaybackState) {
        snapshotPrefs.edit().putString("latest_state_json", json.encodeToString(state)).apply()
    }

    private fun loadPersistedSnapshot(): WearPlaybackState {
        val raw = snapshotPrefs.getString("latest_state_json", null) ?: return WearPlaybackState()
        return runCatching { json.decodeFromString<WearPlaybackState>(raw) }.getOrDefault(WearPlaybackState())
    }

    private fun requestWearSurfaceUpdates() {
        runCatching { TileService.getUpdater(context).requestUpdate(NowPlayingTileService::class.java) }
        runCatching {
            ComplicationDataSourceUpdateRequester.create(
                context, ComponentName(context, NowPlayingComplicationService::class.java),
            ).requestUpdateAll()
        }
    }
}

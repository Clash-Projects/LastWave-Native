package com.lastwave.wear.data

import android.content.ComponentName
import android.content.Context
import androidx.wear.tiles.TileService
import androidx.wear.watchface.complications.datasource.ComplicationDataSourceUpdateRequester
import com.lastwave.core.sync.WearLikeState
import com.lastwave.core.sync.WearLyricsPayload
import com.lastwave.core.sync.WearPlaybackState
import com.lastwave.core.sync.WearPlaylistItem
import com.lastwave.core.sync.WearPlaylistTracksResponse
import com.lastwave.core.sync.WearQueuePayload
import com.lastwave.core.sync.WearTrackItem
import com.lastwave.wear.complication.NowPlayingComplicationService
import com.lastwave.wear.sync.MAX_CACHED_ARTWORK
import com.lastwave.wear.sync.WearPayloadReceiver
import com.lastwave.wear.tile.NowPlayingTileService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private const val MAX_PERSISTED_TRACK_PLAYLISTS = 40

class WearRepository(private val context: Context) : WearPayloadReceiver {
    private val artworkUris = android.util.LruCache<String, String>(MAX_CACHED_ARTWORK)
    private val json = Json { ignoreUnknownKeys = true }
    private val snapshotPrefs = context.getSharedPreferences("wear_playback_snapshot", Context.MODE_PRIVATE)
    private val outputPrefs = context.getSharedPreferences("wear_playback_output", Context.MODE_PRIVATE)
    private val libraryPrefs = context.getSharedPreferences("wear_library_cache", Context.MODE_PRIVATE)
    private val _phonePlaybackState = MutableStateFlow(loadPersistedState("phone_state_json"))
    private val _watchPlaybackState = MutableStateFlow(loadPersistedState("watch_state_json"))
    private val _isOutputOnWatch = MutableStateFlow(outputPrefs.getBoolean("watch", false))
    private val _activePlaybackState = MutableStateFlow(selectedPlaybackState())
    val activePlaybackState = _activePlaybackState.asStateFlow()
    val isOutputOnWatch = _isOutputOnWatch.asStateFlow()

    private val _phoneQueue = MutableStateFlow(WearQueuePayload(timestamp = 0L))
    private val _watchQueue = MutableStateFlow(WearQueuePayload(timestamp = 0L))
    private val _activeQueue = MutableStateFlow(selectedQueue())
    val activeQueue = _activeQueue.asStateFlow()
    private val _syncedPlaylists = MutableStateFlow(loadPersistedPlaylists())
    val syncedPlaylists = _syncedPlaylists.asStateFlow()
    private val _playlistTracks = MutableStateFlow(loadPersistedPlaylistTracks())
    val playlistTracks = _playlistTracks.asStateFlow()
    private val _playlistTotalCounts = MutableStateFlow(loadPersistedPlaylistTotals())
    val playlistTotalCounts = _playlistTotalCounts.asStateFlow()
    private val _lyricsCache = MutableStateFlow<Map<String, WearLyricsPayload>>(emptyMap())
    val lyricsCache = _lyricsCache.asStateFlow()
    private val _likeState = MutableStateFlow<WearLikeState?>(null)
    val likeState = _likeState.asStateFlow()
    private val _isPhoneConnected = MutableStateFlow(false)
    val isPhoneConnected = _isPhoneConnected.asStateFlow()
    private val _syncError = MutableStateFlow<String?>(null)
    val syncError = _syncError.asStateFlow()
    private val _isSyncingPlaylists = MutableStateFlow(false)
    val isSyncingPlaylists = _isSyncingPlaylists.asStateFlow()
    private val _loadingPlaylistIds = MutableStateFlow<Set<String>>(emptySet())
    val loadingPlaylistIds = _loadingPlaylistIds.asStateFlow()
    private val _playbackError = MutableStateFlow<String?>(null)
    val playbackError = _playbackError.asStateFlow()

    @Synchronized
    override fun updatePhonePlaybackState(state: WearPlaybackState) {
        if (state.updatedAtEpochMs < _phonePlaybackState.value.updatedAtEpochMs) return
        val mapped = state.copy(artworkUrl = localArtwork(state.artworkUrl))
        val previousActive = _activePlaybackState.value
        _phonePlaybackState.value = mapped
        updatePersistedSnapshot("phone_state_json", state)
        if (!_isOutputOnWatch.value) _activePlaybackState.value = mapped
        if (previousActive.songId != _activePlaybackState.value.songId) _lyricsCache.value = emptyMap()
        notifyIfActiveStateChanged(previousActive)
    }

    @Synchronized
    fun updateWatchPlaybackState(state: WearPlaybackState) {
        val mapped = state.copy(artworkUrl = localArtwork(state.artworkUrl))
        val previousActive = _activePlaybackState.value
        _watchPlaybackState.value = mapped
        updatePersistedSnapshot("watch_state_json", state)
        if (_isOutputOnWatch.value) _activePlaybackState.value = mapped
        if (previousActive.songId != _activePlaybackState.value.songId) _lyricsCache.value = emptyMap()
        notifyIfActiveStateChanged(previousActive)
    }

    @Synchronized
    fun setOutputOnWatch(watch: Boolean) {
        if (_isOutputOnWatch.value == watch) return
        val previousActive = _activePlaybackState.value
        _isOutputOnWatch.value = watch
        outputPrefs.edit().putBoolean("watch", watch).apply()
        _activePlaybackState.value = selectedPlaybackState()
        _activeQueue.value = selectedQueue()
        if (previousActive.songId != _activePlaybackState.value.songId) _lyricsCache.value = emptyMap()
        notifyIfActiveStateChanged(previousActive)
    }

    @Synchronized
    override fun updatePhoneQueue(queue: WearQueuePayload) {
        if (queue.timestamp < _phoneQueue.value.timestamp) return
        _phoneQueue.value = queue
        if (!_isOutputOnWatch.value) _activeQueue.value = queue
    }

    @Synchronized
    fun updateWatchQueue(queue: WearQueuePayload) {
        _watchQueue.value = queue
        if (_isOutputOnWatch.value) _activeQueue.value = queue
    }

    @Synchronized
    override fun updateSyncedPlaylists(playlists: List<WearPlaylistItem>) {
        val selected = playlists.take(100)
        val unchanged = unchangedPlaylistIds(_syncedPlaylists.value, selected)
        val mapped = selected.map { it.copy(artworkUrl = localArtwork(it.artworkUrl)) }
        _syncedPlaylists.value = mapped
        _playlistTracks.update { it.filterKeys(unchanged::contains) }
        _playlistTotalCounts.update { it.filterKeys(unchanged::contains) }
        _isSyncingPlaylists.value = false
        _syncError.value = null
        persistLibraryCache()
    }

    @Synchronized
    override fun updatePlaylistPage(page: WearPlaylistTracksResponse) {
        _playlistTracks.update { current ->
            val merged = mergePlaylistPage(current[page.playlistId].orEmpty(), page)
                .map { it.copy(artworkUrl = localArtwork(it.artworkUrl), remoteArtworkUrl = it.remoteArtworkUrl ?: it.artworkUrl) }
            current + (page.playlistId to merged)
        }
        _playlistTotalCounts.update { it + (page.playlistId to page.totalCount) }
        _loadingPlaylistIds.update { it - page.playlistId }
        _syncError.value = null
        persistLibraryCache()
    }

    fun updatePlaylistTracks(playlistId: String, tracks: List<WearTrackItem>) {
        updatePlaylistPage(WearPlaylistTracksResponse(playlistId, "", totalCount = tracks.size, tracks = tracks))
    }

    override fun updateLyrics(payload: WearLyricsPayload) {
        if (payload.songId == _activePlaybackState.value.songId) _lyricsCache.value = mapOf(payload.songId to payload)
    }

    override fun updateLike(state: WearLikeState) { _likeState.value = state }

    fun setWatchVolume(fraction: Float) = updateWatchPlaybackState(_watchPlaybackState.value.copy(volumeFraction = fraction))

    @Synchronized
    fun registerArtwork(source: String, local: String) {
        val old = artworkUris.put(source, local)
        fun replace(uri: String?): String? = if (uri == source || (old != null && uri == old)) local else uri
        _phonePlaybackState.update { it.copy(artworkUrl = replace(it.artworkUrl)) }
        _watchPlaybackState.update { it.copy(artworkUrl = replace(it.artworkUrl)) }
        _activePlaybackState.update { it.copy(artworkUrl = replace(it.artworkUrl)) }
        _syncedPlaylists.update { list -> list.map { it.copy(artworkUrl = replace(it.artworkUrl)) } }
        _playlistTracks.update { map -> map.mapValues { (_, list) -> list.map { it.copy(artworkUrl = replace(it.artworkUrl)) } } }
    }

    @Synchronized
    internal fun referencedArtworkUris(): Set<String> = buildSet {
        _activePlaybackState.value.artworkUrl?.let(::add)
        _syncedPlaylists.value.mapNotNullTo(this) { it.artworkUrl }
    }

    @Synchronized
    internal fun releaseArtwork(local: String): Boolean {
        if (local in referencedArtworkUris()) return false
        val sources = artworkUris.snapshot().filterValues { it == local }.keys
        sources.forEach { artworkUris.remove(it) }
        _playlistTracks.update { map -> map.mapValues { (_, list) -> list.map {
            if (it.artworkUrl == local) it.copy(artworkUrl = sources.firstOrNull()) else it
        } } }
        return true
    }

    private fun localArtwork(uri: String?): String? = uri?.let { artworkUris.get(it) ?: it }

    fun setPhoneConnected(connected: Boolean) {
        _isPhoneConnected.value = connected
        if (!connected) {
            _isSyncingPlaylists.value = false
            _loadingPlaylistIds.value = emptySet()
        }
    }

    fun setSyncError(message: String?) {
        _syncError.value = message
    }

    fun setSyncingPlaylists(syncing: Boolean) {
        _isSyncingPlaylists.value = syncing
        if (syncing) _syncError.value = null
    }

    fun setPlaylistLoading(playlistId: String, loading: Boolean) {
        _loadingPlaylistIds.update { if (loading) it + playlistId else it - playlistId }
        if (loading) _syncError.value = null
    }

    fun setPlaybackError(message: String?) {
        _playbackError.value = message
    }

    fun getLatestSnapshot(): WearPlaybackState = _activePlaybackState.value

    private fun selectedPlaybackState(): WearPlaybackState =
        if (_isOutputOnWatch.value) _watchPlaybackState.value else _phonePlaybackState.value

    private fun selectedQueue(): WearQueuePayload =
        if (_isOutputOnWatch.value) _watchQueue.value else _phoneQueue.value

    private fun notifyIfActiveStateChanged(previous: WearPlaybackState) {
        val active = _activePlaybackState.value
        if (previous.songId != active.songId || previous.title != active.title || previous.isPlaying != active.isPlaying) {
            requestWearSurfaceUpdates()
        }
    }

    private fun updatePersistedSnapshot(key: String, state: WearPlaybackState) {
        snapshotPrefs.edit().putString(key, json.encodeToString(state)).apply()
    }

    private fun loadPersistedState(key: String): WearPlaybackState {
        val raw = snapshotPrefs.getString(key, null)
            ?: (if (key == "phone_state_json") snapshotPrefs.getString("latest_state_json", null) else null)
            ?: return WearPlaybackState()
        return runCatching { json.decodeFromString<WearPlaybackState>(raw) }.getOrDefault(WearPlaybackState())
    }

    private fun persistLibraryCache() {
        val playlistsJson = runCatching { json.encodeToString(_syncedPlaylists.value) }.getOrNull()
        val tracksToPersist = _playlistTracks.value.entries.take(MAX_PERSISTED_TRACK_PLAYLISTS)
            .associate { it.key to it.value }
        val tracksJson = runCatching { json.encodeToString(tracksToPersist) }.getOrNull()
        val totalsJson = runCatching { json.encodeToString(_playlistTotalCounts.value) }.getOrNull()
        libraryPrefs.edit().apply {
            if (playlistsJson != null) putString("playlists_json", playlistsJson)
            if (tracksJson != null) putString("tracks_json", tracksJson)
            if (totalsJson != null) putString("totals_json", totalsJson)
        }.apply()
    }

    private fun loadPersistedPlaylists(): List<WearPlaylistItem> {
        val raw = libraryPrefs.getString("playlists_json", null) ?: return emptyList()
        return runCatching { json.decodeFromString<List<WearPlaylistItem>>(raw) }.getOrDefault(emptyList())
    }

    private fun loadPersistedPlaylistTracks(): Map<String, List<WearTrackItem>> {
        val raw = libraryPrefs.getString("tracks_json", null) ?: return emptyMap()
        return runCatching { json.decodeFromString<Map<String, List<WearTrackItem>>>(raw) }.getOrDefault(emptyMap())
    }

    private fun loadPersistedPlaylistTotals(): Map<String, Int> {
        val raw = libraryPrefs.getString("totals_json", null) ?: return emptyMap()
        return runCatching { json.decodeFromString<Map<String, Int>>(raw) }.getOrDefault(emptyMap())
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
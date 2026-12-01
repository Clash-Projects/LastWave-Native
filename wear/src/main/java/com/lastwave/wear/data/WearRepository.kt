package com.lastwave.wear.data

import android.content.ComponentName
import android.content.Context
import androidx.wear.tiles.TileService
import androidx.wear.watchface.complications.datasource.ComplicationDataSourceUpdateRequester
import com.lastwave.core.sync.WearLyricsPayload
import com.lastwave.core.sync.WearPlaybackState
import com.lastwave.core.sync.WearPlaylistItem
import com.lastwave.core.sync.WearQueuePayload
import com.lastwave.core.sync.WearTrackItem
import com.lastwave.core.sync.WearYtAuthPayload
import com.lastwave.wear.complication.NowPlayingComplicationService
import com.lastwave.wear.tile.NowPlayingTileService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private const val SNAPSHOT_PREFS = "wear_playback_snapshot"
private const val KEY_LATEST_STATE = "latest_state_json"

class WearRepository(
    private val context: Context,
    private val preferences: WearPreferences,
    private val libraryStore: WatchLibraryStore = WatchLibraryStore(context),
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val json = Json { ignoreUnknownKeys = true }
    private val snapshotPrefs = context.getSharedPreferences(SNAPSHOT_PREFS, Context.MODE_PRIVATE)

    private val _phonePlaybackState = MutableStateFlow(loadPersistedSnapshot())
    val phonePlaybackState: StateFlow<WearPlaybackState> = _phonePlaybackState.asStateFlow()

    private val _watchPlaybackState = MutableStateFlow(WearPlaybackState())
    val watchPlaybackState: StateFlow<WearPlaybackState> = _watchPlaybackState.asStateFlow()

    private val _outputMode = MutableStateFlow(OutputMode.PHONE)
    val outputMode: StateFlow<OutputMode> = _outputMode.asStateFlow()

    val activePlaybackState: StateFlow<WearPlaybackState> = combine(
        _outputMode,
        _phonePlaybackState,
        _watchPlaybackState,
    ) { mode, phone, watch ->
        if (mode == OutputMode.WATCH) watch else phone
    }.stateIn(scope, SharingStarted.Eagerly, _phonePlaybackState.value)

    private val _phoneQueue = MutableStateFlow(WearQueuePayload())
    val phoneQueue: StateFlow<WearQueuePayload> = _phoneQueue.asStateFlow()

    private val _watchQueue = MutableStateFlow(WearQueuePayload())
    val watchQueue: StateFlow<WearQueuePayload> = _watchQueue.asStateFlow()

    val activeQueue: StateFlow<WearQueuePayload> = combine(
        _outputMode,
        _phoneQueue,
        _watchQueue,
    ) { mode, phoneQ, watchQ ->
        if (mode == OutputMode.WATCH) watchQ else phoneQ
    }.stateIn(scope, SharingStarted.Eagerly, WearQueuePayload())

    private val _syncedPlaylists = MutableStateFlow(libraryStore.loadPlaylists())
    val syncedPlaylists: StateFlow<List<WearPlaylistItem>> = _syncedPlaylists.asStateFlow()

    private val _playlistTracks = MutableStateFlow(libraryStore.loadAllPlaylistTracks())
    val playlistTracks: StateFlow<Map<String, List<WearTrackItem>>> = _playlistTracks.asStateFlow()

    private val _lyricsCache = MutableStateFlow<Map<String, WearLyricsPayload>>(emptyMap())
    val lyricsCache: StateFlow<Map<String, WearLyricsPayload>> = _lyricsCache.asStateFlow()

    private val _isPhoneConnected = MutableStateFlow(false)
    val isPhoneConnected: StateFlow<Boolean> = _isPhoneConnected.asStateFlow()

    private val _albumArtBackground = MutableStateFlow(true)
    val albumArtBackground: StateFlow<Boolean> = _albumArtBackground.asStateFlow()

    private val _ytAuth = MutableStateFlow<WearYtAuthPayload?>(null)
    val ytAuth: StateFlow<WearYtAuthPayload?> = _ytAuth.asStateFlow()

    private val _recentSearches = MutableStateFlow(libraryStore.loadRecentSearches())
    val recentSearches: StateFlow<List<String>> = _recentSearches.asStateFlow()

    private val _likedSongIds = MutableStateFlow(
        _playlistTracks.value["liked_songs"]?.map { it.id }?.toSet().orEmpty()
    )
    val likedSongIds: StateFlow<Set<String>> = _likedSongIds.asStateFlow()

    @Volatile
    private var lastSurfaceKey: SurfaceKey? = null

    private data class SurfaceKey(
        val songId: String?,
        val title: String,
        val artist: String,
        val isPlaying: Boolean,
    )

    init {
        scope.launch {
            preferences.outputModeFlow.collect { mode ->
                _outputMode.value = mode
                onActiveStateUpdated(if (mode == OutputMode.WATCH) _watchPlaybackState.value else _phonePlaybackState.value)
            }
        }
        scope.launch {
            preferences.albumArtBackgroundFlow.collect { enabled ->
                _albumArtBackground.value = enabled
            }
        }
        scope.launch {
            preferences.ytAuthFlow.collect { auth ->
                _ytAuth.value = auth
            }
        }
    }

    fun setAlbumArtBackground(enabled: Boolean) {
        _albumArtBackground.value = enabled
        scope.launch(Dispatchers.IO) {
            preferences.setAlbumArtBackground(enabled)
        }
    }

    fun setOutputMode(mode: OutputMode) {
        _outputMode.value = mode
        scope.launch(Dispatchers.IO) {
            preferences.setOutputMode(mode)
        }
        onActiveStateUpdated(if (mode == OutputMode.WATCH) _watchPlaybackState.value else _phonePlaybackState.value)
    }

    fun toggleOutputMode() {
        val next = if (_outputMode.value == OutputMode.PHONE) OutputMode.WATCH else OutputMode.PHONE
        setOutputMode(next)
    }

    fun updatePhonePlaybackState(state: WearPlaybackState) {
        _phonePlaybackState.value = state
        if (_outputMode.value == OutputMode.PHONE) {
            onActiveStateUpdated(state)
        }
    }

    fun updateWatchPlaybackState(state: WearPlaybackState) {
        _watchPlaybackState.value = state
        if (_outputMode.value == OutputMode.WATCH) {
            onActiveStateUpdated(state)
        }
    }

    fun updatePhoneQueue(queue: WearQueuePayload) {
        _phoneQueue.value = queue
    }

    fun updateWatchQueue(queue: WearQueuePayload) {
        _watchQueue.value = queue
    }

    fun updateSyncedPlaylists(playlists: List<WearPlaylistItem>) {
        _syncedPlaylists.value = playlists
        scope.launch(Dispatchers.IO) {
            libraryStore.savePlaylists(playlists)
        }
    }

    fun updatePlaylistTracks(playlistId: String, tracks: List<WearTrackItem>) {
        _playlistTracks.value = _playlistTracks.value + (playlistId to tracks)
        if (playlistId == "liked_songs") {
            _likedSongIds.value = _likedSongIds.value + tracks.map { it.id }
        }
        scope.launch(Dispatchers.IO) {
            libraryStore.savePlaylistTracks(playlistId, tracks)
        }
    }

    fun updateYtAuth(payload: WearYtAuthPayload?) {
        val valid = payload?.takeIf { it.isConnected }
        _ytAuth.value = valid
        scope.launch(Dispatchers.IO) {
            preferences.setYtAuth(valid)
        }
    }

    fun addRecentSearch(query: String) {
        scope.launch(Dispatchers.IO) {
            _recentSearches.value = libraryStore.addRecentSearch(query)
        }
    }

    fun clearRecentSearches() {
        _recentSearches.value = emptyList()
        scope.launch(Dispatchers.IO) {
            libraryStore.clearRecentSearches()
        }
    }

    fun isSongLiked(songId: String?): Boolean {
        if (songId.isNullOrBlank()) return false
        return songId in _likedSongIds.value
    }

    fun setSongLiked(songId: String, liked: Boolean) {
        if (songId.isBlank()) return
        _likedSongIds.value = if (liked) _likedSongIds.value + songId else _likedSongIds.value - songId
        val curWatch = _watchPlaybackState.value
        if (curWatch.songId == songId) {
            _watchPlaybackState.value = curWatch.copy(isLiked = liked)
        }
    }

    fun updateLyrics(payload: WearLyricsPayload) {
        _lyricsCache.value = _lyricsCache.value + (payload.songId to payload)
    }

    fun setPhoneConnected(connected: Boolean) {
        _isPhoneConnected.value = connected
    }

    fun getLatestSnapshot(): WearPlaybackState =
        if (_outputMode.value == OutputMode.WATCH && _watchPlaybackState.value.title.isNotBlank()) {
            _watchPlaybackState.value
        } else if (_phonePlaybackState.value.title.isNotBlank()) {
            _phonePlaybackState.value
        } else {
            loadPersistedSnapshot()
        }

    fun updatePersistedSnapshot(state: WearPlaybackState) {
        runCatching {
            snapshotPrefs.edit().putString(KEY_LATEST_STATE, json.encodeToString(state)).apply()
        }
    }

    private fun loadPersistedSnapshot(): WearPlaybackState {
        val raw = snapshotPrefs.getString(KEY_LATEST_STATE, null) ?: return WearPlaybackState()
        return runCatching { json.decodeFromString<WearPlaybackState>(raw) }.getOrDefault(WearPlaybackState())
    }

    private fun onActiveStateUpdated(state: WearPlaybackState) {
        updatePersistedSnapshot(state)
        val newKey = SurfaceKey(state.songId, state.title, state.artist, state.isPlaying)
        if (newKey != lastSurfaceKey) {
            lastSurfaceKey = newKey
            requestWearSurfaceUpdates()
        }
    }

    fun requestWearSurfaceUpdates() {
        runCatching {
            TileService.getUpdater(context).requestUpdate(NowPlayingTileService::class.java)
        }
        runCatching {
            ComplicationDataSourceUpdateRequester.create(
                context,
                ComponentName(context, NowPlayingComplicationService::class.java),
            ).requestUpdateAll()
        }
    }
}

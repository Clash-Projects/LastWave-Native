package com.lastwave.app.ui.album

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lastwave.app.R
import com.lastwave.app.data.download.DownloadProgress
import com.lastwave.app.data.download.TrackDownloadManager
import com.lastwave.app.data.generate.GeneratedTrack
import com.lastwave.app.data.model.AlbumPageData
import com.lastwave.app.data.playlist.PlaylistRepository
import com.lastwave.app.data.playlist.SavedPlaylist
import com.lastwave.app.data.repository.AlbumRepository
import com.lastwave.app.playback.MusicPlayer
import com.lastwave.app.playback.PlayableTrack
import com.lastwave.app.util.ArtistHelper
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.Job
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.lastwave.app.data.local.MiscSettings
import com.lastwave.app.data.local.SettingsPreferences
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

sealed interface AlbumUiState {
    data object Loading : AlbumUiState
    data class Success(val data: AlbumPageData) : AlbumUiState
    data class Error(val message: String) : AlbumUiState
}

@Immutable
data class AlbumSaveUiState(
    val isSaving: Boolean = false,
    val savedToLibrary: Boolean = false,
    val saveError: String? = null,
)

@Immutable
data class AlbumDownloadUiState(
    val totalCount: Int = 0,
    val downloadedCount: Int = 0,
    val activeCount: Int = 0,
    val progressPercent: Int = 0,
    val allDownloaded: Boolean = false,
    val notice: String? = null,
) {
    val isDownloading: Boolean get() = activeCount > 0
}

@HiltViewModel
class AlbumViewModel @Inject constructor(
    @dagger.hilt.android.qualifiers.ApplicationContext private val appContext: android.content.Context,
    private val repository: AlbumRepository,
    private val playlistRepository: PlaylistRepository,
    private val savedLibraryCollections: com.lastwave.app.data.playlist.SavedLibraryCollections,
    private val innerTubeMusicApi: com.lastwave.app.data.music.InnerTubeMusicApi,
    private val musicPlayer: MusicPlayer,
    private val settingsPreferences: SettingsPreferences,
    private val trackDownloadManager: TrackDownloadManager,
    private val applicationScope: CoroutineScope,
) : ViewModel() {

    val settings: StateFlow<MiscSettings> = settingsPreferences.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MiscSettings())

    private val _uiState = MutableStateFlow<AlbumUiState>(AlbumUiState.Loading)
    val uiState: StateFlow<AlbumUiState> = _uiState.asStateFlow()

    private val _saveUiState = MutableStateFlow(AlbumSaveUiState())
    val saveUiState: StateFlow<AlbumSaveUiState> = _saveUiState.asStateFlow()

    private val _downloadUiState = MutableStateFlow(AlbumDownloadUiState())
    val downloadUiState: StateFlow<AlbumDownloadUiState> = _downloadUiState.asStateFlow()

    private var currentAlbumTitle: String = ""
    private var currentArtistName: String = ""
    private var currentBrowseId: String? = null
    private var loadJob: Job? = null

    /** Download keys verified as saved on disk for the album currently shown. */
    @Volatile
    private var downloadedKeys: Set<String> = emptySet()
    /** Album download keys that were actively transferring in the previous snapshot. */
    private var activeKeysSnapshot: Set<String> = emptySet()
    private var diskRefreshJob: Job? = null
    /** Album enqueue pass; lives on [applicationScope] so leaving the page does not stop it. */
    private var downloadJob: Job? = null
    /** Serializes queueing the album's missing songs against [cancelAlbumDownloads]. */
    private val downloadQueueLock = Any()

    init {
        viewModelScope.launch {
            trackDownloadManager.downloads.collect { snapshot ->
                val albumKeys = eligibleTracks().mapTo(mutableSetOf()) { downloadKey(it) }
                val activeKeys = snapshot.asSequence()
                    .filter { (key, progress) -> key in albumKeys && !progress.isFinished && progress.error == null }
                    .map { it.key }
                    .toSet()
                val activeSetChanged = activeKeys != activeKeysSnapshot
                activeKeysSnapshot = activeKeys
                recomputeDownloadState(snapshot)
                // A track started or left the transfer set (finished, failed, cancelled): re-check disk.
                if (activeSetChanged) refreshDownloadedFromDisk()
            }
        }
    }

    fun loadAlbum(albumTitle: String, artistName: String = "", browseId: String? = null) {
        if (albumTitle == currentAlbumTitle && artistName == currentArtistName && browseId == currentBrowseId && _uiState.value is AlbumUiState.Success) {
            return
        }
        currentAlbumTitle = albumTitle
        currentArtistName = artistName
        currentBrowseId = browseId
        _saveUiState.value = AlbumSaveUiState()
        _downloadUiState.value = AlbumDownloadUiState()
        downloadedKeys = emptySet()
        activeKeysSnapshot = emptySet()
        diskRefreshJob?.cancel()
        _uiState.value = AlbumUiState.Loading

        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            try {
                val data = repository.getAlbumDetails(albumTitle, artistName, browseId) { initialData ->
                    coroutineContext.ensureActive()
                    _uiState.value = AlbumUiState.Success(initialData)
                    viewModelScope.launch { refreshSavedState(initialData) }
                    refreshDownloadedFromDisk()
                }
                coroutineContext.ensureActive()
                _uiState.value = AlbumUiState.Success(data)
                // "Play" starts track 1; warm the opening tracks while the user looks.
                musicPlayer.warmLikelyPlays(data.tracks.take(WARM_CANDIDATES))
                refreshSavedState(data)
                refreshDownloadedFromDisk()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (_uiState.value !is AlbumUiState.Success) {
                    _uiState.value = AlbumUiState.Error(e.message ?: appContext.getString(R.string.alb_load_fail))
                }
            }
        }
    }

    /**
     * Queues every album track that is not already on disk or already queued,
     * through the same download queue and quality setting as "Download all songs".
     * Duplicate rows on one release map to a single download key and are queued once.
     */
    fun downloadAlbum() {
        val tracks = eligibleTracks()
        if (tracks.isEmpty()) return
        // One enqueue pass at a time, so Cancel can always stop the remaining songs.
        synchronized(downloadQueueLock) {
            downloadJob?.cancel()
            downloadJob = applicationScope.launch {
                val candidates = tracks.distinctBy { downloadKey(it) }
                var alreadyRunning = 0
                val missing = ArrayList<PlayableTrack>(candidates.size)
                for (track in candidates) {
                    ensureActive()
                    if (trackDownloadManager.isDownloading(track.title, track.artist)) {
                        alreadyRunning++
                        continue
                    }
                    if (isSavedOnDisk(track)) {
                        continue
                    }
                    ensureActive()
                    missing += track
                }
                // Queue every missing song in one non-suspending pass under the same lock
                // Cancel uses, so Cancel either stops this pass before it queues or sees
                // and cancels everything it queued. Nothing is queued half way.
                val queued = synchronized(downloadQueueLock) {
                    if (!isActive) return@launch
                    for (track in missing) {
                        trackDownloadManager.downloadTrack(
                            title = track.title,
                            artist = track.artist,
                            album = track.album,
                            artworkUrl = track.artworkUrl,
                            videoId = track.videoId,
                            durationMs = track.durationMs,
                        )
                    }
                    missing.size
                }
                val notice = when {
                    queued > 0 -> null
                    alreadyRunning > 0 -> appContext.getString(R.string.alb_download_already_running)
                    else -> appContext.getString(R.string.alb_download_all_saved)
                }
                recomputeDownloadState()
                _downloadUiState.update { it.copy(notice = notice) }
            }
        }
    }

    /** Cancels only this album's in-flight transfers, leaving other queues alone. */
    fun cancelAlbumDownloads() {
        val tracks = eligibleTracks()
        if (tracks.isEmpty()) return
        var cancelled = 0
        synchronized(downloadQueueLock) {
            // Stop a queued enqueue pass first so a slow saved-track check cannot queue
            // more songs after Cancel. A cancelled coroutine stops without writing a notice.
            downloadJob?.cancel()
            downloadJob = null
            for (track in tracks.distinctBy { downloadKey(it) }) {
                if (trackDownloadManager.isDownloading(track.title, track.artist)) {
                    trackDownloadManager.cancelDownload(track.title, track.artist)
                    cancelled++
                }
            }
        }
        val notice = if (cancelled > 0) {
            appContext.getString(R.string.alb_download_cancelled, cancelled)
        } else {
            appContext.getString(R.string.alb_download_none_active)
        }
        recomputeDownloadState()
        _downloadUiState.update { it.copy(notice = notice) }
    }

    /** Re-checks saved state when the page resumes, since songs can be deleted from Downloads. */
    fun refreshDownloadStatus() {
        if (currentAlbumData() != null) refreshDownloadedFromDisk()
    }

    private fun currentAlbumData(): AlbumPageData? = (_uiState.value as? AlbumUiState.Success)?.data

    private fun eligibleTracks(data: AlbumPageData? = currentAlbumData()): List<PlayableTrack> {
        val albumArtist = data?.artist.orEmpty()
        return data?.tracks.orEmpty()
            .filter { it.title.isNotBlank() }
            .map { track ->
                val safeArtist = track.artist.takeIf {
                    !ArtistHelper.isPlayCountOrStat(it) && it.isNotBlank()
                } ?: albumArtist
                if (track.artist != safeArtist && safeArtist.isNotBlank()) {
                    track.copy(artist = safeArtist)
                } else {
                    track
                }
            }
    }

    private fun downloadKey(track: PlayableTrack): String =
        TrackDownloadManager.makeDownloadKey(track.title, track.artist)

    private suspend fun isSavedOnDisk(track: PlayableTrack): Boolean = try {
        trackDownloadManager.isTrackDownloaded(track.title, track.artist)
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (_: Exception) {
        false
    }

    private fun recomputeDownloadState(snapshot: Map<String, DownloadProgress> = trackDownloadManager.downloads.value) {
        val tracks = eligibleTracks()
        // Duplicate rows on one release map to a single download key and count once.
        val keys = tracks.map { downloadKey(it) }.distinct()
        if (keys.isEmpty()) {
            _downloadUiState.update {
                it.copy(
                    totalCount = 0,
                    downloadedCount = 0,
                    activeCount = 0,
                    progressPercent = 0,
                    allDownloaded = false,
                )
            }
            return
        }
        val activeProgress = snapshot.filterValues { !it.isFinished && it.error == null }
        // isDownloading also reports jobs still waiting for a download slot, which
        // have no progress entry yet, so Cancel stays reachable for a queued album.
        val activeKeys = tracks.asSequence()
            .filter { track ->
                val key = downloadKey(track)
                key in activeProgress || trackDownloadManager.isDownloading(track.title, track.artist)
            }
            .map { downloadKey(it) }
            .toSet()
        val downloadedCount = keys.count { it in downloadedKeys }
        val activeCount = keys.count { it in activeKeys }
        val percent = keys.sumOf { key ->
            when {
                key in downloadedKeys -> 100
                else -> activeProgress[key]?.progressPercent?.coerceIn(0, 100) ?: 0
            }
        } / keys.size
        val allDownloaded = downloadedCount == keys.size && activeCount == 0
        _downloadUiState.update { current ->
            current.copy(
                totalCount = keys.size,
                downloadedCount = downloadedCount,
                activeCount = activeCount,
                progressPercent = percent.coerceIn(0, 100),
                allDownloaded = allDownloaded,
                notice = if ((!current.allDownloaded && allDownloaded) || (current.activeCount == 0 && activeCount > 0)) {
                    null
                } else {
                    current.notice
                },
            )
        }
    }

    /**
     * Re-checks every album track against the download store. Cancels an older
     * in-flight check so a late result for a previous album cannot land.
     */
    private fun refreshDownloadedFromDisk() {
        diskRefreshJob?.cancel()
        diskRefreshJob = viewModelScope.launch {
            val tracks = eligibleTracks().distinctBy { downloadKey(it) }
            val verified = if (tracks.isEmpty()) {
                emptySet()
            } else {
                withContext(Dispatchers.IO) {
                    tracks.mapNotNull { track ->
                        val key = downloadKey(track)
                        key.takeIf { isSavedOnDisk(track) }
                    }.toSet()
                }
            }
            downloadedKeys = verified
            recomputeDownloadState()
        }
    }

    fun playAll(startIndex: Int = 0) {
        val state = _uiState.value as? AlbumUiState.Success ?: return
        val tracks = state.data.tracks
        if (tracks.isNotEmpty()) {
            musicPlayer.playQueue(
                tracks,
                startIndex.coerceIn(0, tracks.lastIndex),
                sourceLabel = "${state.data.title} — ${state.data.artist}",
            )
        }
    }

    fun playShuffle() {
        val state = _uiState.value as? AlbumUiState.Success ?: return
        val tracks = state.data.tracks
        if (tracks.isNotEmpty()) {
            val shuffled = tracks.shuffled()
            musicPlayer.playQueue(
                shuffled,
                0,
                sourceLabel = "${state.data.title} — ${state.data.artist}",
            )
        }
    }

    /**
     * Whether [playlist] already holds this album: an exact track-identity
     * match, or any track overlap (a partial save from a progressive load).
     * Zero overlap means an unrelated user playlist that merely shares the
     * title — saving proceeds and may create a same-title sibling, exactly
     * like [PlaylistRepository.save]'s own title+mode dedupe philosophy.
     */
    private fun isAlbumCopy(playlist: SavedPlaylist, albumTracks: List<GeneratedTrack>): Boolean {
        if (albumTracks.isEmpty()) return false
        val albumKeys = albumTracks.mapTo(mutableSetOf()) { it.key }
        return playlist.tracks.any { it.key in albumKeys }
    }

    /** Reconciles the save button with the library on every load emission —
     *  a previously saved album must reopen as saved, never offer a
     *  duplicate. Yields while a save is in flight (that flow owns state). */
    private suspend fun refreshSavedState(data: AlbumPageData) {
        if (_saveUiState.value.isSaving) return
        val title = data.title.ifBlank { return }
        if (savedLibraryCollections.isAlbumSaved(title, data.artist, currentBrowseId ?: data.browseId)) {
            _saveUiState.value = AlbumSaveUiState(savedToLibrary = true)
            return
        }
        val copy = runCatching { playlistRepository.findByTitle(title) }.getOrNull()
        if (copy != null && isAlbumCopy(copy, data.tracks.map { it.toGeneratedTrack() })) {
            _saveUiState.value = AlbumSaveUiState(savedToLibrary = true)
        }
    }

    /** Toggles saving the album in Library (local store + YouTube Music when signed in). */
    fun saveToLibrary() {
        val data = (_uiState.value as? AlbumUiState.Success)?.data ?: return
        if (data.tracks.isEmpty() || _saveUiState.value.isSaving) return
        val browseId = currentBrowseId ?: data.browseId
        val currentlySaved = _saveUiState.value.savedToLibrary ||
            savedLibraryCollections.isAlbumSaved(data.title, data.artist, browseId)
        val wantSaved = !currentlySaved
        _saveUiState.value = AlbumSaveUiState(isSaving = true, savedToLibrary = currentlySaved)
        viewModelScope.launch {
            try {
                val id = com.lastwave.app.data.playlist.SavedLibraryCollections.albumKey(data.title, data.artist, browseId)
                val playlistId = data.playlistId
                    ?: browseId.takeIf { it.isNotBlank() }?.let { runCatching { innerTubeMusicApi.fetchAlbumPlaylistId(it) }.getOrNull() }
                val ytSynced = if (!playlistId.isNullOrBlank()) {
                    runCatching { innerTubeMusicApi.setAlbumSaved(playlistId, saved = wantSaved) }.getOrDefault(false)
                } else false
                if (wantSaved) {
                    savedLibraryCollections.saveAlbum(
                        title = data.title.ifBlank { "Album" },
                        artist = data.artist,
                        artworkUrl = data.artworkUrl,
                        browseId = browseId,
                        playlistId = playlistId,
                        year = data.releaseYear,
                        fromYouTube = ytSynced,
                    )
                } else {
                    savedLibraryCollections.removeAlbum(id)
                }
                _saveUiState.value = AlbumSaveUiState(savedToLibrary = wantSaved)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                _saveUiState.value = AlbumSaveUiState(
                    savedToLibrary = currentlySaved,
                    saveError = appContext.getString(com.lastwave.app.R.string.alb_save_fail),
                )
            }
        }
    }

    private fun PlayableTrack.toGeneratedTrack() = GeneratedTrack(
        name = title,
        artist = artist,
        artworkUrl = artworkUrl,
        album = album,
        url = videoId?.let { "https://music.youtube.com/watch?v=$it" }.orEmpty(),
        isExplicit = isExplicit,
    )

    private companion object {
        const val WARM_CANDIDATES = 6
    }
}

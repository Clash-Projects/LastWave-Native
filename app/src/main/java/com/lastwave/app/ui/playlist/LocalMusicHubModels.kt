@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.foundation.ExperimentalFoundationApi::class,
)

package com.lastwave.app.ui.playlist

import com.lastwave.app.data.localmusic.LocalAudioDeletion
import com.lastwave.app.data.localmusic.DeleteResult
import com.lastwave.app.data.localmusic.afterConsent
import com.lastwave.app.data.localmusic.DeleteStep
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.withContext
import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lastwave.app.R
import com.lastwave.app.data.generate.GeneratedTrack
import com.lastwave.app.data.localmusic.LocalMusicLibrary
import com.lastwave.app.data.localmusic.LocalOfflineRepository
import com.lastwave.app.playback.MusicPlayer
import com.lastwave.app.playback.toPlayableTrack
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

internal enum class LocalHubTab(val labelRes: Int) {
    SONGS(R.string.local_tab_songs),
    ALBUMS(R.string.local_tab_albums),
    ARTISTS(R.string.local_tab_artists),
    FOLDERS(R.string.local_tab_folders),
    PLAYLISTS(R.string.local_tab_playlists),
}

internal enum class LocalSortMode(val labelRes: Int) {
    TITLE(R.string.local_sort_title),
    ARTIST(R.string.local_sort_artist),
    ALBUM(R.string.local_sort_album),
    TRACK_NUMBER(R.string.local_sort_track_number),
    DURATION(R.string.pd_sort_playtime),
    ADDED(R.string.local_sort_added),
    FORMAT(R.string.local_sort_format),
}

internal object LocalSortMemory {
    private const val PREFS = "local_music_sort_prefs"
    private const val KEY_MODE = "sort_mode"
    private const val KEY_ASCENDING = "sort_ascending"

    fun load(context: Context): Pair<LocalSortMode, Boolean> {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val modeName = prefs.getString(KEY_MODE, null)
        val mode = LocalSortMode.entries.firstOrNull { it.name == modeName } ?: LocalSortMode.TITLE
        val asc = prefs.getBoolean(KEY_ASCENDING, true)
        return mode to asc
    }

    fun save(context: Context, mode: LocalSortMode, ascending: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_MODE, mode.name)
            .putBoolean(KEY_ASCENDING, ascending)
            .apply()
    }
}

internal sealed interface LocalDetailRoute {
    data class Album(val key: String, val title: String, val artist: String) : LocalDetailRoute
    data class Artist(val key: String, val name: String) : LocalDetailRoute
    data class Folder(val key: String, val title: String) : LocalDetailRoute
    data object OfflineLikes : LocalDetailRoute
    data class OfflinePlaylistDetail(val playlistId: String) : LocalDetailRoute
}

internal data class LocalAlbumGroup(
    val key: String,
    val title: String,
    val artist: String,
    val artworkUrl: String?,
    val tracks: List<GeneratedTrack>,
)

internal data class LocalArtistGroup(
    val key: String,
    val name: String,
    val artworkUrl: String?,
    val albumCount: Int,
    val tracks: List<GeneratedTrack>,
)

internal data class LocalFolderGroup(
    val key: String,
    val title: String,
    val subtitle: String,
    val safUri: Uri?,
    val tracks: List<GeneratedTrack>,
    val artworkUrl: String? = null,
)

@HiltViewModel
class LocalMusicHubViewModel @Inject constructor(
    private val library: LocalMusicLibrary,
    private val offlineRepository: LocalOfflineRepository,
    val musicPlayer: MusicPlayer,
    private val deletion: LocalAudioDeletion,
    private val saved: androidx.lifecycle.SavedStateHandle,
) : ViewModel() {
    val importState = library.state
    val folders = library.folders
    val trackFolders = library.trackFolders
    val autoScanEnabled = library.autoScanEnabled
    val filterNonMusicAudio = library.filterNonMusicAudio
    val offlineLikedUrls = offlineRepository.likedUrls
    val offlinePlaylists = offlineRepository.playlists

    private val _storageBytes = MutableStateFlow(0L)
    val storageBytes: StateFlow<Long> = _storageBytes.asStateFlow()

    fun refreshStorage() {
        viewModelScope.launch(Dispatchers.IO) {
            _storageBytes.value = library.storageBytes()
        }
    }

    fun hasAudioPermission(): Boolean = library.hasAudioPermission()

    fun setAutoScanEnabled(enabled: Boolean) {
        library.setAutoScanEnabled(enabled)
    }

    fun setFilterNonMusicAudio(enabled: Boolean) {
        library.setFilterNonMusicAudio(enabled)
    }

    fun addFolder(uri: Uri) = library.addFolderAndImport(uri)

    fun rescan() = library.rescanAll()

    fun forgetFolder(uri: Uri) = library.forgetFolder(uri)

    fun acknowledgeReport() = library.acknowledgeReport()

    fun folderLabel(uri: Uri): String = library.folderLabel(uri)

    fun toggleOfflineLike(track: GeneratedTrack) {
        viewModelScope.launch {
            offlineRepository.toggleLike(track.url)
        }
    }

    fun setAllOfflineLiked(tracks: List<GeneratedTrack>, liked: Boolean) {
        viewModelScope.launch {
            offlineRepository.setAllLiked(tracks.map(GeneratedTrack::url), liked)
        }
    }

    fun createOfflinePlaylist(name: String, initialTracks: List<GeneratedTrack> = emptyList()) {
        viewModelScope.launch {
            offlineRepository.createPlaylist(name, initialTracks.map(GeneratedTrack::url))
        }
    }

    fun renameOfflinePlaylist(playlistId: String, newName: String) {
        viewModelScope.launch {
            offlineRepository.renamePlaylist(playlistId, newName)
        }
    }

    fun deleteOfflinePlaylist(playlistId: String) {
        viewModelScope.launch {
            offlineRepository.deletePlaylist(playlistId)
        }
    }

    fun addTracksToOfflinePlaylist(playlistId: String, tracks: List<GeneratedTrack>) {
        viewModelScope.launch {
            offlineRepository.addTracksToPlaylist(playlistId, tracks.map(GeneratedTrack::url))
        }
    }

    fun removeTrackFromOfflinePlaylist(playlistId: String, url: String) {
        viewModelScope.launch {
            offlineRepository.removeTrackFromPlaylist(playlistId, url)
        }
    }

    private val deleteEvents = kotlinx.coroutines.channels.Channel<DeleteResult>(kotlinx.coroutines.channels.Channel.BUFFERED)
    internal val deletes = deleteEvents.receiveAsFlow()
    private var deleting = false

    internal fun confirmedDelete(url: String, granted: Uri? = null) {
        if (deleting || saved.get<String>("deleteUrl") != null) return
        deleting = true
        viewModelScope.launch {
            try {
                withContext(kotlinx.coroutines.NonCancellable) {
                    val result = try {
                        withContext(kotlinx.coroutines.Dispatchers.IO) { deletion.delete(url, granted) }
                    } catch (cancel: kotlinx.coroutines.CancellationException) {
                        throw cancel
                    } catch (error: Exception) {
                        android.util.Log.w("LocalSongs", "Cannot delete selected recording", error)
                        DeleteResult.Failed
                    }
                    when (result) {
                        is DeleteResult.Request -> {
                            saved["deleteUrl"] = url
                            saved["deleteUri"] = result.uri.toString()
                        }
                        is DeleteResult.Deleted -> {
                            val playback = musicPlayer.state.value
                            if (!playback.isDesktopSync) {
                                playback.queue.indices.reversed().filter { playback.queue[it].playbackUrl in result.urls }
                                    .forEach(musicPlayer::removeQueueItem)
                            }
                            refreshStorage()
                        }
                        DeleteResult.Failed -> Unit
                    }
                    deleteEvents.send(result)
                }
            } finally { deleting = false }
        }
    }

    internal fun consentResult(approved: Boolean) {
        val url = saved.remove<String>("deleteUrl") ?: return
        val uri = saved.remove<String>("deleteUri") ?: return
        if (afterConsent(approved, android.os.Build.VERSION.SDK_INT) != DeleteStep.CANCEL)
            confirmedDelete(url, Uri.parse(uri))
    }

    /** Used by the TV app, which only the TV workflow compiles. */
    fun removeTracksFromLibrary(tracks: List<GeneratedTrack>) {
        if (tracks.isEmpty()) return
        viewModelScope.launch {
            // Leaving the screen midway would drop the songs but keep their likes and playlist rows.
            kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) {
                val urls = tracks.map(GeneratedTrack::url)
                library.removeTracks(urls)
                offlineRepository.removeTracks(urls)
            }
        }
    }

    fun playTracks(
        tracks: List<GeneratedTrack>,
        startIndex: Int,
        sourceLabel: String,
        shuffled: Boolean = false,
    ) {
        if (tracks.isEmpty()) return
        val clamped = startIndex.coerceIn(0, tracks.lastIndex)
        musicPlayer.playQueue(
            tracks = tracks.map(GeneratedTrack::toPlayableTrack),
            startIndex = clamped,
            sourceLabel = sourceLabel,
            startShuffled = shuffled,
            enableRadioContinuation = false,
        )
    }

    fun playNext(tracks: List<GeneratedTrack>) {
        tracks.asReversed().forEach { track ->
            musicPlayer.playNext(track.toPlayableTrack())
        }
    }

    fun addToQueue(tracks: List<GeneratedTrack>) {
        tracks.forEach { track ->
            musicPlayer.addToQueue(track.toPlayableTrack())
        }
    }
}

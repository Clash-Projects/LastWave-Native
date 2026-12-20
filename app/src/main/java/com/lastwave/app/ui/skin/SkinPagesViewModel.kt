package com.lastwave.app.ui.skin

import android.util.Log
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lastwave.app.data.feed.FeedData
import com.lastwave.app.data.feed.FeedRepository
import com.lastwave.app.data.local.db.DownloadedTrackDao
import com.lastwave.app.data.local.db.SongPlayStatsDao
import com.lastwave.app.data.local.db.SongPlayStatsEntity
import com.lastwave.app.data.playlist.LIKED_SONGS_MODE
import com.lastwave.app.data.playlist.LOCAL_SONGS_MODE
import com.lastwave.app.data.playlist.PlaylistRepository
import com.lastwave.app.data.playlist.SavedPlaylist
import com.lastwave.app.data.repository.LocalStatsRepository
import com.lastwave.app.data.skin.SkinBlockType
import com.lastwave.app.data.skin.SkinSource
import com.lastwave.app.data.ytmusic.YtMusicLibraryManager
import com.lastwave.app.playback.MusicPlayer
import com.lastwave.app.playback.PlayableTrack
import com.lastwave.app.playback.toPlayableTrack
import com.lastwave.app.ui.navigation.Screen
import com.lastwave.app.ui.settings.toPlayableTrack
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** One song, album, artist or playlist in a skin's list. A tap plays [track] or opens [route]. */
@Immutable
data class SkinTile(
    val title: String,
    val subtitle: String = "",
    /** Who made it, for the cover lookup. */
    val artist: String = "",
    val artworkUrl: String? = null,
    val route: String? = null,
    val track: PlayableTrack? = null,
    val playlist: SavedPlaylist? = null,
)

/** Feeds a skin's pages from what the app already keeps: library, downloads, listening history and queue. */
@HiltViewModel
class SkinPagesViewModel @Inject constructor(
    private val playlistRepository: PlaylistRepository,
    private val ytLibrary: YtMusicLibraryManager,
    private val downloads: DownloadedTrackDao,
    private val plays: SongPlayStatsDao,
    private val localStats: LocalStatsRepository,
    private val feedRepository: FeedRepository,
    private val musicPlayer: MusicPlayer,
) : ViewModel() {

    private val saved = playlistRepository.playlists.shareIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), replay = 1)

    val stats: Flow<LocalStatsRepository.LocalStats> = localStats.observeChanges()
        .onStart { emit(Unit) }
        .map { localStats.loadFast() }
        .catch { Log.w(TAG, "listening stats unavailable", it) }
        .shareIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), replay = 1)

    private val _picked = MutableStateFlow<Map<String, String>>(emptyMap())

    /** Setting values picked in a page's tabs, over the skin's own. */
    val picked: StateFlow<Map<String, String>> = _picked.asStateFlow()

    // shortcut: a pick lasts as long as the page, save it through SkinStore once that can store setting values.
    fun pick(setting: String, value: String) = _picked.update { it + (setting to value) }

    /** The home feed as last loaded; pages other than Home show it without starting a load of their own. */
    fun cachedFeed(): FeedData? = feedRepository.getCachedFeed()

    fun openBuiltInPlaylist(local: Boolean, navigate: (String) -> Unit) = viewModelScope.launch {
        runCatching { if (local) playlistRepository.ensureLocalSongs() else playlistRepository.ensureLikedSongs() }
            .onSuccess { navigate(Screen.PlaylistDetail.createRoute(it.id)) }
    }

    fun tiles(type: SkinBlockType, source: SkinSource, limit: Int): Flow<List<SkinTile>> = when (type) {
        SkinBlockType.SONGS -> songs(source, limit).map { songs -> songs.map(PlayableTrack::toTile) }
        SkinBlockType.PLAYLISTS -> combine(saved, ytLibrary.playlists) { local, remote ->
            // An account playlist saved to the library shows once, like on the Library page.
            val titles = local.mapTo(HashSet()) { it.title.lowercase() }
            (local + remote.filterNot { it.title.lowercase() in titles }).map(SavedPlaylist::toTile)
        }
        SkinBlockType.ARTISTS -> stats.map { stats ->
            stats.topArtists.map { SkinTile(it.name, artworkUrl = it.artworkUrl, route = Screen.ArtistDetail.createRoute(it.name)) }
        }
        else -> stats.map { stats ->
            stats.topAlbums.map { albumTile(it.name, it.artist, it.artworkUrl) }
        }
    }.map { it.take(limit) }
        .catch { error ->
            Log.w(TAG, "$type from $source unavailable", error)
            emit(emptyList())
        }
        .flowOn(Dispatchers.IO)

    private fun songs(source: SkinSource, limit: Int): Flow<List<PlayableTrack>> = when (source) {
        SkinSource.LIKED -> playlist(LIKED_SONGS_MODE, limit)
        SkinSource.LOCAL -> playlist(LOCAL_SONGS_MODE, limit)
        SkinSource.DOWNLOADS -> downloads.getAll().map { rows -> rows.take(limit).map { it.toPlayableTrack() } }
        SkinSource.RECENT -> plays.observeChangeToken().distinctUntilChanged().map { plays.recentlyPlayed(limit).toTracks() }
        SkinSource.TOP -> plays.observeTopPlayed(limit).map { it.toTracks() }
        SkinSource.QUEUE -> musicPlayer.stateWithoutProgress.map { it.queue }.distinctUntilChanged()
        else -> flowOf(emptyList())
    }

    private fun playlist(mode: String, limit: Int): Flow<List<PlayableTrack>> = saved.map { playlists ->
        playlists.firstOrNull { it.mode == mode }?.tracks.orEmpty().take(limit).map { it.toPlayableTrack() }
    }

    private fun List<SongPlayStatsEntity>.toTracks() = filter { it.title.isNotBlank() }.map {
        PlayableTrack(title = it.title, artist = it.artist, artworkUrl = it.artworkUrl, videoId = it.videoId)
    }

    private companion object {
        const val TAG = "SkinPages"
    }
}

internal fun PlayableTrack.toTile() = SkinTile(title, subtitle = artist, artist = artist, artworkUrl = artworkUrl, track = this)

internal fun SavedPlaylist.toTile() = SkinTile(title, subtitle, route = Screen.PlaylistDetail.createRoute(id), playlist = this)

internal fun albumTile(title: String, artist: String, artworkUrl: String?, browseId: String? = null, subtitle: String = artist) =
    SkinTile(title, subtitle, artist, artworkUrl, route = Screen.AlbumDetail.createRoute(title, artist, browseId))

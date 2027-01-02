package com.lastwave.app.ui.skin

import androidx.datastore.preferences.core.stringPreferencesKey
import com.lastwave.app.data.skin.SkinLooks
import android.util.Log
import androidx.compose.runtime.Immutable
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lastwave.app.data.feed.FeedData
import com.lastwave.app.data.feed.FeedRepository
import com.lastwave.app.data.local.db.DownloadedTrackDao
import com.lastwave.app.data.local.readSafely
import com.lastwave.app.data.local.db.SongPlayStatsDao
import com.lastwave.app.data.local.db.SongPlayStatsEntity
import com.lastwave.app.data.playlist.LIKED_SONGS_MODE
import com.lastwave.app.data.playlist.LOCAL_SONGS_MODE
import com.lastwave.app.data.playlist.PlaylistRepository
import com.lastwave.app.data.playlist.SavedLibraryCollections
import com.lastwave.app.data.playlist.SavedPlaylist
import com.lastwave.app.data.repository.LocalStatsRepository
import com.lastwave.app.data.skin.SkinPageBlockType
import com.lastwave.app.data.skin.SkinSettingItem
import com.lastwave.app.data.skin.SkinSource
import com.lastwave.app.data.skin.SkinStore
import com.lastwave.app.data.ytmusic.YtMusicLibraryManager
import com.lastwave.app.playback.MusicPlayer
import com.lastwave.app.playback.PlayableTrack
import com.lastwave.app.playback.toPlayableTrack
import com.lastwave.app.ui.navigation.Screen
import com.lastwave.app.ui.settings.toPlayableTrack
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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

/** The artist a page shows when none is open: the one played most, with their most played songs. */
@Immutable
data class SkinArtistPick(val name: String, val artworkUrl: String?, val tracks: List<PlayableTrack>)

/** Feeds a skin's pages from what the app already keeps: library, downloads, listening history and queue. */
@HiltViewModel
class SkinPagesViewModel @Inject constructor(
    private val playlistRepository: PlaylistRepository,
    private val savedLibraryCollections: SavedLibraryCollections,
    private val ytLibrary: YtMusicLibraryManager,
    private val downloads: DownloadedTrackDao,
    private val plays: SongPlayStatsDao,
    private val localStats: LocalStatsRepository,
    private val feedRepository: FeedRepository,
    private val musicPlayer: MusicPlayer,
    private val skinStore: SkinStore,
    private val dataStore: DataStore<Preferences>,
) : ViewModel() {

    private val saved = playlistRepository.playlists.shareIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), replay = 1)

    val stats: Flow<LocalStatsRepository.LocalStats> = localStats.observeChanges()
        .onStart { emit(Unit) }
        .map { localStats.loadFast() }
        .catch { Log.w(TAG, "listening stats unavailable", it) }
        .shareIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), replay = 1)

    /** The same as picking it in the skin's settings: saved, and the whole app follows. */
    fun pick(skinId: String, setting: String, value: String) = viewModelScope.launch { skinStore.setSetting(skinId, setting, value) }

    fun setPlayer(skinId: String, player: String, variant: String?) = viewModelScope.launch {
        withContext(NonCancellable) { skinStore.setPlayer(skinId, player, variant) }
    }

    val topArtist: Flow<SkinArtistPick?> = stats.map { local ->
        local.topArtists.firstOrNull()?.let { top ->
            SkinArtistPick(
                top.name,
                top.artworkUrl,
                local.topTracks.filter { it.artist.equals(top.name, ignoreCase = true) }.map {
                    PlayableTrack(it.name, it.artist, album = it.album.ifBlank { null }, artworkUrl = it.artworkUrl, videoId = it.videoId)
                },
            )
        }
    }

    fun flag(item: SkinSettingItem): Flow<Boolean> =
        dataStore.data.map { it.readSafely(booleanPreferencesKey(item.key)) ?: item.default }
            .catch { Log.w(TAG, "could not read ${item.look}", it) }
            .distinctUntilChanged()

    // Written like a change by hand, so a skin's own `looks` value gives way to it.
    fun setFlag(item: SkinSettingItem, on: Boolean) = viewModelScope.launch {
        runCatching {
            dataStore.edit { p ->
                p[booleanPreferencesKey(item.key)] = on
                SkinLooks.writes(mapOf(item.look to "$on")).forEach { (key, value) ->
                    if (value.startsWith("s:")) p[stringPreferencesKey(key)] = value.drop(2)
                }
            }
        }.onFailure { Log.w(TAG, "could not set ${item.look}", it) }
    }

    /** The home feed as last loaded; pages other than Home show it without starting a load of their own. */
    fun cachedFeed(): FeedData? = feedRepository.getCachedFeed()

    fun openBuiltInPlaylist(local: Boolean, navigate: (String) -> Unit) = viewModelScope.launch {
        runCatching { if (local) playlistRepository.ensureLocalSongs() else playlistRepository.ensureLikedSongs() }
            .onSuccess { navigate(Screen.PlaylistDetail.createRoute(it.id)) }
    }

    fun tiles(type: SkinPageBlockType, source: SkinSource, limit: Int): Flow<List<SkinTile>> = when (type) {
        SkinPageBlockType.SONGS -> songs(source, limit).map { songs -> songs.map(PlayableTrack::toTile) }
        SkinPageBlockType.PLAYLISTS -> combine(saved, ytLibrary.playlists) { local, remote ->
            // An account playlist saved to the library shows once, like on the Library page.
            val titles = local.mapTo(HashSet()) { it.title.lowercase() }
            (local + remote.filterNot { it.title.lowercase() in titles }).map(SavedPlaylist::toTile)
        }
        SkinPageBlockType.ARTISTS -> if (source == SkinSource.LIBRARY) {
            savedLibraryCollections.artists.map { artists ->
                artists.map { SkinTile(it.name, artworkUrl = it.artworkUrl, route = Screen.ArtistDetail.createRoute(it.name, it.browseId)) }
            }
        } else {
            stats.map { stats ->
                stats.topArtists.map { SkinTile(it.name, artworkUrl = it.artworkUrl, route = Screen.ArtistDetail.createRoute(it.name)) }
            }
        }
        else -> if (source == SkinSource.LIBRARY) {
            savedLibraryCollections.albums.map { albums ->
                albums.map {
                    val subtitle = listOfNotNull(it.artist.takeIf(String::isNotBlank), it.year?.takeIf(String::isNotBlank)).joinToString(" • ")
                    albumTile(it.title, it.artist, it.artworkUrl, it.browseId, subtitle = subtitle)
                }
            }
        } else {
            stats.map { stats ->
                stats.topAlbums.map { albumTile(it.name, it.artist, it.artworkUrl) }
            }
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

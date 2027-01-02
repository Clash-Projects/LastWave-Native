package com.lastwave.app.ui.skin

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lastwave.app.data.model.ArtistAlbumItem
import com.lastwave.app.data.playlist.LOCAL_SONGS_MODE
import com.lastwave.app.playback.PlayableTrack
import com.lastwave.app.playback.toPlayableTrack
import com.lastwave.app.ui.album.AlbumUiState
import com.lastwave.app.ui.album.AlbumViewModel
import com.lastwave.app.ui.artist.ArtistUiState
import com.lastwave.app.ui.artist.ArtistViewModel
import com.lastwave.app.ui.feed.FeedPlaylistDetailUiState
import com.lastwave.app.ui.feed.FeedPlaylistDetailViewModel
import com.lastwave.app.ui.navigation.Screen
import com.lastwave.app.ui.playlist.PlaylistViewModel
import kotlinx.coroutines.flow.first

/** Save/unsave (album) or follow/unfollow (artist) state for a skin page header or banner. */
internal class SkinSaveAction(
    val saved: Boolean,
    val saving: Boolean = false,
    val isArtist: Boolean = false,
    val onToggle: () -> Unit,
)

/** The open album, artist or playlist, as a skin's page sees it. */
internal class SkinSubject(
    val title: String,
    val subtitle: String = "",
    val details: String = "",
    val bio: String? = null,
    val artworkUrl: String? = null,
    val tracks: List<PlayableTrack> = emptyList(),
    val albums: List<SkinTile> = emptyList(),
    val singles: List<SkinTile> = emptyList(),
    val artists: List<SkinTile> = emptyList(),
    /** Opens who made it, when [subtitle] is an artist. */
    val artistRoute: String? = null,
    /** What the player says the music comes from, as on LastWave's own page. */
    val label: String = title,
    /** Save/follow toggle when the open item is an album or artist. */
    val saveAction: SkinSaveAction? = null,
) {
    val songs: List<SkinTile> = tracks.map(PlayableTrack::toTile)
}

internal sealed interface SkinSubjectState {
    data object Loading : SkinSubjectState
    /** Nothing to lay out: LastWave's page takes over, with its error text and retry. */
    data object Failed : SkinSubjectState
    class Ready(val subject: SkinSubject) : SkinSubjectState
}

// Each uses the original page's own view model, so switching to that page starts no second load.

@Composable
internal fun albumSubject(title: String, artist: String, browseId: String?): SkinSubjectState {
    val viewModel: AlbumViewModel = hiltViewModel()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val saveState by viewModel.saveUiState.collectAsStateWithLifecycle()
    LaunchedEffect(title, artist, browseId) { viewModel.loadAlbum(title, artist, browseId) }
    return remember(state, saveState) {
        when (val now = state) {
            AlbumUiState.Loading -> SkinSubjectState.Loading
            is AlbumUiState.Error -> SkinSubjectState.Failed
            is AlbumUiState.Success -> with(now.data) {
                SkinSubjectState.Ready(
                    SkinSubject(
                        title = this.title,
                        subtitle = this.artist,
                        details = details(releaseType, releaseYear, trackCountText, durationText),
                        bio = description,
                        artworkUrl = artworkUrl,
                        tracks = tracks,
                        albums = otherAlbums.map { it.toTile(this.artist) },
                        artistRoute = this.artist.takeIf(String::isNotBlank)?.let { Screen.ArtistDetail.createRoute(it, artistBrowseId) },
                        label = "${this.title} — ${this.artist}",
                        saveAction = SkinSaveAction(
                            saved = saveState.savedToLibrary,
                            saving = saveState.isSaving,
                            isArtist = false,
                            onToggle = viewModel::saveToLibrary,
                        ),
                    ),
                )
            }
        }
    }
}

@Composable
internal fun artistSubject(name: String, browseId: String?): SkinSubjectState {
    val viewModel: ArtistViewModel = hiltViewModel()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val isFollowed by viewModel.isFollowed.collectAsStateWithLifecycle()
    LaunchedEffect(name, browseId) { viewModel.loadArtist(name, browseId) }
    return remember(state, isFollowed) {
        when (val now = state) {
            ArtistUiState.Loading -> SkinSubjectState.Loading
            is ArtistUiState.Error -> SkinSubjectState.Failed
            is ArtistUiState.Success -> {
                val data = now.data
                SkinSubjectState.Ready(
                    SkinSubject(
                        title = data.name,
                        details = details(data.monthlyListeners, data.subscribers),
                        bio = data.bio,
                        artworkUrl = data.artworkUrl ?: data.fallbackArtworkUrl,
                        tracks = data.topSongs,
                        albums = data.albums.map { it.toTile(data.name) },
                        singles = data.singles.map { it.toTile(data.name) },
                        artists = data.similarArtists.map {
                            SkinTile(it.name, it.subtitle.orEmpty(), artworkUrl = it.artworkUrl, route = Screen.ArtistDetail.createRoute(it.name, it.browseId))
                        },
                        saveAction = SkinSaveAction(
                            saved = isFollowed,
                            isArtist = true,
                            onToggle = viewModel::toggleFollow,
                        ),
                    ),
                )
            }
        }
    }
}

@Composable
internal fun playlistSubject(id: Long): SkinSubjectState {
    val viewModel: PlaylistViewModel = hiltViewModel()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var missing by remember(id) { mutableStateOf(false) }
    LaunchedEffect(id) {
        viewModel.loadDetail(id)
        val settled = viewModel.uiState.first { !it.isDetailLoading }
        missing = settled.detailPlaylist?.id != id && settled.playlists.none { it.id == id }
    }
    val playlist = state.detailPlaylist?.takeIf { it.id == id } ?: state.playlists.firstOrNull { it.id == id }
    return remember(playlist, missing) {
        when {
            // Device files have their own page for folders and scanning, which no skin page can offer.
            playlist?.mode == LOCAL_SONGS_MODE || playlist == null && missing -> SkinSubjectState.Failed
            playlist == null -> SkinSubjectState.Loading
            else -> SkinSubjectState.Ready(
                SkinSubject(
                    title = playlist.title,
                    subtitle = playlist.subtitle,
                    artworkUrl = playlist.customCoverUri ?: playlist.remoteArtworkUrl ?: playlist.tracks.firstOrNull()?.artworkUrl,
                    tracks = playlist.tracks.map { it.toPlayableTrack() },
                ),
            )
        }
    }
}

@Composable
internal fun feedPlaylistSubject(id: String): SkinSubjectState {
    val viewModel: FeedPlaylistDetailViewModel = hiltViewModel()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(id) { viewModel.load(id) }
    return remember(state) {
        when (val now = state) {
            FeedPlaylistDetailUiState.Loading -> SkinSubjectState.Loading
            // The app's own page has the message, "Sign in" and "Retry".
            is FeedPlaylistDetailUiState.Empty, is FeedPlaylistDetailUiState.Error -> SkinSubjectState.Failed
            is FeedPlaylistDetailUiState.Success -> SkinSubjectState.Ready(
                SkinSubject(
                    title = now.playlist.title,
                    subtitle = now.playlist.author.orEmpty(),
                    artworkUrl = now.playlist.artworkUrl,
                    tracks = now.playlist.tracks.map { it.toPlayableTrack() },
                ),
            )
        }
    }
}

private fun ArtistAlbumItem.toTile(artist: String) =
    albumTile(title, artist, artworkUrl, browseId, subtitle = details(type, year))

private fun details(vararg parts: String?) = parts.filterNot { it.isNullOrBlank() }.joinToString(" • ")

@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package com.lastwave.app.tv

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LibraryAdd
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lastwave.app.ui.album.AlbumUiState
import com.lastwave.app.ui.album.AlbumViewModel
import com.lastwave.app.ui.artist.ArtistUiState
import com.lastwave.app.ui.artist.ArtistViewModel
import com.lastwave.app.ui.navigation.Screen

@Composable
fun TvArtistDetailScreen(
    artistName: String,
    browseId: String?,
    onNavigate: (String) -> Unit,
    viewModel: ArtistViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(artistName, browseId) { viewModel.loadArtist(artistName, browseId) }
    when (val current = state) {
        ArtistUiState.Loading -> Box(Modifier.tvPage()) { TvLoading("Loading artist", TvLoadingShape.DETAIL) }
        is ArtistUiState.Error -> Box(Modifier.tvPage()) { TvMessage(current.message) { viewModel.loadArtist(artistName, browseId) } }
        is ArtistUiState.Success -> {
            val artist = current.data
            TvDetailLayout(
                title = artist.name,
                subtitle = artist.monthlyListeners ?: artist.subscribers,
                artworkUrl = artist.artworkUrl ?: artist.fallbackArtworkUrl,
                onPlay = { viewModel.playAll(); onNavigate(TV_PLAYER_ROUTE) },
                actions = listOf(
                    TvPageAction("Shuffle", Icons.Rounded.Shuffle) { viewModel.playShuffle(); onNavigate(TV_PLAYER_ROUTE) },
                    TvPageAction("Artist radio", Icons.Rounded.Radio) { viewModel.startArtistMix(); onNavigate(TV_PLAYER_ROUTE) },
                ),
                about = artist.bio,
                round = true,
            ) {
                if (artist.topSongs.isNotEmpty()) item(key = "songs") { TvHeading("Top songs") }
                itemsIndexed(artist.topSongs, key = { index, song -> "song:$index:${song.videoId ?: song.title}" }) { index, song ->
                    TvTrackRow(song.title, song.artist, song.artworkUrl, {
                        viewModel.playAll(index)
                        onNavigate("tv_player")
                    }, track = song)
                }
                tvBrowseRow("Albums", artist.albums.map { album ->
                    TvBrowseCard(album.title, album.year, album.artworkUrl) {
                        onNavigate(Screen.AlbumDetail.createRoute(album.title, artist.name, album.browseId))
                    }
                }, "albums")
                tvBrowseRow("Singles & EPs", artist.singles.map { album ->
                    TvBrowseCard(album.title, album.year, album.artworkUrl) {
                        onNavigate(Screen.AlbumDetail.createRoute(album.title, artist.name, album.browseId))
                    }
                }, "singles")
                tvBrowseRow("Similar artists", artist.similarArtists.map { related ->
                    TvBrowseCard(related.name, related.subtitle, related.artworkUrl) {
                        onNavigate(Screen.ArtistDetail.createRoute(related.name, related.browseId))
                    }
                }, "similar_artists", TvRowStyle.CIRCLES)
                if (artist.topSongs.isEmpty() && artist.albums.isEmpty() && artist.singles.isEmpty()) {
                    item(key = "empty") { TvMessage("No songs or albums are available for this artist.") }
                }
            }
        }
    }
}

@Composable
fun TvAlbumDetailScreen(
    albumTitle: String,
    artistName: String,
    browseId: String?,
    onNavigate: (String) -> Unit,
    viewModel: AlbumViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val saveState by viewModel.saveUiState.collectAsStateWithLifecycle()
    LaunchedEffect(albumTitle, artistName, browseId) { viewModel.loadAlbum(albumTitle, artistName, browseId) }
    when (val current = state) {
        AlbumUiState.Loading -> Box(Modifier.tvPage()) { TvLoading("Loading album", TvLoadingShape.DETAIL) }
        is AlbumUiState.Error -> Box(Modifier.tvPage()) { TvMessage(current.message) { viewModel.loadAlbum(albumTitle, artistName, browseId) } }
        is AlbumUiState.Success -> {
            val album = current.data
            TvDetailLayout(
                title = album.title,
                subtitle = listOfNotNull(album.artist, album.releaseYear, album.trackCountText).joinToString(" · "),
                artworkUrl = album.artworkUrl ?: album.tracks.firstOrNull()?.artworkUrl,
                onPlay = { viewModel.playAll(); onNavigate(TV_PLAYER_ROUTE) },
                actions = listOfNotNull(
                    TvPageAction("Shuffle", Icons.Rounded.Shuffle) { viewModel.playShuffle(); onNavigate(TV_PLAYER_ROUTE) },
                    TvPageAction("Go to ${album.artist}", Icons.Rounded.Person) { onNavigate(Screen.ArtistDetail.createRoute(album.artist, album.artistBrowseId)) },
                    if (saveState.savedToLibrary) null
                    else TvPageAction(if (saveState.isSaving) "Saving…" else "Save to library", Icons.Rounded.LibraryAdd, viewModel::saveToLibrary),
                ),
                about = album.description,
            ) {
                saveState.saveError?.let { error -> item(key = "save_error") { TvMessage(error, viewModel::saveToLibrary) } }
                if (album.tracks.isEmpty()) item(key = "empty") { TvMessage("No playable tracks available.") }
                itemsIndexed(album.tracks, key = { index, track -> "track:$index:${track.videoId ?: track.title}" }) { index, track ->
                    TvTrackRow(track.title, track.artist, track.artworkUrl, {
                        viewModel.playAll(index)
                        onNavigate("tv_player")
                    }, track = track)
                }
                tvBrowseRow("More albums", album.otherAlbums.map { other ->
                    TvBrowseCard(other.title, other.year, other.artworkUrl) {
                        onNavigate(Screen.AlbumDetail.createRoute(other.title, album.artist, other.browseId))
                    }
                }, "other_albums")
            }
        }
    }
}

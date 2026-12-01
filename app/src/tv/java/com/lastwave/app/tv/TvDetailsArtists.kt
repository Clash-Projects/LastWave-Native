@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package com.lastwave.app.tv

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.unit.dp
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
        ArtistUiState.Loading -> TvMessage("Loading artist…")
        is ArtistUiState.Error -> TvMessage(current.message) { viewModel.loadArtist(artistName, browseId) }
        is ArtistUiState.Success -> {
            val artist = current.data
            LazyColumn(
                Modifier.fillMaxSize().focusRestorer(),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                contentPadding = PaddingValues(8.dp),
            ) {
                item(key = "title") { TvHeading(artist.name) }
                item(key = "controls") {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        item { TvButton("Play", { viewModel.playAll(); onNavigate("tv_player") }) }
                        item { TvButton("Shuffle", { viewModel.playShuffle(); onNavigate("tv_player") }) }
                        item { TvButton("Artist radio", { viewModel.startArtistMix(); onNavigate("tv_player") }) }
                    }
                }
                artist.bio?.let { bio -> item(key = "bio") { Text(bio, style = androidx.compose.material3.MaterialTheme.typography.bodyLarge) } }
                if (artist.topSongs.isNotEmpty()) item(key = "songs") { TvHeading("Top songs") }
                itemsIndexed(artist.topSongs, key = { index, song -> "song:$index:${song.videoId ?: song.title}" }) { index, song ->
                    TvTrackRow(song.title, song.artist, song.artworkUrl, {
                        viewModel.playAll(index)
                        onNavigate("tv_player")
                    }, trailing = { TvTrackActionsButton(song) })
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
                }, "similar_artists")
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
        AlbumUiState.Loading -> TvMessage("Loading album…")
        is AlbumUiState.Error -> TvMessage(current.message) { viewModel.loadAlbum(albumTitle, artistName, browseId) }
        is AlbumUiState.Success -> {
            val album = current.data
            LazyColumn(
                Modifier.fillMaxSize().focusRestorer(),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                contentPadding = PaddingValues(8.dp),
            ) {
                item(key = "title") { TvHeading(album.title) }
                item(key = "controls") {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        item { TvButton("Play", { viewModel.playAll(); onNavigate("tv_player") }) }
                        item { TvButton("Shuffle", { viewModel.playShuffle(); onNavigate("tv_player") }) }
                        item { TvButton("Artist: ${album.artist}", { onNavigate(Screen.ArtistDetail.createRoute(album.artist, album.artistBrowseId)) }) }
                        if (!saveState.savedToLibrary) item {
                            TvButton(if (saveState.isSaving) "Saving…" else "Save to library", viewModel::saveToLibrary)
                        }
                    }
                }
                saveState.saveError?.let { error -> item(key = "save_error") { TvMessage(error, viewModel::saveToLibrary) } }
                album.description?.let { description -> item(key = "description") { Text(description, style = androidx.compose.material3.MaterialTheme.typography.bodyLarge) } }
                if (album.tracks.isEmpty()) item(key = "empty") { TvMessage("No playable tracks available.") }
                itemsIndexed(album.tracks, key = { index, track -> "track:$index:${track.videoId ?: track.title}" }) { index, track ->
                    TvTrackRow(track.title, track.artist, track.artworkUrl, {
                        viewModel.playAll(index)
                        onNavigate("tv_player")
                    }, trailing = { TvTrackActionsButton(track) })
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

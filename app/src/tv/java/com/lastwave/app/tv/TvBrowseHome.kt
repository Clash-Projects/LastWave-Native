@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package com.lastwave.app.tv

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lastwave.app.data.music.HomeShelf
import com.lastwave.app.data.music.HomeShelfItem
import com.lastwave.app.data.music.YouTubeMusicTrack
import com.lastwave.app.ui.feed.FeedViewModel
import com.lastwave.app.ui.navigation.Screen

internal data class TvBrowseCard(
    val title: String,
    val subtitle: String? = null,
    val artwork: String? = null,
    val action: () -> Unit,
)

internal fun LazyListScope.tvBrowseRow(title: String, cards: List<TvBrowseCard>, key: String) {
    if (cards.isEmpty()) return
    item(key = key) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            TvHeading(title)
            LazyRow(
                modifier = Modifier.focusRestorer(),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                contentPadding = PaddingValues(8.dp),
            ) {
                itemsIndexed(cards, key = { index, card -> "$index:${card.title}" }) { _, card ->
                    TvCard(card.title, card.subtitle, card.artwork, card.action, Modifier.width(180.dp))
                }
            }
        }
    }
}

@Composable
fun TvHomeScreen(onNavigate: (String) -> Unit, viewModel: FeedViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val discovery by viewModel.discoveryTracks.collectAsStateWithLifecycle()
    val previews by viewModel.previewQueues.collectAsStateWithLifecycle()
    val genres by viewModel.topGenres.collectAsStateWithLifecycle()
    val feed = state.feedData
    LaunchedEffect(Unit) { viewModel.onVisible() }
    fun play(action: () -> Unit) { action(); onNavigate("tv_player") }

    LazyColumn(
        modifier = Modifier.fillMaxSize().focusRestorer(),
        verticalArrangement = Arrangement.spacedBy(24.dp),
        contentPadding = PaddingValues(8.dp),
    ) {
        item(key = "home_title") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                TvHeading("Home")
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    item { TvButton("Refresh", viewModel::refresh) }
                    item { TvButton("All", { viewModel.onHomeChipSelected(null) }) }
                    itemsIndexed(state.homeChips, key = { index, chip -> "$index:${chip.title}" }) { _, chip ->
                        TvButton(if (state.selectedChip == chip) "✓ ${chip.title}" else chip.title,
                            { viewModel.onHomeChipSelected(chip) })
                    }
                }
            }
        }
        if (state.isLoading || state.isChipLoading) item(key = "loading") { TvMessage("Loading music…") }
        state.error?.let { error -> item(key = "error") { TvMessage(error, viewModel::refresh) } }
        if (!state.isChipActive) {
            tvBrowseRow("Speed Dial", feed.quickTiles.map { tile ->
                TvBrowseCard(tile.title, tile.subtitle, tile.artworkUrl) {
                    when {
                        tile.localPlaylistId != null -> onNavigate(Screen.PlaylistDetail.createRoute(tile.localPlaylistId))
                        tile.playlistId != null -> onNavigate(Screen.FeedPlaylistDetail.createRoute(tile.playlistId))
                        tile.title.equals("My Mix", true) -> play { viewModel.playMyMix(tile) }
                        tile.title.equals("Discover Mix", true) -> viewModel.openDiscoverMixPlaylist(tile) {
                            onNavigate(Screen.FeedPlaylistDetail.createRoute(it))
                        }
                        else -> play { viewModel.handleQuickTileClick(tile) }
                    }
                }
            }, "speed_dial")
            tvBrowseRow("Your queues", previews.map { queue ->
                TvBrowseCard(queue.title) { play { viewModel.playPreviewQueue(queue) } }
            }, "preview_queues")
            tvBrowseRow("Discover", discovery.mapIndexed { index, track ->
                TvBrowseCard(track.name, track.artist, track.artworkUrl) {
                    play { viewModel.playGeneratedQueue(discovery, index, "Discover") }
                }
            }, "discovery")
            tvBrowseRow("Your mixes", feed.mixes.map { mix ->
                TvBrowseCard(mix.title, mix.seed.artist, mix.seed.artworkUrl) { play { viewModel.playMix(mix) } }
            }, "mixes")
            tvBrowseRow("Jump back in", feed.jumpBackIn.mapIndexed { index, track ->
                TvBrowseCard(track.name, track.artist.displayName, track.artworkUrl) {
                    play { viewModel.playRecentQueue(feed.jumpBackIn, index) }
                }
            }, "jump_back_in")
            tvBrowseRow("Heavy rotation", feed.heavyRotation.mapIndexed { index, track ->
                TvBrowseCard(track.name, track.artist, track.artworkUrl) {
                    play { viewModel.playGeneratedQueue(feed.heavyRotation, index) }
                }
            }, "heavy_rotation")
            listOf("Quick picks" to feed.quickPicks, "Charts" to feed.charts,
                "Fresh finds" to feed.freshFinds, "Liked on YouTube" to feed.ytLikedSongs,
                "Recently played" to feed.ytRecentSongs).forEach { (title, tracks) ->
                tvBrowseRow(title, tvTrackCards(tracks) { index ->
                    play { viewModel.playTracksQueue(tracks, index, title) }
                }, "songs:$title")
            }
            feed.becauseYouListenTo?.let { section ->
                tvBrowseRow(section.title, tvTrackCards(section.items) { index ->
                    play { viewModel.playTracksQueue(section.items, index, section.title) }
                }, "because")
            }
            tvBrowseRow("New releases", feed.newReleases.map { album ->
                TvBrowseCard(album.title, album.author, album.artworkUrl) {
                    onNavigate(Screen.FeedPlaylistDetail.createRoute(album.id))
                }
            }, "new_releases")
            tvBrowseRow("For you", feed.ytSuggestedPlaylists.map { playlist ->
                TvBrowseCard(playlist.title, playlist.author, playlist.artworkUrl) {
                    onNavigate(Screen.FeedPlaylistDetail.createRoute(playlist.id))
                }
            }, "suggested_playlists")
            tvBrowseRow("Recent albums", feed.recentAlbums.map { album ->
                TvBrowseCard(album.title, album.artist, album.artworkUrl) {
                    onNavigate(Screen.AlbumDetail.createRoute(album.title, album.artist, album.browseId))
                }
            }, "recent_albums")
            tvBrowseRow("Top artists", feed.topArtists.map { artist ->
                TvBrowseCard(artist.name, artwork = artist.artworkUrl) {
                    onNavigate(Screen.ArtistDetail.createRoute(artist.name, artist.browseId))
                }
            }, "top_artists")
            feed.spotlight?.let { spotlight ->
                tvBrowseRow("Artist spotlight", (listOf(spotlight) + spotlight.more).map { artist ->
                    TvBrowseCard(artist.artistName, artist.description, artist.artworkUrl) {
                        onNavigate(Screen.ArtistDetail.createRoute(artist.artistName, artist.browseId))
                    }
                }, "spotlight")
            }
            tvBrowseRow("Genres", genres.map { genre ->
                TvBrowseCard(genre) { play { viewModel.playDiscoveryQuery(genre, genre) } }
            }, "genres")
            tvBrowseRow(feed.podcastShelfTitle ?: "Podcasts", feed.podcastShows.map { show ->
                TvBrowseCard(show.title, show.publisher, show.artworkUrl) {
                    onNavigate(Screen.PodcastShow.createRoute(show.showId))
                }
            }, "podcasts")
            tvBrowseRow("Friends", feed.friends.map { friend ->
                TvBrowseCard(friend.name) { onNavigate(Screen.FriendProfile.createRoute(friend.name)) }
            }, "friends")
        }
        val shelves = if (state.isChipActive) state.chipShelves else feed.nativeShelves + state.pagedShelves
        shelves.forEachIndexed { index, shelf ->
            tvBrowseRow(shelf.title, tvHomeShelfCards(shelf, viewModel, onNavigate), "native:$index:${shelf.title}")
        }
        if (!state.isLoading && !state.isChipLoading && !feed.hasContent && shelves.isEmpty()) {
            item(key = "empty") { TvMessage("No music yet. Search for a song or connect your account in Settings.", viewModel::refresh) }
        }
        if (state.isLoadingMore) item(key = "paging") { TvMessage("Loading more…") }
        if (state.defaultContinuationToken != null || state.chipContinuationToken != null) {
            item(key = "more") { TvButton("Load more", viewModel::loadMoreHomeShelves) }
        }
    }
}

internal fun tvTrackCards(tracks: List<YouTubeMusicTrack>, onPlay: (Int) -> Unit): List<TvBrowseCard> =
    tracks.mapIndexed { index, track -> TvBrowseCard(track.title, track.artist, track.artworkUrl) { onPlay(index) } }

internal fun tvHomeShelfCards(shelf: HomeShelf, viewModel: FeedViewModel, onNavigate: (String) -> Unit): List<TvBrowseCard> {
    val songs = shelf.items.filterIsInstance<HomeShelfItem.Track>().map { it.track }
    val episodes = shelf.items.filterIsInstance<HomeShelfItem.PodcastEpisode>()
    return shelf.items.map { item ->
        when (item) {
            is HomeShelfItem.Track -> TvBrowseCard(item.track.title, item.track.artist, item.track.artworkUrl) {
                viewModel.playTracksQueue(songs, songs.indexOf(item.track).coerceAtLeast(0), shelf.title)
                onNavigate("tv_player")
            }
            is HomeShelfItem.Playlist -> TvBrowseCard(item.playlist.title, item.playlist.author, item.playlist.artworkUrl) {
                onNavigate(Screen.FeedPlaylistDetail.createRoute(item.playlist.id))
            }
            is HomeShelfItem.PodcastEpisode -> TvBrowseCard(item.title, item.showName, item.artworkUrl) {
                viewModel.playPodcastEpisode(item, episodes, shelf.title)
                onNavigate("tv_player")
            }
            is HomeShelfItem.PodcastShow -> TvBrowseCard(item.title, item.author, item.artworkUrl) {
                onNavigate(Screen.PodcastShow.createRoute(item.browseId))
            }
        }
    }
}

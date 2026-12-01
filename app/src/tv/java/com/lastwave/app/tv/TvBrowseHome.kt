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
import com.lastwave.app.playback.PlayableTrack
import com.lastwave.app.playback.toPlayableTrack
import com.lastwave.app.ui.feed.FeedViewModel
import com.lastwave.app.ui.navigation.Screen

internal data class TvBrowseCard(
    val title: String,
    val subtitle: String? = null,
    val artwork: String? = null,
    val playable: PlayableTrack? = null,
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
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        TvCard(card.title, card.subtitle, card.artwork, card.action, Modifier.width(180.dp))
                        card.playable?.let { TvTrackActionsButton(it) }
                    }
                }
            }
        }
    }
}

private data class TvHomeRow(val title: String, val cards: List<TvBrowseCard>, val id: String)

@Composable
fun TvHomeScreen(onNavigate: (String) -> Unit, viewModel: FeedViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val discovery by viewModel.discoveryTracks.collectAsStateWithLifecycle()
    val previews by viewModel.previewQueues.collectAsStateWithLifecycle()
    val genres by viewModel.topGenres.collectAsStateWithLifecycle()
    val feed = state.feedData
    LaunchedEffect(Unit) { viewModel.onVisible() }
    fun play(action: () -> Unit) { action(); onNavigate("tv_player") }

    val hidden by viewModel.hiddenHomeSections.collectAsStateWithLifecycle()
    val hiddenYt by viewModel.ytMusicHiddenSections.collectAsStateWithLifecycle()
    val order by viewModel.homeSectionsOrder.collectAsStateWithLifecycle()
    val ytOrder by viewModel.ytMusicSectionsOrder.collectAsStateWithLifecycle()
    val pinned by viewModel.pinnedHomeSections.collectAsStateWithLifecycle()
    val podcastsEnabled by viewModel.podcastsEnabled.collectAsStateWithLifecycle()
    val rows = mutableListOf<TvHomeRow>()
    fun addRow(title: String, cards: List<TvBrowseCard>, id: String) {
        val hiddenNative = id.startsWith("yt:") && hiddenYt.any { it.removePrefix("yt:").equals(title, true) }
        if (cards.isNotEmpty() && id !in hidden && !hiddenNative &&
            (podcastsEnabled || (id != "podcast_shelf" && !title.contains("podcast", true)))) {
            rows += TvHomeRow(title, cards, id)
        }
    }
    if (!state.isChipActive) {
        addRow("Speed Dial", feed.quickTiles.map { tile ->
            TvBrowseCard(tile.title, tile.subtitle, tile.artworkUrl) {
                when {
                    tile.collection == "radio" -> onNavigate(Screen.Discover.route)
                    tile.collection == "mix" -> onNavigate(Screen.Create.route)
                    tile.collection == "my_mix" -> play {
                        if (tile.playlistId != null) viewModel.playPlaylistById(tile.playlistId, tile.title)
                        else viewModel.playInfiniteRadio()
                    }
                    tile.collection == "discover_mix" -> viewModel.openDiscoverMixPlaylist(tile) {
                        onNavigate(Screen.FeedPlaylistDetail.createRoute(it))
                    }
                    tile.collection == "yt_liked" -> onNavigate(Screen.FeedPlaylistDetail.createRoute("yt_liked"))
                    tile.collection == "yt_recent" -> onNavigate(Screen.FeedPlaylistDetail.createRoute("yt_recent"))
                    tile.collection == "new_releases" -> onNavigate(Screen.NewReleases.route)
                    tile.localPlaylistId != null -> onNavigate(Screen.PlaylistDetail.createRoute(tile.localPlaylistId))
                    tile.playlistId != null -> onNavigate(Screen.FeedPlaylistDetail.createRoute(tile.playlistId))
                    tile.title.equals("My Mix", true) -> play { viewModel.playMyMix(tile) }
                    tile.title.equals("Discover Mix", true) -> viewModel.openDiscoverMixPlaylist(tile) {
                        onNavigate(Screen.FeedPlaylistDetail.createRoute(it))
                    }
                    else -> play { viewModel.handleQuickTileClick(tile) }
                }
            }
        }, "quick_tiles")
        addRow("Your queues", previews.map { queue ->
            TvBrowseCard(queue.title) { play { viewModel.playPreviewQueue(queue) } }
        }, "preview_queues")
        addRow("Discover", discovery.mapIndexed { index, track ->
            TvBrowseCard(track.name, track.artist, track.artworkUrl, track.toPlayableTrack()) {
                play { viewModel.playGeneratedQueue(discovery, index, "Discover") }
            }
        }, "discover_new_music")
        addRow("Your mixes", feed.mixes.map { mix ->
            TvBrowseCard(mix.title, mix.seed.artist, mix.seed.artworkUrl) { play { viewModel.playMix(mix) } }
        }, "mixed_for_you")
        addRow("Jump back in", feed.jumpBackIn.mapIndexed { index, track ->
            TvBrowseCard(track.name, track.artist.displayName, track.artworkUrl) {
                play { viewModel.playRecentQueue(feed.jumpBackIn, index) }
            }
        }, "jump_back_in")
        addRow("Heavy rotation", feed.heavyRotation.mapIndexed { index, track ->
            TvBrowseCard(track.name, track.artist, track.artworkUrl, track.toPlayableTrack()) {
                play { viewModel.playGeneratedQueue(feed.heavyRotation, index) }
            }
        }, "heavy_rotation")
        listOf("Quick picks" to feed.quickPicks, "Charts" to feed.charts,
            "Fresh finds" to feed.freshFinds, "Liked on YouTube" to feed.ytLikedSongs,
            "Recently played" to feed.ytRecentSongs).forEach { (title, tracks) ->
            addRow(title, tvTrackCards(tracks) { index ->
                play { viewModel.playTracksQueue(tracks, index, title) }
            }, when (title) {
                "Quick picks" -> "quick_picks"
                "Charts" -> "trending_charts"
                "Fresh finds" -> "fresh_finds"
                else -> "songs:$title"
            })
        }
        feed.becauseYouListenTo?.let { section ->
            addRow(section.title, tvTrackCards(section.items) { index ->
                play { viewModel.playTracksQueue(section.items, index, section.title) }
            }, "because_you_listen_to")
        }
        addRow("New releases", feed.newReleases.map { album ->
            TvBrowseCard(album.title, album.author, album.artworkUrl) {
                onNavigate(Screen.FeedPlaylistDetail.createRoute(album.id))
            }
        }, "new_releases")
        addRow("For you", feed.ytSuggestedPlaylists.map { playlist ->
            TvBrowseCard(playlist.title, playlist.author, playlist.artworkUrl) {
                onNavigate(Screen.FeedPlaylistDetail.createRoute(playlist.id))
            }
        }, "suggested_playlists")
        addRow("Recent albums", feed.recentAlbums.map { album ->
            TvBrowseCard(album.title, album.artist, album.artworkUrl) {
                onNavigate(Screen.AlbumDetail.createRoute(album.title, album.artist, album.browseId))
            }
        }, "albums_in_rotation")
        addRow("Top artists", feed.topArtists.map { artist ->
            TvBrowseCard(artist.name, artwork = artist.artworkUrl) {
                onNavigate(Screen.ArtistDetail.createRoute(artist.name, artist.browseId))
            }
        }, "top_artists")
        feed.spotlight?.let { spotlight ->
            addRow("Artist spotlight", (listOf(spotlight) + spotlight.more).map { artist ->
                TvBrowseCard(artist.artistName, artist.description, artist.artworkUrl) {
                    onNavigate(Screen.ArtistDetail.createRoute(artist.artistName, artist.browseId))
                }
            }, "spotlight_hero")
        }
        addRow("Genres", genres.map { genre ->
            TvBrowseCard(genre) { play { viewModel.playDiscoveryQuery(genre, genre) } }
        }, "genres")
        addRow(feed.podcastShelfTitle ?: "Podcasts", feed.podcastShows.map { show ->
            TvBrowseCard(show.title, show.publisher, show.artworkUrl) {
                onNavigate(Screen.PodcastShow.createRoute(show.showId))
            }
        }, "podcast_shelf")
        addRow("Friends", feed.friends.map { friend ->
            TvBrowseCard(friend.displayName, artwork = friend.avatarUrl) { onNavigate(Screen.FriendProfile.createRoute(friend.name)) }
        }, "friends_activity")
    }
    val shelves = if (state.isChipActive) state.chipShelves else feed.nativeShelves + state.pagedShelves
    shelves.forEach { shelf ->
        addRow(shelf.title, tvHomeShelfCards(shelf, viewModel, onNavigate), "yt:${shelf.title}")
    }
    val sectionOrder = (order + ytOrder.map { if (it.startsWith("yt:")) it else "yt:$it" }).distinct()
    val orderedRows = rows.sortedWith(compareBy<TvHomeRow>(
        { if (it.id in pinned) 0 else 1 },
        { sectionOrder.indexOf(it.id).let { index -> if (index < 0) Int.MAX_VALUE else index } },
    ))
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
                    item { TvButton("Infinite radio", { play { viewModel.playInfiniteRadio() } }) }
                    item { TvButton("Moods & Genres", { onNavigate(com.lastwave.app.ui.moods.MoodsRoutes.GROUPS) }) }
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
        orderedRows.forEachIndexed { index, row ->
            tvBrowseRow(row.title, row.cards, "${row.id}:$index")
        }
        if (!state.isLoading && !state.isChipLoading && !feed.hasContent && orderedRows.isEmpty()) {
            item(key = "empty") { TvMessage("No music yet. Search for a song or connect your account in Settings.", viewModel::refresh) }
        }
        if (state.isLoadingMore) item(key = "paging") { TvMessage("Loading more…") }
        if (state.defaultContinuationToken != null || state.chipContinuationToken != null) {
            item(key = "more") { TvButton("Load more", viewModel::loadMoreHomeShelves) }
        }
    }
}

internal fun tvTrackCards(tracks: List<YouTubeMusicTrack>, onPlay: (Int) -> Unit): List<TvBrowseCard> =
    tracks.mapIndexed { index, track -> TvBrowseCard(track.title, track.artist, track.artworkUrl, track.toPlayableTrack()) { onPlay(index) } }

internal fun tvHomeShelfCards(shelf: HomeShelf, viewModel: FeedViewModel, onNavigate: (String) -> Unit): List<TvBrowseCard> {
    val songs = shelf.items.filterIsInstance<HomeShelfItem.Track>().map { it.track }
    val episodes = shelf.items.filterIsInstance<HomeShelfItem.PodcastEpisode>()
    return shelf.items.map { item ->
        when (item) {
            is HomeShelfItem.Track -> TvBrowseCard(item.track.title, item.track.artist, item.track.artworkUrl, item.track.toPlayableTrack()) {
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

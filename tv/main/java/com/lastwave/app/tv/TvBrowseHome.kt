package com.lastwave.app.tv

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lastwave.app.data.music.HomeShelf
import com.lastwave.app.data.music.HomeShelfItem
import com.lastwave.app.data.music.YouTubeMusicTrack
import com.lastwave.app.playback.toPlayableTrack
import com.lastwave.app.ui.feed.FeedViewModel
import com.lastwave.app.ui.navigation.Screen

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
    // The state also changes while more is loading; the cards are rebuilt only when what they show does.
    val orderedRows = remember(
        feed, discovery, previews, genres, hidden, hiddenYt, order, ytOrder, pinned, podcastsEnabled,
        state.isChipActive, state.chipShelves, state.pagedShelves,
    ) {
        val rows = mutableListOf<TvHomeRow>()
        fun addRow(title: String, cards: List<TvBrowseCard>, id: String, style: TvRowStyle = TvRowStyle.COVERS) {
            val hiddenNative = id.startsWith("yt:") && hiddenYt.any { it.removePrefix("yt:").equals(title, true) }
            if (cards.isNotEmpty() && id !in hidden && !hiddenNative &&
                (podcastsEnabled || (id != "podcast_shelf" && !title.contains("podcast", true)))) {
                rows += TvHomeRow(title, cards, id, style)
            }
        }
        if (!state.isChipActive) {
            addRow("Speed Dial", feed.quickTiles.map { tile ->
                TvBrowseCard(tile.title, tile.subtitle, tile.artworkUrl) {
                    when {
                        tile.collection == "radio" -> onNavigate(Screen.Discover.route)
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
            }, "quick_tiles", TvRowStyle.TILES)
            addRow("Your queues", previews.map { queue ->
                TvBrowseCard(queue.title, "${queue.tracks.size} songs", queue.artworkUrl ?: queue.tracks.firstOrNull()?.artworkUrl) { play { viewModel.playPreviewQueue(queue) } }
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
            }, "heavy_rotation", TvRowStyle.SONGS)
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
                }, if (title == "Quick picks" || title == "Charts") TvRowStyle.SONGS else TvRowStyle.COVERS)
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
            }, "top_artists", TvRowStyle.CIRCLES)
            feed.spotlight?.let { spotlight ->
                addRow("Artist spotlight", (listOf(spotlight) + spotlight.more).map { artist ->
                    TvBrowseCard(artist.artistName, artist.description, artist.artworkUrl) {
                        onNavigate(Screen.ArtistDetail.createRoute(artist.artistName, artist.browseId))
                    }
                }, "spotlight_hero", TvRowStyle.CIRCLES)
            }
            addRow("Genres", genres.map { genre ->
                TvBrowseCard(genre) { play { viewModel.playDiscoveryQuery(genre, genre) } }
            }, "genres", TvRowStyle.TILES)
            addRow(feed.podcastShelfTitle ?: "Podcasts", feed.podcastShows.map { show ->
                TvBrowseCard(show.title, show.publisher, show.artworkUrl) {
                    onNavigate(Screen.PodcastShow.createRoute(show.showId))
                }
            }, "podcast_shelf")
        }
        val shelves = if (state.isChipActive) state.chipShelves else feed.nativeShelves + state.pagedShelves
        shelves.forEach { shelf ->
            addRow(shelf.title, tvHomeShelfCards(shelf, viewModel, onNavigate), "yt:${shelf.title}", tvShelfStyle(shelf))
        }
        val sectionOrder = (order + ytOrder.map { if (it.startsWith("yt:")) it else "yt:$it" }).distinct()
        rows.sortedWith(compareBy<TvHomeRow>(
            { if (it.id in pinned) 0 else 1 },
            { sectionOrder.indexOf(it.id).let { index -> if (index < 0) Int.MAX_VALUE else index } },
        ))
    }
    val loading = state.isLoading || state.isChipLoading
    TvHomeLayout(
        rows = orderedRows,
        chips = state.homeChips,
        selectedChip = state.selectedChip.takeIf { state.isChipActive },
        status = when {
            !loading && !feed.hasContent && orderedRows.isEmpty() -> "No music yet. Search for a song, or connect your account in Settings."
            !loading && state.isChipActive && orderedRows.isEmpty() -> "Nothing here right now."
            else -> null
        },
        error = state.error,
        loading = (loading && orderedRows.isEmpty()) || state.isLoadingMore,
        onChip = { viewModel.onHomeChipSelected(it) },
        onRadio = { play { viewModel.playInfiniteRadio() } },
        onRefresh = { viewModel.refresh() },
        onMore = if (state.defaultContinuationToken != null || state.chipContinuationToken != null) ({ viewModel.loadMoreHomeShelves() }) else null,
    )
}

/** Shelves made only of songs read better as a list than as a row of covers. */
internal fun tvShelfStyle(shelf: HomeShelf): TvRowStyle =
    if (shelf.items.size > 3 && shelf.items.all { it is HomeShelfItem.Track }) TvRowStyle.SONGS else TvRowStyle.COVERS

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

@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package com.lastwave.app.tv

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lastwave.app.data.generate.GeneratedTrack
import com.lastwave.app.playback.PlayableTrack
import com.lastwave.app.playback.toPlayableTrack
import com.lastwave.app.ui.discover.DiscoverViewModel
import com.lastwave.app.ui.genres.GENRE_PERIODS
import com.lastwave.app.ui.genres.GenreDetailSort
import com.lastwave.app.ui.genres.GenresViewModel
import com.lastwave.app.ui.navigation.Screen
import com.lastwave.app.ui.newreleases.NewReleasesViewModel
import com.lastwave.app.ui.player.LocalMusicPlayer

@Composable
internal fun TvDiscoverScreen(onNavigate: (String) -> Unit, viewModel: DiscoverViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val player = LocalMusicPlayer.current
    val queue = remember(state.tracks) { state.tracks.map { it.toPlayableTrack() } }
    val play: (Int) -> Unit = { index ->
        player.playDiscoverQueue(queue, index)
        onNavigate("tv_player")
    }
    LazyColumn(Modifier.fillMaxSize().focusRestorer(), verticalArrangement = Arrangement.spacedBy(16.dp), contentPadding = PaddingValues(8.dp)) {
        item("title") { TvHeading("Discover") }
        item("actions") { FeatureActions("Refresh" to viewModel::refresh, "Surprise me" to viewModel::surpriseMe) }
        if (queue.isNotEmpty()) item("queue_actions") {
            FeatureActions("Play all" to { play(0) }, "Save as playlist" to viewModel::saveAsPlaylist)
        }
        if (state.isLoading || state.isRefreshing) item("loading") { TvMessage("Loading recommendations…") }
        state.error?.let { error -> item("error") { TvMessage(error, viewModel::loadInitial) } }
        if (!state.isLoading && state.tracks.isEmpty() && state.error == null) item("empty") { TvMessage("No recommendations yet.", viewModel::refresh) }
        featureTracks(state.tracks, "discover", play)
        if (state.isLoadingMore) item("paging") { TvMessage("Loading more recommendations…") }
        if (!state.endReached && !state.isLoading && !state.isLoadingMore && state.tracks.isNotEmpty()) {
            item("more") { TvButton("More recommendations", viewModel::loadMore) }
        }
    }
    state.saveResultMessage?.let { TvNoticeDialog(it, viewModel::dismissSaveResult) }
}

@Composable
internal fun TvGenresScreen(onNavigate: (String) -> Unit, viewModel: GenresViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val player = LocalMusicPlayer.current
    val genre = state.detailGenre
    BackHandler(genre != null) { viewModel.closeDetail() }
    LaunchedEffect(state.navigateToPlaylist) {
        if (state.navigateToPlaylist) {
            viewModel.consumeNavigateToPlaylist()
            onNavigate(Screen.Playlist.route)
        }
    }
    LazyColumn(Modifier.fillMaxSize().focusRestorer(), verticalArrangement = Arrangement.spacedBy(16.dp), contentPadding = PaddingValues(8.dp)) {
        item("title") { TvHeading(genre ?: "Your genres") }
        if (genre == null) {
            item("periods") {
                FeatureChoices(GENRE_PERIODS.map { it.first }, state.period, viewModel::setPeriod) { period ->
                    GENRE_PERIODS.first { it.first == period }.second
                }
            }
            if (state.isLoading) item("loading") { TvMessage("Loading your genre profile…") }
            if (!state.isLoading && state.stats.isEmpty()) item("empty") { TvMessage("No genres for this period. Try another period or listen to more music.") }
            itemsIndexed(state.stats, key = { index, stat -> "$index:${stat.name}" }) { _, stat ->
                TvButton("${stat.name} · ${stat.count}", { viewModel.openDetail(stat.name) }, Modifier.fillMaxWidth())
            }
        } else {
            item("back") { TvButton("Back to genres", viewModel::closeDetail) }
            if (!state.detailLoading) item("actions") {
                FeatureActions(
                    "Start mix" to { viewModel.startMix(genre) },
                    (if (state.isDiscoverMode) "Your tracks" else "Discover more") to {
                        if (state.isDiscoverMode) viewModel.showYourTracks() else viewModel.discoverMore(genre)
                    },
                    "Save genre playlist" to { viewModel.exploreGenre(genre) },
                )
            }
            item("sort") {
                FeatureChoices(GenreDetailSort.entries, state.detailSort, viewModel::setDetailSort) {
                    it.name.lowercase().replaceFirstChar(Char::uppercase)
                }
            }
            if (state.detailLoading) item("loading") { TvMessage("Loading $genre tracks…") }
            if (!state.detailLoading && state.detailTracks.isEmpty()) item("empty") {
                TvMessage("No tracks found.") { viewModel.loadDetailPage(reset = true) }
            }
            featureTracks(state.detailTracks, "genre") { index ->
                player.playQueue(state.detailTracks.map { it.toPlayableTrack() }, startIndex = index, sourceLabel = genre)
                onNavigate("tv_player")
            }
            if (state.detailHasMore && !state.detailLoading && !state.isDiscoverMode && state.detailTracks.isNotEmpty()) {
                item("more") { TvButton("More tracks", { viewModel.loadDetailPage() }) }
            }
        }
        state.error?.let { error -> item("error") {
            TvMessage(error)
            TvButton("Dismiss", viewModel::dismissError)
        } }
    }
}

@Composable
internal fun TvNewReleasesScreen(onNavigate: (String) -> Unit, viewModel: NewReleasesViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LazyColumn(Modifier.fillMaxSize().focusRestorer(), verticalArrangement = Arrangement.spacedBy(16.dp), contentPadding = PaddingValues(8.dp)) {
        item("title") { TvHeading("New releases") }
        item("refresh") { TvButton("Refresh", viewModel::refresh) }
        if (state.tracks.isNotEmpty()) item("actions") {
            FeatureActions(
                "Play all" to { viewModel.playAll(); onNavigate("tv_player") },
                "Shuffle all" to { viewModel.shuffle(); onNavigate("tv_player") },
            )
        }
        if (state.isLoading || state.isRefreshing) item("loading") { TvMessage("Loading new releases…") }
        state.error?.let { error -> item("error") { TvMessage(error, viewModel::refresh) } }
        if (!state.isLoading && state.tracks.isEmpty() && state.error == null) item("empty") { TvMessage("No new releases available.", viewModel::refresh) }
        itemsIndexed(state.tracks, key = { index, track -> "$index:${track.videoId}" }) { index, track ->
            val playable = PlayableTrack(
                title = track.title, artist = track.artist, album = track.album, artworkUrl = track.artworkUrl,
                videoId = track.videoId.takeIf(String::isNotBlank), durationMs = track.durationSeconds?.takeIf { it > 0 }?.times(1_000L),
            )
            TvTrackRow(track.title, track.artist, track.artworkUrl, {
                viewModel.playTrack(index)
                onNavigate("tv_player")
            }, trailing = { TvTrackActionsButton(playable) })
        }
        if (state.isLoadingMore) item("paging") { TvMessage("Loading more releases…") }
        if (!state.endReached && !state.isLoading && !state.isLoadingMore && state.tracks.isNotEmpty()) {
            item("more") { TvButton("More releases", viewModel::loadMore) }
        }
    }
}

private fun LazyListScope.featureTracks(tracks: List<GeneratedTrack>, prefix: String, play: (Int) -> Unit) {
    itemsIndexed(tracks, key = { index, track -> "$prefix:$index:${track.key}" }) { index, track ->
        TvTrackRow(track.name, track.artist, track.artworkUrl, { play(index) }, trailing = { TvTrackActionsButton(track.toPlayableTrack()) })
    }
}

@Composable
private fun FeatureActions(vararg actions: Pair<String, () -> Unit>) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(4.dp)) {
        itemsIndexed(actions.toList()) { _, action -> TvButton(action.first, action.second) }
    }
}

@Composable
private fun <T> FeatureChoices(options: List<T>, selected: T, select: (T) -> Unit, label: @Composable (T) -> String) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(4.dp)) {
        itemsIndexed(options) { _, option ->
            val text = label(option)
            TvButton(if (selected == option) "Selected: $text" else text, { select(option) })
        }
    }
}

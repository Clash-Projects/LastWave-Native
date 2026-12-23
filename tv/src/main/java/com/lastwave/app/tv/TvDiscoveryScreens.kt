@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package com.lastwave.app.tv

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Mood
import androidx.compose.material.icons.rounded.Podcasts
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lastwave.app.ui.feed.FeedViewModel
import com.lastwave.app.ui.moods.MoodsCategoryViewModel
import com.lastwave.app.ui.moods.MoodsRoutes
import com.lastwave.app.ui.moods.MoodsViewModel
import com.lastwave.app.ui.navigation.Screen
import com.lastwave.app.ui.podcast.PodcastShowViewModel
import com.lastwave.app.ui.podcast.PodcastsViewModel
import kotlinx.coroutines.delay

@Composable
internal fun TvMoodsScreen(onNavigate: (String) -> Unit, viewModel: MoodsViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LazyColumn(
        Modifier.fillMaxSize().focusRestorer(),
        verticalArrangement = Arrangement.spacedBy(24.dp),
        contentPadding = PaddingValues(start = 4.dp, end = 4.dp, bottom = 40.dp),
    ) {
        item(key = "title") { TvHeading("Moods & Genres") }
        if (state.isLoading) item(key = "loading") { TvLoading("Loading moods", TvLoadingShape.SHELVES) }
        if (state.failed) item(key = "error") { TvEmptyPage(Icons.Rounded.CloudOff, "Moods could not be loaded", action = "Try again", onAction = viewModel::refresh) }
        if (!state.isLoading && !state.failed && state.groups.isEmpty()) item(key = "empty") { TvEmptyPage(Icons.Rounded.Mood, "No moods right now", action = "Try again", onAction = viewModel::refresh) }
        state.groups.forEachIndexed { index, group ->
            tvBrowseRow(group.title, group.tiles.map { tile ->
                TvBrowseCard(tile.label) { onNavigate(MoodsRoutes.category(tile)) }
            }, "mood:$index:${group.title}", TvRowStyle.TILES)
        }
    }
}

@Composable
internal fun TvMoodCategoryScreen(
    onNavigate: (String) -> Unit,
    viewModel: MoodsCategoryViewModel = hiltViewModel(),
    feedViewModel: FeedViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LazyColumn(
        Modifier.fillMaxSize().focusRestorer(),
        verticalArrangement = Arrangement.spacedBy(24.dp),
        contentPadding = PaddingValues(start = 4.dp, end = 4.dp, bottom = 40.dp),
    ) {
        item(key = "title") { TvHeading(state.category?.title?.ifBlank { viewModel.fallbackTitle } ?: viewModel.fallbackTitle) }
        if (state.isLoading) item(key = "loading") { TvLoading("Loading playlists", TvLoadingShape.SHELVES) }
        if (state.failed) item(key = "error") { TvEmptyPage(Icons.Rounded.CloudOff, "This mood could not be loaded", action = "Try again", onAction = viewModel::refresh) }
        if (!state.isLoading && !state.failed && state.category?.shelves.isNullOrEmpty()) {
            item(key = "empty") { TvEmptyPage(Icons.Rounded.Mood, "No playlists for this mood", action = "Try again", onAction = viewModel::refresh) }
        }
        state.category?.shelves?.forEachIndexed { index, shelf ->
            tvBrowseRow(shelf.title, tvHomeShelfCards(shelf, feedViewModel, onNavigate), "category:$index:${shelf.title}", tvShelfStyle(shelf))
        }
    }
}

@Composable
fun TvPodcastsScreen(onNavigate: (String) -> Unit, viewModel: PodcastsViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    if (!state.enabled) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            TvEmptyPage(Icons.Rounded.Podcasts, "Podcasts are turned off", action = "Open settings", onAction = { onNavigate(Screen.Settings.route) })
        }
        return
    }
    // A search starts a moment after the last letter; only then can it have found nothing.
    var settled by remember(state.query) { mutableStateOf(false) }
    LaunchedEffect(state.query) { delay(800); settled = true }
    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.fillMaxSize().focusRestorer(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(start = 4.dp, end = 4.dp, bottom = 40.dp),
        ) {
            item(key = "title") { TvHeading("Podcasts") }
            item(key = "search") {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    TvTextField(state.query, viewModel::onQueryChange, "Search podcasts", Modifier.weight(1f), Icons.Rounded.Search, action = ImeAction.Search)
                    TvIconButton(Icons.Rounded.Refresh, "Refresh", viewModel::refresh, size = 56.dp, filled = true)
                }
            }
            // What is on screen stays while new results or shelves load.
            if (state.query.isBlank() && state.isLoading && state.shelves.isEmpty()) item(key = "loading") { TvLoading("Loading podcasts", TvLoadingShape.SHELVES) }
            if (state.query.isNotBlank() && state.isSearching && state.searchResults.isEmpty()) item(key = "searching") { TvLoading("Searching") }
            state.error?.let { error -> item(key = "error") { TvEmptyPage(Icons.Rounded.CloudOff, error, action = "Try again", onAction = viewModel::refresh) } }
            if (state.query.isNotBlank()) {
                if (settled && !state.isSearching && state.searchResults.isEmpty()) item(key = "no_results") { TvEmptyPage(Icons.Rounded.Podcasts, "No episodes found") }
                itemsIndexed(state.searchResults, key = { index, _ -> index }, contentType = { _, _ -> "episode" }) { _, episode ->
                    TvTrackRow(episode.title, episode.showTitle, episode.artworkUrl, {
                        viewModel.playEpisode(episode, state.searchResults)
                        onNavigate("tv_player")
                    }, trailing = {
                        episode.showId?.let { id -> TvButton("Show", { onNavigate(Screen.PodcastShow.createRoute(id)) }) }
                    })
                }
            } else {
                state.shelves.forEachIndexed { index, shelf ->
                    tvBrowseRow(shelf.title, shelf.shows.map { show ->
                        TvBrowseCard(show.title, show.publisher, show.artworkUrl) {
                            onNavigate(Screen.PodcastShow.createRoute(show.showId))
                        }
                    } + shelf.episodes.map { episode ->
                        TvBrowseCard(episode.title, episode.showTitle, episode.artworkUrl) {
                            viewModel.playEpisode(episode, shelf.episodes)
                            onNavigate("tv_player")
                        }
                    }, "podcasts:$index:${shelf.title}")
                }
            }
        }
    }
}

@Composable
fun TvPodcastShowScreen(showId: String, onNavigate: (String) -> Unit, viewModel: PodcastShowViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(showId) { viewModel.load(showId) }
    LazyColumn(
        Modifier.fillMaxSize().focusRestorer(),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        contentPadding = PaddingValues(start = 4.dp, end = 4.dp, bottom = 40.dp),
    ) {
        item(key = "title") { TvHeading(state.show?.title ?: "Podcast") }
        if (state.isLoading && state.episodes.isEmpty()) item(key = "loading") { TvLoading("Loading episodes") }
        state.error?.let { error -> item(key = "error") { TvEmptyPage(Icons.Rounded.CloudOff, error, action = "Try again") { viewModel.load(showId, true) } } }
        if (!state.isLoading && state.error == null && state.episodes.isEmpty()) item(key = "empty") { TvEmptyPage(Icons.Rounded.Podcasts, "No episodes yet") }
        itemsIndexed(state.episodes, key = { index, _ -> index }, contentType = { _, _ -> "episode" }) { _, episode ->
            val progress = state.progress[episode.videoId]
            val subtitle = when {
                progress?.completed == true -> "Played"
                progress != null && progress.positionMs > 0L -> "Resume at ${progress.positionMs / 60_000} min"
                else -> episode.publishedLabel ?: episode.showTitle
            }
            TvTrackRow(episode.title, subtitle, episode.artworkUrl, {
                viewModel.playEpisode(episode)
                onNavigate("tv_player")
            })
        }
        if (state.isLoadingMore) item(key = "paging") { TvLoading("Loading more episodes", TvLoadingShape.LINE) }
        if (state.hasMore) item(key = "more") { TvButton("More episodes", viewModel::loadMore) }
    }
}

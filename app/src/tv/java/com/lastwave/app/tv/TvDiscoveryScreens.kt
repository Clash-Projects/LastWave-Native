@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package com.lastwave.app.tv

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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

@Composable
internal fun TvMoodsScreen(onNavigate: (String) -> Unit, viewModel: MoodsViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LazyColumn(
        Modifier.fillMaxSize().focusRestorer(),
        verticalArrangement = Arrangement.spacedBy(24.dp),
        contentPadding = PaddingValues(start = 4.dp, end = 4.dp, bottom = 40.dp),
    ) {
        item(key = "title") { TvHeading("Moods & Genres") }
        item(key = "refresh") { TvButton("Refresh", viewModel::refresh) }
        if (state.isLoading) item(key = "loading") { TvLoading("Loading moods", TvLoadingShape.SHELVES) }
        if (state.failed) item(key = "error") { TvMessage("Couldn't load moods.", viewModel::refresh) }
        if (!state.isLoading && !state.failed && state.groups.isEmpty()) item(key = "empty") { TvMessage("No moods available.", viewModel::refresh) }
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
        if (state.failed) item(key = "error") { TvMessage("Couldn't load this mood.", viewModel::refresh) }
        if (!state.isLoading && !state.failed && state.category?.shelves.isNullOrEmpty()) {
            item(key = "empty") { TvMessage("No playlists available for this mood.", viewModel::refresh) }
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
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            TvHeading("Podcasts")
            TvMessage("Podcasts are turned off.")
            TvButton("Open settings", { onNavigate(Screen.Settings.route) })
        }
        return
    }
    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.fillMaxSize().focusRestorer(),
            verticalArrangement = Arrangement.spacedBy(24.dp),
            contentPadding = PaddingValues(start = 4.dp, end = 4.dp, bottom = 40.dp),
        ) {
            item(key = "title") { TvHeading("Podcasts") }
            item(key = "search") {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    TvTextField(state.query, viewModel::onQueryChange, "Search podcasts", Modifier.weight(1f), Icons.Rounded.Search, action = ImeAction.Search)
                    TvIconButton(Icons.Rounded.Refresh, "Refresh", viewModel::refresh, size = 56.dp, filled = true)
                }
            }
            if (state.isLoading || state.isSearching) item(key = "loading") { TvLoading("Loading podcasts", TvLoadingShape.SHELVES) }
            state.error?.let { error -> item(key = "error") { TvMessage(error, viewModel::refresh) } }
            if (state.query.isNotBlank()) {
                if (!state.isSearching && state.searchResults.isEmpty()) item(key = "no_results") { TvMessage("No episodes found.") }
                itemsIndexed(state.searchResults, key = { index, episode -> "search:$index:${episode.videoId}" }) { _, episode ->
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
        verticalArrangement = Arrangement.spacedBy(16.dp),
        contentPadding = PaddingValues(start = 4.dp, end = 4.dp, bottom = 40.dp),
    ) {
        item(key = "title") { TvHeading(state.show?.title ?: "Podcast") }
        if (state.isLoading) item(key = "loading") { TvLoading("Loading episodes") }
        state.error?.let { error -> item(key = "error") { TvMessage(error) { viewModel.load(showId, true) } } }
        if (!state.isLoading && state.episodes.isEmpty()) item(key = "empty") { TvMessage("No episodes available.") }
        itemsIndexed(state.episodes, key = { index, episode -> "$index:${episode.videoId}" }) { _, episode ->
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

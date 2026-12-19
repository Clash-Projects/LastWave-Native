@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package com.lastwave.app.tv

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.lastwave.app.data.repository.HomeSortMode
import com.lastwave.app.data.repository.HomeTrack
import com.lastwave.app.playback.PlayableTrack
import com.lastwave.app.ui.home.HomeRow
import com.lastwave.app.ui.home.HomeViewModel
import com.lastwave.app.ui.home.formatTimer
import com.lastwave.app.ui.home.sortModeLabel
import com.lastwave.app.ui.navigation.Screen
import com.lastwave.app.ui.player.LocalMusicPlayer
import com.lastwave.app.ui.settings.ExcludedSongsViewModel
import java.text.DateFormat
import java.util.Date

@Composable
internal fun TvHistoryScreen(onNavigate: (String) -> Unit, viewModel: HomeViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val rows by viewModel.rows.collectAsStateWithLifecycle()
    val player = LocalMusicPlayer.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle, viewModel) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { viewModel.pollWhileActive() }
    }
    val keyedRows = remember(rows) {
        val occurrences = mutableMapOf<String, Int>()
        var nextQueueIndex = 0
        rows.map { row ->
            val base = when (row) {
                is HomeRow.DateHeader -> "date:${row.label}"
                is HomeRow.Track -> if (row.track.isNowPlaying) "now:${row.track.key}" else "track:${row.track.key}:${row.track.timestampMillis}"
                is HomeRow.Album -> "album:${row.album.artist}:${row.album.name}"
                is HomeRow.Artist -> "artist:${row.artist.name}"
            }
            val occurrence = occurrences[base] ?: 0
            occurrences[base] = occurrence + 1
            val queueIndex = if (row is HomeRow.Track) nextQueueIndex++ else -1
            HistoryRowItem(row = row, key = "$base:$occurrence", queueIndex = queueIndex)
        }
    }
    val queue = remember(rows) { rows.mapNotNull { (it as? HomeRow.Track)?.track?.historyPlayable() } }
    LazyColumn(
        Modifier.fillMaxSize().focusRestorer(),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        contentPadding = PaddingValues(8.dp),
    ) {
        item("title") { TvHeading("History & top music") }
        item("account") { Text(state.viewingUsername.ifBlank { "Guest" }, style = MaterialTheme.typography.titleLarge) }
        item("actions") {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(4.dp)) {
                item { TvButton("Refresh", viewModel::refresh) }
                item { TvButton("Listening stats", { onNavigate(Screen.ListeningStats.route) }) }
                item { TvButton("Genres", { onNavigate(Screen.Genres.route) }) }
            }
        }
        if (state.isLoading || state.isRefreshing) item("loading") { TvMessage("Loading listening history…") }
        state.error?.let { error -> item("error") { TvMessage(error, viewModel::refresh) } }
        if (!state.isLoading) {
            if (state.isLocalStatsMode) item("local") {
                TvMessage(if (state.isLastFmConnected) "Last.fm is unavailable. Showing local stats until the account reconnects." else "Local stats. Connect Last.fm in Settings to sync your listening history.")
                TvButton(if (state.isLastFmConnected) "Retry Last.fm" else "Connect Last.fm", {
                    if (state.isLastFmConnected) viewModel.refresh() else onNavigate(Screen.Settings.route)
                })
            }
            state.stats?.let { stats -> item("stats") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("${stats.scrobbles} ${if (state.isLocalStatsMode) "plays" else "scrobbles"}", style = MaterialTheme.typography.headlineSmall)
                    Text("${stats.trackCount} tracks · ${stats.artistCount} artists · ${stats.albumCount} albums", style = MaterialTheme.typography.titleMedium)
                    TvHistoryTimer(stats.timerBaseSeconds, viewModel)
                }
            } }
            item("sort") {
                LazyRow(Modifier.focusRestorer(), horizontalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(4.dp)) {
                    items(HomeSortMode.entries, key = { it.name }) { mode ->
                        TvButton((if (state.sortMode == mode) "Selected: " else "") + sortModeLabel(mode), {
                            if (state.sortMode != mode) viewModel.setSortMode(mode)
                        })
                    }
                }
            }
            if (keyedRows.isEmpty()) item("empty") { TvMessage("No music in this list yet.") }
            items(keyedRows, key = { it.key }, contentType = { item ->
                when (item.row) {
                    is HomeRow.DateHeader -> "date"
                    is HomeRow.Track -> "track"
                    is HomeRow.Album -> "album"
                    is HomeRow.Artist -> "artist"
                }
            }) { item ->
                when (val row = item.row) {
                    is HomeRow.DateHeader -> TvHeading(row.label)
                    is HomeRow.Track -> TvTrackRow(
                        (if (row.track.isNowPlaying) "Now playing · " else "") + row.track.name,
                        listOfNotNull(row.track.artist, row.badge).joinToString(" · "),
                        row.track.artworkUrl,
                        {
                            if (item.queueIndex in queue.indices) {
                                player.playQueue(queue, item.queueIndex, sourceLabel = "Home")
                                onNavigate("tv_player")
                            }
                        },
                        trailing = { TvTrackActionsButton(row.track.historyPlayable()) },
                    )
                    is HomeRow.Album -> TvTrackRow(row.album.name, "${row.album.artist} · ${row.album.playCount} plays", row.album.artworkUrl, {
                        onNavigate(Screen.AlbumDetail.createRoute(row.album.name, row.album.artist))
                    })
                    is HomeRow.Artist -> TvTrackRow(row.artist.name, "${row.artist.playCount} plays", row.artist.artworkUrl, {
                        onNavigate(Screen.ArtistDetail.createRoute(row.artist.name))
                    })
                }
            }
            if (state.sortMode == HomeSortMode.RECENT && state.page < state.totalPages) item("more") {
                TvButton("Load older history", viewModel::loadNextPage)
            }
        }
    }
}

@Composable
private fun TvHistoryTimer(baseSeconds: Long, viewModel: HomeViewModel) {
    val elapsed by viewModel.listenElapsedSeconds.collectAsStateWithLifecycle()
    Text("Estimated lifetime listening · ${formatTimer(baseSeconds + elapsed)}", style = MaterialTheme.typography.bodyLarge)
}

private data class HistoryRowItem(
    val row: HomeRow,
    val key: String,
    val queueIndex: Int,
)

private fun HomeTrack.historyPlayable() = PlayableTrack(name, artist, artworkUrl = artworkUrl, videoId = videoId)

@Composable
internal fun TvExcludedSongsScreen(viewModel: ExcludedSongsViewModel = hiltViewModel()) {
    val exclusions by viewModel.exclusions.collectAsStateWithLifecycle()
    val dateFormat = remember { DateFormat.getDateInstance(DateFormat.MEDIUM) }
    val focus = LocalFocusManager.current
    LazyColumn(
        Modifier.fillMaxSize().focusRestorer(),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        contentPadding = PaddingValues(8.dp),
    ) {
        item("title") { TvHeading("Excluded songs") }
        item("summary") { TvMessage("${exclusions.size} songs hidden from recommendations. Restore a song to allow it again.") }
        if (exclusions.isEmpty()) item("empty") { TvMessage("Songs you mark “Don't recommend again” will appear here.") }
        items(exclusions, key = { it.trackKey }) { exclusion ->
            val legacy = exclusion.trackKey.split('|', limit = 2)
            val title = exclusion.trackName.ifBlank { legacy.firstOrNull().orEmpty().historyDisplayName("Unknown song") }
            val artist = exclusion.artistName.ifBlank { legacy.getOrNull(1).orEmpty().historyDisplayName("Unknown artist") }
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(title, style = MaterialTheme.typography.titleLarge)
                Text("$artist · Excluded ${dateFormat.format(Date(exclusion.excludedAtMillis))}", style = MaterialTheme.typography.bodyLarge)
                TvButton("Restore $title", {
                    // Move before Room removes the focused row, including the final item.
                    if (!focus.moveFocus(FocusDirection.Down) && !focus.moveFocus(FocusDirection.Up) && !focus.moveFocus(FocusDirection.Left)) {
                        focus.moveFocus(FocusDirection.Right)
                    }
                    viewModel.allowAgain(exclusion.trackKey)
                })
            }
        }
    }
}

private fun String.historyDisplayName(fallback: String) = trim().takeIf { it.isNotEmpty() }
    ?.replaceFirstChar { if (it.isLowerCase()) it.uppercaseChar() else it } ?: fallback

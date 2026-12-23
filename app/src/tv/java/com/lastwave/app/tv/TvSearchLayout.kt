@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package com.lastwave.app.tv

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lastwave.app.data.search.SearchResultItem
import com.lastwave.app.data.search.SearchTab
import com.lastwave.app.ui.search.SearchStatus
import com.lastwave.app.ui.search.SearchUiState
import com.lastwave.app.ui.search.toPlayableTrack

internal class TvSearchActions(
    val onQuery: (String) -> Unit,
    val onSearch: () -> Unit,
    val onVoice: () -> Unit,
    val onClear: () -> Unit,
    val onTab: (SearchTab) -> Unit,
    val onSuggestion: (String) -> Unit,
    val onForget: (String) -> Unit,
    val onForgetAll: () -> Unit,
    val onResult: (SearchResultItem) -> Unit,
)

/** Songs come as two columns of rows; artists, albums and playlists as covers. */
@Composable
internal fun TvSearchLayout(state: SearchUiState, message: String?, actions: TvSearchActions) {
    val colors = MaterialTheme.colorScheme
    val songs = state.tab == SearchTab.TRACKS || state.tab == SearchTab.LOCAL || state.tab == SearchTab.PODCASTS
    val typing = state.query.isBlank() || state.isShowingSuggestions
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TvIconButton(Icons.Rounded.Mic, "Voice search", actions.onVoice, size = 56.dp, filled = true)
            OutlinedTextField(
                value = state.query,
                onValueChange = actions.onQuery,
                placeholder = { Text("Songs, artists, albums, podcasts") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                modifier = Modifier.weight(1f),
                singleLine = true,
                shape = RoundedCornerShape(28.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    unfocusedContainerColor = colors.surfaceContainerHigh, focusedContainerColor = colors.surfaceContainerHigh,
                    unfocusedBorderColor = colors.surfaceContainerHigh,
                ),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { actions.onSearch() }),
            )
            if (state.query.isNotBlank()) TvIconButton(Icons.Rounded.Close, "Clear", actions.onClear, size = 56.dp, filled = true)
        }
        LazyRow(Modifier.focusRestorer(), horizontalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(horizontal = 4.dp)) {
            items(SearchTab.entries, key = { it.name }) { tab ->
                TvButton(if (tab == SearchTab.TRACKS) "Songs" else if (tab == SearchTab.LOCAL) "On this TV" else tab.name.tvLabel(), { actions.onTab(tab) }, selected = state.tab == tab)
            }
        }
        if (message != null) TvMessage(message)
        LazyVerticalGrid(
            if (songs || typing) GridCells.Fixed(2) else GridCells.Adaptive(152.dp),
            Modifier.weight(1f).focusRestorer(),
            horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp),
            contentPadding = PaddingValues(start = 4.dp, end = 4.dp, top = 4.dp, bottom = 40.dp),
        ) {
            fun line(key: String, content: @Composable () -> Unit) = item(key = key, span = { GridItemSpan(maxLineSpan) }) { content() }
            if (typing) {
                val suggestions = if (state.query.isBlank()) state.recentSearches else state.suggestions
                if (suggestions.isNotEmpty()) line("heading") { TvHeading(if (state.query.isBlank()) "Recent searches" else "Suggestions") }
                itemsIndexed(suggestions, key = { index, query -> "suggestion:$index:$query" }) { _, query ->
                    TvSuggestion(query, { actions.onSuggestion(query) }, if (state.query.isBlank()) ({ actions.onForget(query) }) else null)
                }
                if (state.query.isBlank()) line("clear") {
                    if (suggestions.isEmpty()) TvMessage("Search by voice, or choose the field to type.")
                    else Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        TvButton("Clear history", actions.onForgetAll)
                        Text("Hold OK on a search to remove it", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                    }
                }
            }
            if (state.status == SearchStatus.LOADING) line("loading") { TvMessage("Searching…") }
            if (state.status == SearchStatus.EMPTY) line("empty") { TvMessage("No results. Try a different search.") }
            itemsIndexed(state.results, key = { index, result -> "result:$index:${result.entityId ?: result.videoId ?: result.url}" }) { _, result ->
                val subtitle = result.artist ?: result.subtitle
                if (songs) TvTrackRow(
                    result.name, subtitle, result.artworkUrl, { actions.onResult(result) },
                    track = if (result.entityId?.startsWith("offline_playlist:") == true) null else result.toPlayableTrack(podcast = state.tab == SearchTab.PODCASTS),
                ) else TvCard(result.name, subtitle, result.artworkUrl, { actions.onResult(result) }, Modifier.fillMaxWidth(), round = state.tab == SearchTab.ARTISTS)
            }
        }
    }
}

@Composable
private fun TvSuggestion(query: String, onClick: () -> Unit, onHold: (() -> Unit)?) {
    val colors = MaterialTheme.colorScheme
    TvAction(query, onClick, Modifier.fillMaxWidth().height(52.dp), onHold, focusScale = 1.02f, color = colors.surfaceContainerLow) {
        Row(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Icon(if (onHold != null) Icons.Rounded.History else Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(22.dp))
            Text(query, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** NOW_PLAYING becomes "Now playing". */
internal fun String.tvLabel(): String = lowercase().replace('_', ' ').replaceFirstChar(Char::uppercase)

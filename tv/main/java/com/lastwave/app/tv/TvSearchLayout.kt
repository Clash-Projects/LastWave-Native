@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package com.lastwave.app.tv

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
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

/** The grid is ten narrow columns, so rows of two and covers of five share it and changing tabs rebuilds nothing. */
private const val COLUMNS = 10

/** Songs come as two columns of rows; artists, albums and playlists as covers. */
@Composable
internal fun TvSearchLayout(state: SearchUiState, message: String?, actions: TvSearchActions) {
    val colors = MaterialTheme.colorScheme
    val songs = state.tab == SearchTab.TRACKS || state.tab == SearchTab.LOCAL || state.tab == SearchTab.PODCASTS
    val blank = state.query.isBlank()
    val field = remember { FocusRequester() }
    val tabs = remember { FocusRequester() }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TvIconButton(Icons.Rounded.Mic, "Voice search", actions.onVoice, size = 56.dp, filled = true)
            TvTextField(
                state.query, actions.onQuery, "Songs, artists, albums, podcasts", Modifier.weight(1f).focusRequester(field), Icons.Rounded.Search,
                action = ImeAction.Search, onDone = actions.onSearch,
            )
            // The button goes away with the text, so the focus moves to the field first.
            if (!blank) TvIconButton(Icons.Rounded.Close, "Clear", { field.requestFocus(); actions.onClear() }, size = 56.dp, filled = true)
        }
        TvButtonRow(Modifier.padding(start = 4.dp), first = tabs) {
            items(SearchTab.entries.filterNot { it == SearchTab.VIDEOS }, key = { it.name }) { tab ->
                TvButton(
                    if (tab == SearchTab.TRACKS) "Songs" else if (tab == SearchTab.LOCAL) "On this TV" else tab.name.tvLabel(), { actions.onTab(tab) },
                    if (state.tab == tab) Modifier.focusRequester(tabs) else Modifier, selected = state.tab == tab,
                )
            }
        }
        if (message != null) Text(message, Modifier.padding(horizontal = 4.dp), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
        LazyVerticalGrid(
            GridCells.Fixed(COLUMNS), Modifier.weight(1f).focusRestorer(),
            horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp),
            contentPadding = PaddingValues(top = 6.dp, bottom = 40.dp),
        ) {
            fun line(key: String, content: @Composable () -> Unit) =
                item(key = key, span = { GridItemSpan(maxLineSpan) }, contentType = key) { Box(Modifier.padding(horizontal = 4.dp)) { content() } }
            if (blank && state.recentSearches.isEmpty()) line("start") {
                TvEmptyPage(Icons.Rounded.Search, "What do you want to hear?", detail = "Press the microphone and say it, or press OK on the field to type.")
            }
            // Only a few suggestions, so the results below them do not jump with every letter.
            val suggestions = if (blank) state.recentSearches else if (state.isShowingSuggestions) state.suggestions.take(6) else emptyList()
            if (suggestions.isNotEmpty()) line("heading") { TvHeading(if (blank) "Recent searches" else "Suggestions") }
            items(suggestions.size, key = { "suggestion:$it" }, span = { GridItemSpan(COLUMNS / 2) }, contentType = { "suggestion" }) { index ->
                val query = suggestions[index]
                TvSuggestion(query, { actions.onSuggestion(query) }, if (blank) ({ actions.onForget(query) }) else null)
            }
            if (blank && suggestions.isNotEmpty()) line("clear") {
                Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    TvButton("Clear history", actions.onForgetAll)
                    Text("Hold OK on a search to remove it", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                }
            }
            if (blank) return@LazyVerticalGrid
            // While a new search runs, the last results stay until the new ones are here.
            if (state.results.isEmpty()) {
                if (state.status == SearchStatus.LOADING) line("loading") { TvLoading("Searching", if (songs) TvLoadingShape.ROWS else TvLoadingShape.CARDS) }
                else if (state.status == SearchStatus.EMPTY) line("empty") {
                    TvEmptyPage(
                        Icons.Rounded.SearchOff, "Nothing found for “${state.query.trim()}”",
                        detail = if (state.tab == SearchTab.LOCAL) "This tab looks only at music on this TV. Songs looks everywhere." else "Check the spelling and the connection, or try another tab.",
                        action = "Try again", onAction = actions.onSearch,
                    )
                }
            } else if (suggestions.isNotEmpty()) line("results") { TvHeading("Results") }
            // Results are known by their place: new ones fill the same rows instead of building them again.
            items(state.results.size, key = { it }, span = { GridItemSpan(if (songs) COLUMNS / 2 else 2) }, contentType = { songs }) { index ->
                val result = state.results[index]
                if (songs) TvTrackRow(
                    result.name, result.artist?.takeIf(String::isNotBlank) ?: result.subtitle, result.artworkUrl, { actions.onResult(result) },
                    track = if (result.entityId?.startsWith("offline_playlist:") == true) null else remember(result, state.tab) { result.toPlayableTrack(podcast = state.tab == SearchTab.PODCASTS) },
                ) else {
                    val subtitle = if (state.tab == SearchTab.ARTISTS) result.subtitle?.takeIf(String::isNotBlank) ?: "Artist" else result.artist?.takeIf(String::isNotBlank) ?: result.subtitle
                    TvCard(result.name, subtitle, result.artworkUrl, { actions.onResult(result) }, Modifier.fillMaxWidth(), round = state.tab == SearchTab.ARTISTS)
                }
            }
        }
    }
}

@Composable
private fun TvSuggestion(query: String, onClick: () -> Unit, onHold: (() -> Unit)?) {
    val colors = MaterialTheme.colorScheme
    TvAction(query, onClick, Modifier.padding(horizontal = 4.dp).fillMaxWidth().height(52.dp), onHold, focusScale = 1.02f, color = colors.surfaceContainerLow) {
        Row(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Icon(if (onHold != null) Icons.Rounded.History else Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(22.dp))
            Text(query, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** NOW_PLAYING becomes "Now playing". */
internal fun String.tvLabel(): String = lowercase().replace('_', ' ').replaceFirstChar(Char::uppercase)

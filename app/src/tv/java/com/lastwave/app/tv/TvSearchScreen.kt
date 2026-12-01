@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package com.lastwave.app.tv

import android.app.Activity
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lastwave.app.data.search.SearchTab
import com.lastwave.app.ui.navigation.Screen
import com.lastwave.app.ui.search.SearchStatus
import com.lastwave.app.ui.search.SearchViewModel
import com.lastwave.app.ui.search.toPlayableTrack

@Composable
fun TvSearchScreen(onNavigate: (String) -> Unit, viewModel: SearchViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var voiceError by remember { mutableStateOf<String?>(null) }
    val voiceSearch = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let(viewModel::executeSearch)
        }
    }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        TvHeading("Search")
        OutlinedTextField(
            value = state.query,
            onValueChange = viewModel::setQuery,
            label = { Text("Songs, artists, albums, podcasts and playlists") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { viewModel.searchNow() }),
        )
        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.focusRestorer()) {
            item { TvButton("Search", viewModel::searchNow) }
            item { TvButton("Clear", viewModel::clearQuery) }
            item {
                TvButton("Voice search", {
                    try {
                        voiceSearch.launch(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                            putExtra(RecognizerIntent.EXTRA_PROMPT, "Search LastWave")
                        })
                    } catch (_: android.content.ActivityNotFoundException) {
                        voiceError = "Voice input is unavailable on this TV. Select the search field to use the keyboard."
                    }
                })
            }
        }
        voiceError?.let { TvMessage(it) }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.focusRestorer()) {
            items(SearchTab.entries, key = { it.name }) { tab ->
                TvButton((if (state.tab == tab) "✓ " else "") + tab.name.lowercase().replaceFirstChar(Char::uppercase),
                    { viewModel.setTab(tab) })
            }
        }
        LazyColumn(
            modifier = Modifier.weight(1f).focusRestorer(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(8.dp),
        ) {
            if (state.status == SearchStatus.LOADING) item(key = "loading") { TvMessage("Searching…") }
            if (state.status == SearchStatus.EMPTY) item(key = "empty") { TvMessage("No results. Try a different search.") }
            val suggestions = if (state.query.isBlank()) state.recentSearches else state.suggestions
            if (suggestions.isNotEmpty() && (state.isShowingSuggestions || state.query.isBlank())) {
                item(key = "suggestions_heading") { TvHeading(if (state.query.isBlank()) "Recent searches" else "Suggestions") }
                itemsIndexed(suggestions, key = { index, query -> "suggestion:$index:$query" }) { _, query ->
                    TvTrackRow(query, "Search", null, { viewModel.executeSearch(query) }, trailing = {
                        if (state.query.isBlank()) TvButton("Remove", { viewModel.removeRecentSearch(query) })
                    })
                }
                if (state.query.isBlank()) item(key = "clear_history") { TvButton("Clear history", viewModel::clearRecentSearches) }
            }
            itemsIndexed(state.results, key = { index, result -> "result:$index:${result.entityId ?: result.videoId ?: result.url}" }) { _, result ->
                TvTrackRow(result.name, result.artist ?: result.subtitle, result.artworkUrl, {
                    when (state.tab) {
                        SearchTab.ARTISTS -> onNavigate(Screen.ArtistDetail.createRoute(result.name, result.entityId))
                        SearchTab.ALBUMS -> onNavigate(Screen.AlbumDetail.createRoute(result.name, result.artist.orEmpty(), result.entityId))
                        SearchTab.PLAYLISTS -> result.entityId?.let { onNavigate(Screen.FeedPlaylistDetail.createRoute(it)) }
                        SearchTab.USERS -> onNavigate(Screen.FriendProfile.createRoute(result.name))
                        else -> { viewModel.playResult(result); onNavigate("tv_player") }
                    }
                }, trailing = {
                    if ((state.tab == SearchTab.TRACKS || state.tab == SearchTab.LOCAL || state.tab == SearchTab.PODCASTS) &&
                        result.entityId?.startsWith("offline_playlist:") != true) {
                        TvTrackActionsButton(result.toPlayableTrack(podcast = state.tab == SearchTab.PODCASTS))
                    }
                })
            }
        }
    }
}

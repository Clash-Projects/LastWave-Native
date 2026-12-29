package com.lastwave.app.tv

import android.app.Activity
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lastwave.app.data.search.SearchTab
import com.lastwave.app.ui.navigation.Screen
import com.lastwave.app.ui.search.SearchViewModel

@Composable
fun TvSearchScreen(onNavigate: (String) -> Unit, viewModel: SearchViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var voiceError by remember { mutableStateOf<String?>(null) }
    val voiceSearch = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let(viewModel::executeSearch)
        }
    }
    TvSearchLayout(state, voiceError, TvSearchActions(
        onQuery = { voiceError = null; viewModel.setQuery(it) },
        onSearch = { viewModel.searchNow() },
        onVoice = {
            try {
                voiceSearch.launch(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_PROMPT, "Search LastWave")
                })
            } catch (_: android.content.ActivityNotFoundException) {
                voiceError = "This TV has no voice input. Press OK on the search field to type."
            }
        },
        onClear = { viewModel.clearQuery() },
        onTab = { viewModel.setTab(it) },
        onSuggestion = { viewModel.executeSearch(it) },
        onForget = { viewModel.removeRecentSearch(it) },
        onForgetAll = { viewModel.clearRecentSearches() },
        onResult = { result ->
            when (state.tab) {
                SearchTab.ARTISTS -> onNavigate(Screen.ArtistDetail.createRoute(result.name, result.entityId))
                SearchTab.ALBUMS -> onNavigate(Screen.AlbumDetail.createRoute(result.name, result.artist.orEmpty(), result.entityId))
                SearchTab.PLAYLISTS -> result.entityId?.takeIf(String::isNotBlank)?.let { onNavigate(Screen.FeedPlaylistDetail.createRoute(it)) }
                else -> { viewModel.playResult(result); onNavigate(TV_PLAYER_ROUTE) }
            }
        },
    ))
}

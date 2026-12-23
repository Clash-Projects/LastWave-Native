@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package com.lastwave.app.tv

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lastwave.app.ui.settings.HomeSectionsViewModel

@Composable
fun TvHomeSectionsScreen(viewModel: HomeSectionsViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<String?>(null) }
    LazyColumn(
        Modifier.fillMaxSize().focusRestorer(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(start = 4.dp, end = 4.dp, bottom = 40.dp),
    ) {
        item(key = "title") { TvHeading("Home sections") }
        if (!state.isLoaded) item(key = "loading") { TvLoading("Loading home preferences") }
        if (state.isLoaded) {
            item(key = "controls") {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    item { TvButton("Show all", viewModel::showAll) }
                    item { TvButton("Reset order and visibility", viewModel::resetAll) }
                }
            }
            item(key = "hint") { Text("OK shows or hides a section. Hold OK to pin or move it.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            itemsIndexed(state.sections, key = { _, item -> item.id }) { _, section ->
                val title = section.titleRes?.let { stringResource(it) } ?: section.rawTitle ?: section.id
                val visible = section.id !in state.hiddenSections
                val pinned = section.id in state.pinnedSections
                TvSettingRow(
                    if (pinned) "$title · Pinned" else title, enabled(visible), { viewModel.toggleVisibility(section.id, !visible) },
                    onHold = { editing = section.id },
                )
            }
        }
    }
    val index = state.sections.indexOfFirst { it.id == editing }
    val section = state.sections.getOrNull(index) ?: return
    val close = { editing = null }
    val wide = Modifier.fillMaxWidth()
    TvPlayerDialog(section.titleRes?.let { stringResource(it) } ?: section.rawTitle ?: section.id, close) {
        item { TvButton(if (section.id in state.pinnedSections) "Unpin" else "Pin to the top", { viewModel.togglePin(section.id); close() }, wide) }
        if (index > 0) item { TvButton("Move up", { viewModel.moveSection(index, index - 1) }, wide) }
        if (index < state.sections.lastIndex) item { TvButton("Move down", { viewModel.moveSection(index, index + 1) }, wide) }
    }
}

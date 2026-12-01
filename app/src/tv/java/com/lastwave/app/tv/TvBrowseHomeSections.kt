@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package com.lastwave.app.tv

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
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
    LazyColumn(
        Modifier.fillMaxSize().focusRestorer(),
        verticalArrangement = Arrangement.spacedBy(20.dp),
        contentPadding = PaddingValues(8.dp),
    ) {
        item(key = "title") { TvHeading("Home sections") }
        if (!state.isLoaded) item(key = "loading") { TvMessage("Loading home preferences…") }
        if (state.isLoaded) {
            item(key = "controls") {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    item { TvButton("Show all", viewModel::showAll) }
                    item { TvButton("Reset order and visibility", viewModel::resetAll) }
                }
            }
            itemsIndexed(state.sections, key = { _, item -> item.id }) { index, section ->
                val title = section.titleRes?.let { stringResource(it) } ?: section.rawTitle ?: section.id
                val visible = section.id !in state.hiddenSections
                val pinned = section.id in state.pinnedSections
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    TvButton("$title · ${if (visible) "Visible" else "Hidden"}", {
                        viewModel.toggleVisibility(section.id, !visible)
                    }, Modifier.fillMaxWidth())
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        item { TvButton(if (pinned) "Unpin" else "Pin", { viewModel.togglePin(section.id) }) }
                        if (index > 0) item { TvButton("Move up", { viewModel.moveSection(index, index - 1) }) }
                        if (index < state.sections.lastIndex) item { TvButton("Move down", { viewModel.moveSection(index, index + 1) }) }
                    }
                }
            }
        }
    }
}

package com.lastwave.app.tv

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.lastwave.app.ui.moods.MoodsRoutes
import com.lastwave.app.ui.navigation.Screen

@Composable
internal fun TvExploreScreen(onNavigate: (String) -> Unit) {
    val destinations = listOf(
        "Moods & Genres" to MoodsRoutes.GROUPS,
        "Genre explorer" to Screen.Genres.route,
        "Podcasts" to Screen.Podcasts.route,
        "Discover" to Screen.Discover.route,
        "New releases" to Screen.NewReleases.route,
        "Identify music" to "tv_recognition",
        "Generate mix" to Screen.Create.route,
        "History & top music" to "tv_history",
        "Listening stats" to Screen.ListeningStats.route,
        "Friends" to Screen.Friends.route,
        "Listen Together" to Screen.Jam.createRoute(),
        "Import playlists" to Screen.ExternalPlaylistImport.route,
        "Storage" to Screen.Storage.route,
        "Home sections" to Screen.HomeSections.route,
        "Excluded songs" to Screen.ExcludedSongs.route,
    )
    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item { TvHeading("Explore LastWave") }
        items(destinations, key = { it.second }) { (title, route) -> TvButton(title, { onNavigate(route) }) }
    }
}

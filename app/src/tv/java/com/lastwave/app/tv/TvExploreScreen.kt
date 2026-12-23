@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package com.lastwave.app.tv

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LibraryAdd
import androidx.compose.material.icons.rounded.Mood
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material.icons.rounded.Podcasts
import androidx.compose.material.icons.rounded.SdStorage
import androidx.compose.material.icons.rounded.TravelExplore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lastwave.app.ui.moods.MoodsRoutes
import com.lastwave.app.ui.navigation.Screen

private class TvDestination(val title: String, val detail: String, val icon: ImageVector, val route: String)

private val tvDestinations = listOf(
    TvDestination("Moods & genres", "Music for the moment", Icons.Rounded.Mood, MoodsRoutes.GROUPS),
    TvDestination("Discover", "Songs picked for you", Icons.Rounded.AutoAwesome, Screen.Discover.route),
    TvDestination("New releases", "Fresh from your artists", Icons.Rounded.NewReleases, Screen.NewReleases.route),
    TvDestination("Podcasts", "Shows and episodes", Icons.Rounded.Podcasts, Screen.Podcasts.route),
    TvDestination("Your genres", "What you listen to most", Icons.Rounded.Category, Screen.Genres.route),
    TvDestination("Listen Together", "One song, many rooms", Icons.Rounded.Groups, Screen.Jam.createRoute()),
    TvDestination("Identify music", "Name the song around you", Icons.Rounded.TravelExplore, "tv_recognition"),
    TvDestination("History", "Recent plays and top music", Icons.Rounded.History, "tv_history"),
    TvDestination("Listening stats", "Your time with music", Icons.Rounded.BarChart, Screen.ListeningStats.route),
    TvDestination("Import playlists", "From links and other apps", Icons.Rounded.LibraryAdd, Screen.ExternalPlaylistImport.route),
    TvDestination("Home sections", "Choose what Home shows", Icons.Rounded.Dashboard, Screen.HomeSections.route),
    TvDestination("Storage", "Cache and downloads", Icons.Rounded.SdStorage, Screen.Storage.route),
    TvDestination("Excluded songs", "Songs you never want", Icons.Rounded.Block, Screen.ExcludedSongs.route),
)

@Composable
internal fun TvExploreScreen(onNavigate: (String) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val tints = listOf(colors.primary, colors.tertiary, colors.secondary)
    LazyVerticalGrid(
        GridCells.Fixed(4), Modifier.fillMaxSize().focusRestorer(),
        horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(14.dp),
        contentPadding = PaddingValues(start = 6.dp, end = 6.dp, bottom = 40.dp),
    ) {
        item(key = "title", span = { GridItemSpan(maxLineSpan) }) { TvHeading("Explore") }
        items(tvDestinations, key = { it.route }) { place ->
            TvAction(
                place.title, { onNavigate(place.route) }, Modifier.fillMaxWidth().height(128.dp), shape = RoundedCornerShape(20.dp), focusScale = 1.05f,
            ) { focused ->
                Column(Modifier.fillMaxSize().padding(16.dp)) {
                    Icon(place.icon, contentDescription = null, Modifier.size(32.dp), tint = if (focused) colors.onPrimary else tints[tvDestinations.indexOf(place) % tints.size])
                    Spacer(Modifier.weight(1f))
                    Text(place.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(place.detail, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (focused) colors.onPrimary else colors.onSurfaceVariant)
                }
            }
        }
    }
}

package com.lastwave.app.ui.recap.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArtTrack
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.People
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.lastwave.app.data.recap.MonthlyRecap

/** How many story slides the recap pager presents. */
val RECAP_SLIDE_COUNT = 6

private const val SLIDE_TOTAL = 0
private const val SLIDE_TOP_ARTIST = 1
private const val SLIDE_TOP_ARTISTS = 2
private const val SLIDE_TOP_SONGS = 3
private const val SLIDE_TOP_ALBUMS = 4
private const val SLIDE_POSTER = 5

@Composable
fun RecapSlideContent(
    slide: Int,
    recap: MonthlyRecap,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxSize(),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        when (slide) {
            SLIDE_TOTAL -> TotalListeningSlide(recap)
            SLIDE_TOP_ARTIST -> TopArtistSlide(recap)
            SLIDE_TOP_ARTISTS -> TopListSlide(
                title = "Top 5 Artists",
                icon = Icons.Default.People,
                rows = recap.topArtists.mapIndexed { index, a -> TopListRow(index + 1, a.name, "${a.playCount} plays", durationLabel(a.listeningMs), a.artworkUrl) },
            )
            SLIDE_TOP_SONGS -> TopListSlide(
                title = "Top 5 Songs",
                icon = Icons.Default.ArtTrack,
                rows = recap.topTracks.mapIndexed { index, t -> TopListRow(index + 1, t.title, t.artist, "${t.playCount} plays · ${durationLabel(t.listeningMs)}", t.artworkUrl) },
            )
            SLIDE_TOP_ALBUMS -> TopListSlide(
                title = "Top 5 Albums",
                icon = Icons.Default.Album,
                rows = recap.topAlbums.mapIndexed { index, al -> TopListRow(index + 1, al.name, al.artist, "${al.playCount} plays · ${durationLabel(al.listeningMs)}", null) },
            )
            else -> SummaryPosterCard(recap)
        }
    }
}

@Composable
private fun TotalListeningSlide(recap: MonthlyRecap) {
    Column(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text("Your listening this month", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Spacer(modifier = Modifier.height(8.dp))
        Text("${recap.totalListeningMs / 60_000L} min", style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold)
        Text("total listening time", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(modifier = Modifier.height(24.dp))
        Text("${recap.totalPlays} qualified plays", style = MaterialTheme.typography.titleMedium)
        Text("${recap.uniqueTracks} tracks · ${recap.uniqueArtists} artists", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun TopArtistSlide(recap: MonthlyRecap) {
    val topArtist = recap.topArtists.firstOrNull()
    if (topArtist == null) {
        Text("No top artist yet", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.align(Alignment.Center))
        return
    }
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("My Top Artist", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Spacer(modifier = Modifier.height(16.dp))
        TopArtistWrappedCard(artist = topArtist, month = recap.yearMonth, modifier = Modifier.width(320.dp).height(420.dp))
    }
}

@Composable
private fun TopListSlide(
    title: String,
    icon: androidx.compose.material.icons.Icons.Default,
    rows: List<TopListRow>,
) {
    Column(modifier = Modifier.fillMaxSize().padding(24.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.material3.Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        }
        Spacer(modifier = Modifier.height(16.dp))
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            rows.forEach { row ->
                TopListRowItem(row)
            }
        }
    }
}

private data class TopListRow(
    val rank: Int,
    val primary: String,
    val secondary: String,
    val detail: String,
    val artworkUrl: String?,
)

@Composable
private fun TopListRowItem(row: TopListRow) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("${row.rank}.", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary, modifier = Modifier.width(24.dp))
        row.artworkUrl?.let { url ->
            // Best-effort thumbnail, allowHardware so it stays capture-safe.
            val painter = coil.compose.rememberImagePainter(
                request = coil.request.ImageRequest.Builder(androidx.compose.ui.platform.LocalContext.current)
                    .data(url).size(48, 48).allowHardware(false).build(),
            )
            androidx.compose.foundation.Image(painter = painter, contentDescription = null, modifier = Modifier.size(40.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(8.dp)))
        }
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(row.primary, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            Text(row.secondary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(row.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private fun durationLabel(ms: Long): String = when {
    ms <= 0L -> "—"
    ms >= 3_600_000L -> "${ms / 3_600_000L}h ${(ms % 3_600_000L) / 60_000L}m"
    else -> "${ms / 60_000L}m"
}

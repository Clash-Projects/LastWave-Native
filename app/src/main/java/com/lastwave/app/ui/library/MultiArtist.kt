package com.lastwave.app.ui.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.CircleShape
import com.lastwave.app.data.jellyfin.JellyfinSession
import com.lastwave.app.data.jellyfin.JfItem

/** One artist inside a combined credit ("A & B", "A feat. B"): who they are on your server and a few albums. */
internal class ArtistBrief(val name: String, val item: JfItem?, val albums: List<JfItem>)

/** "A, B & C" / "A feat. B" -> A, B, C (original spelling kept). */
internal fun splitArtistNames(raw: String): List<String> =
    raw.split(Regex("\\s*(?:,|;|&|\\s+feat\\.?\\s+|\\s+ft\\.?\\s+|\\s+featuring\\s+|\\s+x\\s+)\\s*", RegexOption.IGNORE_CASE))
        .map { it.trim() }.filter { it.isNotBlank() }.distinctBy { it.lowercase() }.take(6)

/** Each artist of a combined credit with their first three albums, then the combined albums (if any) under "Together". */
internal fun LazyGridScope.multiArtistSections(session: JellyfinSession, viewModel: LibraryViewModel, briefs: List<ArtistBrief>) {
    briefs.forEach { b ->
        val item = b.item ?: return@forEach
        item(span = { GridItemSpan(maxLineSpan) }, key = "ma-h-" + item.id) {
            Row(
                Modifier.fillMaxWidth().clickable { viewModel.open(LibraryDetail.Artist(item)) }.padding(horizontal = 4.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CoverImage(url = viewModel.coverUrl(session, item, 200), shape = CircleShape, modifier = Modifier.size(48.dp))
                Spacer(Modifier.width(12.dp))
                Text(b.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                Text("Open", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            }
        }
        items(b.albums, key = { "ma-" + item.id + "-" + it.id }) { album ->
            CoverCard(
                title = album.name.orEmpty(), subtitle = album.year?.toString(), coverUrl = viewModel.coverUrl(session, album), round = false,
                onClick = { viewModel.open(LibraryDetail.Album(album)) },
                onLongClick = { viewModel.showActions(LibraryDetail.Album(album)) },
            )
        }
    }
}

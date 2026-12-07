package com.lastwave.app.ui.library

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.LibraryAddCheck
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.lastwave.app.data.follow.followEntry
import com.lastwave.app.data.jellyfin.JellyfinSession
import com.lastwave.app.data.jellyfin.JfItem
import com.lastwave.app.data.jellyfin.importer.ImportMatcher
import java.text.DateFormat
import java.util.Date

/** Followed artists split by where they are: in your server's library, or only online. */
internal class FollowedView(val onServer: List<JfItem>, val online: List<String>, val coverFor: (String) -> String?)

@Composable
internal fun rememberFollowedView(): FollowedView {
    val context = LocalContext.current
    val entry = remember(context) { followEntry(context) }
    val names by entry.followed().names.collectAsState()
    val found by entry.onServer().found.collectAsState()
    val releases by entry.releases().releases.collectAsState()
    LaunchedEffect(names) { entry.onServer().refresh() }
    val on = ArrayList<JfItem>()
    val off = ArrayList<String>()
    names.forEach { n ->
        val hit = found[entry.onServer().key(n)]
        if (hit != null) on += hit else off += n
    }
    return FollowedView(on, off) { n -> releases.firstOrNull { ImportMatcher.norm(it.artist) == ImportMatcher.norm(n) }?.cover }
}

@Composable
private fun SectionLabel(text: String) {
    Text(text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 4.dp, top = 8.dp, bottom = 2.dp))
}

/** Rows added on top of the Artists grid: followed artists on your server, then online-only ones, then "All artists". */
internal fun LazyGridScope.followedSections(session: JellyfinSession, viewModel: LibraryViewModel, fv: FollowedView, onOpenOnline: (String) -> Unit) {
    if (fv.onServer.isEmpty() && fv.online.isEmpty()) return
    if (fv.onServer.isNotEmpty()) {
        item(span = { GridItemSpan(maxLineSpan) }, key = "fol-on-h") { SectionLabel("Followed · on your server") }
        items(fv.onServer, key = { "fol-on-" + it.id }) { a ->
            CoverCard(
                title = a.name.orEmpty(), subtitle = null, coverUrl = viewModel.coverUrl(session, a), round = true,
                onClick = { viewModel.open(LibraryDetail.Artist(a)) },
                onLongClick = { viewModel.showActions(LibraryDetail.Artist(a)) },
                artistName = a.name,
                badge = CoverBadge.LIBRARY,
            )
        }
    }
    if (fv.online.isNotEmpty()) {
        item(span = { GridItemSpan(maxLineSpan) }, key = "fol-off-h") { SectionLabel("Followed · online") }
        items(fv.online, key = { "fol-off-$it" }) { n ->
            CoverCard(title = n, subtitle = "Not on your server", coverUrl = fv.coverFor(n), round = true, onClick = { onOpenOnline(n) }, artistName = n)
        }
    }
    item(span = { GridItemSpan(maxLineSpan) }, key = "fol-all-h") { SectionLabel("All artists") }
}

/** Where an online release stands in your library: the album if you have it, and its badge. */
internal class ReleaseState(val album: JfItem?, val badge: CoverBadge)

@Composable
internal fun rememberReleaseLookup(): (artist: String, title: String) -> ReleaseState {
    val context = LocalContext.current
    val entry = remember(context) { followEntry(context) }
    val dl by entry.downloads().collections.collectAsState(initial = emptyList())
    val ids = remember(dl) { dl.map { it.id }.toSet() }
    return { artist, title ->
        val al = runCatching { entry.snapshot().findAlbum(title, artist) }.getOrNull()
        ReleaseState(al, if (al == null) CoverBadge.NONE else if (al.id in ids) CoverBadge.DOWNLOADED else CoverBadge.LIBRARY)
    }
}

/** An artist you follow who isn't on your server: their latest releases, and unfollow. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun OnlineArtistSheet(name: String, onOpenAlbum: (JfItem) -> Unit, onDismiss: () -> Unit) {
    val lookup = rememberReleaseLookup()
    val context = LocalContext.current
    val entry = remember(context) { followEntry(context) }
    val all by entry.releases().releases.collectAsState()
    val list = remember(all, name) { entry.releases().of(name) }
    val df = remember { DateFormat.getDateInstance(DateFormat.MEDIUM) }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(name, style = MaterialTheme.typography.titleLarge)
            Text("Not on your server. Their latest releases:", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (list.isEmpty()) Text("Nothing found yet. Releases refresh when you're online.", style = MaterialTheme.typography.bodyMedium)
            list.forEach { r ->
                val st = lookup(r.artist, r.title)
                Row(
                    Modifier.fillMaxWidth().clickable {
                        if (st.album != null) onOpenAlbum(st.album)
                        else r.url?.let { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(it)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
                    },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(r.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1)
                        Text(df.format(Date(r.dateMs)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (st.badge != CoverBadge.NONE) androidx.compose.material3.Icon(
                        if (st.badge == CoverBadge.DOWNLOADED) androidx.compose.material.icons.Icons.Filled.DownloadDone else androidx.compose.material.icons.Icons.Filled.LibraryAddCheck,
                        contentDescription = if (st.badge == CoverBadge.DOWNLOADED) "Downloaded" else "In your library",
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            TextButton(onClick = { entry.followed().unfollow(name); onDismiss() }) { Text("Unfollow $name") }
        }
    }
}

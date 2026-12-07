package com.lastwave.app.ui.library

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lastwave.app.data.follow.ArtistProfile
import com.lastwave.app.data.follow.profilesEntry
import com.lastwave.app.data.jellyfin.JfItem
import com.lastwave.app.ui.shell.FloatingNavDefaults

/** The "On server | Online" switch at the top of a library artist page. */
@Composable
internal fun ArtistSourceTabs(online: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        androidx.compose.material3.FilterChip(selected = !online, onClick = { onChange(false) }, label = { Text("On server") })
        androidx.compose.material3.FilterChip(selected = online, onClick = { onChange(true) }, label = { Text("Online") })
    }
}

private fun open(context: android.content.Context, url: String?) {
    url ?: return
    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

/** What's out there for this artist (Deezer / Apple / Wikipedia), with what you already have marked. */
@Composable
internal fun OnlineArtistProfile(name: String, onOpenAlbum: (JfItem) -> Unit) {
    val context = LocalContext.current
    var profile by remember(name) { mutableStateOf<ArtistProfile?>(null) }
    var loading by remember(name) { mutableStateOf(true) }
    var bioOpen by remember(name) { mutableStateOf(false) }
    LaunchedEffect(name) { loading = true; profile = profilesEntry(context).profiles().get(name); loading = false }
    val lookup = rememberReleaseLookup()
    val p = profile
    if (p == null) {
        Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
            if (loading) CircularProgressIndicator()
            else Text("Couldn't find $name online. Check your connection.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }
    val span: (androidx.compose.foundation.lazy.grid.LazyGridItemSpanScope.() -> GridItemSpan) = { GridItemSpan(maxLineSpan) }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(150.dp),
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = FloatingNavDefaults.contentBottomPadding()),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        if (p.fans > 0) item(span = span, key = "fans") {
            Text("%,d fans on Deezer".format(p.fans), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 4.dp))
        }
        p.bio?.let { bio ->
            item(span = span, key = "bio") {
                Column(Modifier.clickable { bioOpen = !bioOpen }.padding(horizontal = 4.dp)) {
                    Text(bio, style = MaterialTheme.typography.bodyMedium, maxLines = if (bioOpen) Int.MAX_VALUE else 4, overflow = TextOverflow.Ellipsis)
                    Text(
                        if (bioOpen) "Show less" else "Read more", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                    if (bioOpen && p.bioUrl != null) Text("Wikipedia", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.clickable { open(context, p.bioUrl) }.padding(top = 4.dp))
                }
            }
        }
        item(span = span, key = "links") {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                p.links().forEach { (label, url) -> AssistChip(onClick = { open(context, url) }, label = { Text(label) }) }
            }
        }
        if (p.tracks.isNotEmpty()) {
            item(span = span, key = "tracks-h") { Text("Popular", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 4.dp, top = 8.dp)) }
            items(p.tracks.size, span = { GridItemSpan(maxLineSpan) }, key = { "t-$it" }) { i ->
                val t = p.tracks[i]
                Row(Modifier.fillMaxWidth().clickable { open(context, t.url) }.padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    CoverImage(url = t.cover, shape = RoundedCornerShape(8.dp), modifier = Modifier.size(44.dp))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(t.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        t.album?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    }
                }
            }
        }
        if (p.albums.isNotEmpty()) {
            item(span = span, key = "albums-h") { Text("Albums & singles", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 4.dp, top = 8.dp)) }
            items(p.albums.size, key = { "a-$it" }) { i ->
                val a = p.albums[i]
                val st = lookup(name, a.title)
                CoverCard(
                    title = a.title,
                    subtitle = listOfNotNull(a.year, a.type?.replaceFirstChar { it.uppercase() }?.takeIf { it != "Album" }).joinToString(" · "),
                    coverUrl = a.cover, round = false,
                    onClick = { if (st.album != null) onOpenAlbum(st.album) else open(context, a.url) },
                    badge = st.badge,
                )
            }
        }
    }
}

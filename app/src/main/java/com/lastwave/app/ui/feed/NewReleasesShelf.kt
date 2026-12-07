package com.lastwave.app.ui.feed

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.lastwave.app.data.follow.followEntry
import com.lastwave.app.ui.library.CoverCard
import java.text.DateFormat
import java.util.Date

/** Newest releases of the artists you follow. Tapping one opens it in the browser or music app. */
@Composable
fun NewReleasesShelf() {
    val context = LocalContext.current
    val entry = remember(context) { followEntry(context) }
    val names by entry.followed().names.collectAsState()
    val list by entry.releases().releases.collectAsState()
    LaunchedEffect(names) { runCatching { entry.releases().refresh() } }
    if (names.isEmpty() || list.isEmpty()) return
    val lookup = com.lastwave.app.ui.library.rememberReleaseLookup()
    val df = remember { DateFormat.getDateInstance(DateFormat.MEDIUM) }
    Column {
        Text("New releases", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 2.dp))
        Text(
            "From artists you follow", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
        )
        LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(list.take(24), key = { it.artist + "|" + it.title }) { r ->
                val st = lookup(r.artist, r.title)
                CoverCard(
                    badge = st.badge,
                    title = r.title,
                    subtitle = r.artist + " · " + df.format(Date(r.dateMs)),
                    coverUrl = r.cover,
                    round = false,
                    onClick = { r.url?.let { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(it)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } } },
                    modifier = Modifier.width(150.dp),
                )
            }
        }
    }
}

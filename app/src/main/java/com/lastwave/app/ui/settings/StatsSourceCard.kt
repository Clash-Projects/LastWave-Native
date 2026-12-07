package com.lastwave.app.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.lastwave.app.data.stats.StatsSource

/** Which service the Stats pages read from. ListenBrainz by default; Last.fm if you have it set up. */
@Composable
fun StatsSourceCard() {
    val context = LocalContext.current
    var lastFm by remember { mutableStateOf(StatsSource.isLastFm(context)) }
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Stats come from", style = MaterialTheme.typography.titleMedium)
            Text(
                "ListenBrainz keeps your whole history, so Recent and the last 7 / 30 days work. Pick Last.fm only if its API works for you. Reopen Stats after changing.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = !lastFm, onClick = { lastFm = false; StatsSource.set(context, false) }, label = { Text("ListenBrainz") })
                FilterChip(selected = lastFm, onClick = { lastFm = true; StatsSource.set(context, true) }, label = { Text("Last.fm") })
            }
        }
    }
}

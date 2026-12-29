package com.lastwave.app.ui.settings

import com.lastwave.app.ui.theme.ThemedOutlinedButton as OutlinedButton
import com.lastwave.app.ui.theme.ThemedTextButton as TextButton
import com.lastwave.app.ui.theme.ThemedFilledTonalButton as FilledTonalButton
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import com.lastwave.app.ui.skin.SkinAlertDialog as AlertDialog
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Composable
internal fun WearOsSettingsPanel(viewModel: SettingsViewModel) {
    val watches by viewModel.connectedWatches.collectAsStateWithLifecycle()
    val playlists by viewModel.availableWatchPlaylists.collectAsStateWithLifecycle()
    val selection by viewModel.watchSyncedPlaylistIdsSelection.collectAsStateWithLifecycle()
    val selected = selection ?: playlists.mapTo(mutableSetOf()) { it.id }
    var editing by remember { mutableStateOf(false) }
    var draft by remember { mutableStateOf(emptySet<String>()) }
    LaunchedEffect(Unit) { viewModel.refreshWatches() }

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(
            text = if (watches.isEmpty()) "No watch connected" else watches.joinToString { it.displayName },
            style = MaterialTheme.typography.titleMedium,
        )
        Text(
            "Install LastWave on your paired Wear OS watch. Use the watch to control the music on your phone, or play it on the watch itself.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedButton(onClick = viewModel::refreshWatches) { Text("Refresh connection") }
        FilledTonalButton(onClick = {
            draft = selected
            editing = true
        }) { Text(if (selection == null) "Choose playlists (All)" else "Choose playlists (${selected.size})") }
        Text(
            "Only selected playlists appear on the watch. Changes sync while the watch app is open.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    if (editing) {
        AlertDialog(
            onDismissRequest = { editing = false },
            title = { Text("Watch playlists") },
            text = {
                androidx.compose.foundation.lazy.LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    if (playlists.isEmpty()) item { Text("No playlists available yet.") }
                    items(playlists.size, key = { playlists[it].id }) { index ->
                        val item = playlists[index]
                        val checked = item.id in draft
                        Row(
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable {
                                draft = if (checked) draft - item.id else draft + item.id
                            },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(checked = checked, onCheckedChange = null)
                            Column(Modifier.weight(1f)) {
                                Text(item.title, style = MaterialTheme.typography.bodyLarge)
                                Text("${item.trackCount} tracks", style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = {
                viewModel.setAllWatchPlaylistsSynced(draft)
                editing = false
            }) { Text("Save") } },
            dismissButton = { TextButton(onClick = { editing = false }) { Text("Cancel") } },
        )
    }
}

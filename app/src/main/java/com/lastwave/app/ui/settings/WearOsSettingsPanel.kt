package com.lastwave.app.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Composable
internal fun WearOsSettingsPanel(viewModel: SettingsViewModel) {
    val localizationContext = androidx.compose.ui.platform.LocalContext.current

    val watches by viewModel.connectedWatches.collectAsStateWithLifecycle()
    val playlists by viewModel.availableWatchPlaylists.collectAsStateWithLifecycle()
    val selected by viewModel.watchSyncedPlaylistIds.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf(false) }
    var draft by remember { mutableStateOf(emptySet<String>()) }
    LaunchedEffect(Unit) { viewModel.refreshWatches() }

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(
            text = if (watches.isEmpty()) localizationContext.getString(com.lastwave.app.R.string.ui_no_watch_connected) else watches.joinToString { it.displayName },
            style = MaterialTheme.typography.titleMedium,
        )
        Text(
            localizationContext.getString(com.lastwave.app.R.string.ui_install_lastwave_on_your_paired_wear_os_watch_music_plays_on),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedButton(onClick = viewModel::refreshWatches) { Text(localizationContext.getString(com.lastwave.app.R.string.ui_refresh_connection)) }
        FilledTonalButton(onClick = {
            draft = selected
            editing = true
        }) { Text(localizationContext.getString(com.lastwave.app.R.string.ui_choose_playlists_1_s, (selected.size).toString())) }
        Text(
            localizationContext.getString(com.lastwave.app.R.string.ui_only_selected_playlists_appear_on_the_watch_changes_sync_whi),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    if (editing) {
        AlertDialog(
            onDismissRequest = { editing = false },
            title = { Text(localizationContext.getString(com.lastwave.app.R.string.ui_watch_playlists)) },
            text = {
                androidx.compose.foundation.lazy.LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    if (playlists.isEmpty()) item { Text(localizationContext.getString(com.lastwave.app.R.string.ui_no_playlists_available_yet)) }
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
                                Text(localizationContext.getString(com.lastwave.app.R.string.ui_1_s_tracks_aece60, (item.trackCount).toString()), style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = {
                viewModel.setAllWatchPlaylistsSynced(draft)
                editing = false
            }) { Text(localizationContext.getString(com.lastwave.app.R.string.common_save)) } },
            dismissButton = { TextButton(onClick = { editing = false }) { Text(localizationContext.getString(com.lastwave.app.R.string.common_cancel)) } },
        )
    }
}

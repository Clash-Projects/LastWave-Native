package com.lastwave.app.ui.companion

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import coil.compose.AsyncImage
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import com.lastwave.app.R
import com.lastwave.app.data.companion.CompanionSnapshot
import com.lastwave.app.data.companion.CompanionSuggestion
import kotlinx.coroutines.delay
import kotlinx.serialization.json.put

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CompanionScreen(
    onBack: () -> Unit,
    viewModel: CompanionViewModel = hiltViewModel(),
) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle, viewModel) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { viewModel.monitor() }
    }
    var code by remember { mutableStateOf("") }
    var manualPairing by remember { mutableStateOf(false) }
    val scanPrompt = stringResource(R.string.companion_scan_prompt)
    val scanner = rememberLauncherForActivityResult(ScanContract()) { result ->
        result.contents?.let(viewModel::pair)
    }
    var query by remember(ui.address) { mutableStateOf("") }
    var submitted by remember(ui.address) { mutableStateOf<String?>(null) }
    val suggestionQuery = query.trim().takeIf {
        ui.online && it != submitted && it.length >= 2
    }
    var suggestions by remember(suggestionQuery) { mutableStateOf(emptyList<CompanionSuggestion>()) }
    LaunchedEffect(lifecycle, suggestionQuery) {
        if (suggestionQuery != null) {
            lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                delay(300)
                suggestions = viewModel.suggestions(suggestionQuery)
            }
        }
    }
    LaunchedEffect(ui.address) {
        code = ""
        manualPairing = false
    }
    fun searchFor(value: String) {
        if (!ui.online || ui.searching || value.isBlank()) return
        val terms = value.trim()
        query = terms
        submitted = terms
        viewModel.search(terms)
    }
    val snapshot = ui.snapshot
    val queue = snapshot?.queue.orEmpty()
    val queueStart = ((snapshot?.currentIndex ?: -1) + 1).coerceIn(0, queue.size)
    val canControl = ui.online && !ui.commanding

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.companion_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.companion_back))
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            item {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val address = ui.address
                    if (address != null) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                stringResource(
                                    if (ui.online) R.string.companion_connected else R.string.companion_connecting,
                                    address,
                                ),
                                modifier = Modifier.weight(1f),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            TextButton(onClick = viewModel::forget) {
                                Text(stringResource(R.string.companion_forget))
                            }
                        }
                        if (ui.online) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(Icons.Rounded.Devices, contentDescription = null, modifier = Modifier.size(18.dp))
                                Text(
                                    stringResource(R.string.companion_handoff_title),
                                    style = MaterialTheme.typography.titleSmall,
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Button(
                                    enabled = !ui.handingOff,
                                    onClick = viewModel::pushToDesktop,
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text(stringResource(R.string.companion_handoff_push), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                OutlinedButton(
                                    enabled = !ui.handingOff,
                                    onClick = viewModel::pullFromDesktop,
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text(stringResource(R.string.companion_handoff_pull), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                            ui.handoffMessage?.let { message ->
                                Text(stringResource(message), style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        if (snapshot?.librarySyncEnabled == true) {
                            Text(stringResource(R.string.companion_library_description))
                            Button(enabled = ui.online && !ui.syncingLibrary, onClick = viewModel::syncLibrary) {
                                Text(stringResource(if (ui.syncingLibrary) R.string.companion_library_syncing else R.string.companion_library_sync))
                            }
                            if (ui.librarySyncComplete) Text(stringResource(R.string.companion_library_done))
                        }
                    } else if (!ui.loading) {
                        Text(stringResource(R.string.companion_pair_instructions))
                        if (ui.pairing) {
                            Text(stringResource(R.string.companion_pairing))
                        } else {
                            Button(onClick = {
                                scanner.launch(ScanOptions()
                                    .setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                                    .setPrompt(scanPrompt)
                                    .setBeepEnabled(false)
                                    .setOrientationLocked(false))
                            }) {
                                Text(stringResource(R.string.companion_scan))
                            }
                            TextButton(onClick = { manualPairing = !manualPairing }) {
                                Text(stringResource(R.string.companion_manual_pair))
                            }
                            if (manualPairing) {
                                OutlinedTextField(
                                    value = code, onValueChange = { code = it.take(200) },
                                    modifier = Modifier.fillMaxWidth(), singleLine = true,
                                    label = { Text(stringResource(R.string.companion_code)) },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                                )
                                Button(enabled = code.isNotBlank(), onClick = { viewModel.pair(code) }) {
                                    Text(stringResource(R.string.companion_pair))
                                }
                            }
                        }
                    } else {
                        CircularProgressIndicator(Modifier.size(24.dp))
                    }
                    (ui.actionError ?: ui.connectionError)?.let { message ->
                        Text(stringResource(message), color = MaterialTheme.colorScheme.error)
                    }
                    if (ui.discoveredDesktops.isNotEmpty()) {
                        Text(
                            stringResource(R.string.companion_discovered_title),
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                        ui.discoveredDesktops.forEach { desktop ->
                            ListItem(
                                headlineContent = { Text(desktop.deviceName, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                supportingContent = { Text("${desktop.address} · ${desktop.platform}") },
                                trailingContent = if (address != null && address != desktop.address) {
                                    {
                                        TextButton(onClick = { viewModel.switchDiscoveredAddress(desktop) }) {
                                            Text(stringResource(R.string.companion_discovered_reconnect))
                                        }
                                    }
                                } else {
                                    null
                                },
                            )
                        }
                    }
                }
            }

            if (snapshot != null) {
                item {
                    NowPlaying(
                        snapshot = snapshot,
                        enabled = canControl,
                        hasQueue = queue.isNotEmpty(),
                        onPrevious = { viewModel.command("previous") },
                        onPlayPause = { viewModel.command(if (snapshot.isPlaying) "pause" else "play") },
                        onNext = { viewModel.command("next") },
                        onSeek = { position -> viewModel.command("seek") { put("positionMs", position) } },
                        onVolume = { volume -> viewModel.command("volume") { put("volume", volume) } },
                    )
                }
                item {
                    Text(
                        stringResource(R.string.companion_up_next),
                        Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp),
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
                if (queueStart == queue.size) {
                    item { Text(stringResource(R.string.companion_queue_empty), Modifier.padding(horizontal = 16.dp)) }
                }
                itemsIndexed(queue.subList(queueStart, queue.size)) { offset, track ->
                    ListItem(
                        headlineContent = { Text(track.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        supportingContent = { Text(track.artist, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        modifier = Modifier.clickable(enabled = canControl) {
                            viewModel.command("select") {
                                put("index", queueStart + offset)
                                put("queueVersion", snapshot.queueVersion)
                                put("session", snapshot.session)
                            }
                        },
                    )
                }

                item {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.companion_add_tracks), style = MaterialTheme.typography.titleMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = query, onValueChange = { query = it.take(80) },
                                modifier = Modifier.weight(1f), singleLine = true,
                                label = { Text(stringResource(R.string.companion_search_label)) },
                            )
                            Button(
                                onClick = { searchFor(query) },
                                enabled = ui.online && query.isNotBlank() && !ui.searching,
                            ) { Text(stringResource(R.string.companion_search)) }
                        }
                        if (ui.searching) {
                            CircularProgressIndicator(Modifier.size(24.dp))
                        } else if (submitted == query.trim() && ui.searched && ui.results.isEmpty()) {
                            Text(stringResource(R.string.companion_search_empty))
                        }
                    }
                }
                items(suggestions) { suggestion ->
                    ListItem(
                        headlineContent = { Text(suggestion.text, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        supportingContent = { Text(suggestion.subtitle, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        modifier = Modifier.clickable(enabled = ui.online && !ui.searching) {
                            searchFor(suggestion.query)
                        },
                    )
                }
                items(if (query.trim() == submitted) ui.results else emptyList()) { track ->
                    ListItem(
                        headlineContent = { Text(track.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        supportingContent = { Text(track.artist, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        trailingContent = {
                            track.id?.let { id ->
                                TextButton(
                                    enabled = canControl,
                                    onClick = { viewModel.command("add") { put("id", id) } },
                                ) { Text(stringResource(R.string.companion_queue_add)) }
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun NowPlaying(
    snapshot: CompanionSnapshot,
    enabled: Boolean,
    hasQueue: Boolean,
    onPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onSeek: (Long) -> Unit,
    onVolume: (Double) -> Unit,
) {
    var seek by remember(snapshot.session, snapshot.currentIndex, snapshot.current) { mutableStateOf<Float?>(null) }
    var volume by remember(snapshot.session) { mutableStateOf<Float?>(null) }
    val positionLabel = stringResource(R.string.companion_seek)
    val volumeLabel = stringResource(R.string.companion_volume)
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        val current = snapshot.current
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            if (current != null && current.artworkUrl.startsWith("https://")) {
                AsyncImage(
                    model = current.artworkUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(60.dp).clip(RoundedCornerShape(8.dp)),
                )
            }
            Column(Modifier.weight(1f)) {
                Text(
                    current?.title ?: stringResource(R.string.companion_no_track),
                    style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
                if (current != null) {
                    Text(
                        listOf(current.artist, current.album).filter(String::isNotBlank).joinToString(" · "),
                        maxLines = 2, overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (snapshot.isBuffering) Text(stringResource(R.string.companion_buffering))
            }
        }
        if (snapshot.durationMs > 0) {
            val position = seek ?: snapshot.positionMs.toFloat()
            Slider(
                value = position.coerceIn(0f, snapshot.durationMs.toFloat()),
                valueRange = 0f..snapshot.durationMs.toFloat(),
                enabled = enabled,
                onValueChange = { seek = it },
                onValueChangeFinished = { seek?.let { onSeek(it.toLong()) }; seek = null },
                modifier = Modifier.semantics { contentDescription = positionLabel },
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(formatTime(position.toLong()))
                Text(formatTime(snapshot.durationMs))
            }
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
            IconButton(enabled = enabled && current != null, onClick = onPrevious) {
                Icon(Icons.Rounded.SkipPrevious, stringResource(R.string.companion_previous))
            }
            IconButton(enabled = enabled && (current != null || hasQueue), onClick = onPlayPause) {
                Icon(
                    if (snapshot.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    stringResource(if (snapshot.isPlaying) R.string.companion_pause else R.string.companion_play),
                )
            }
            IconButton(enabled = enabled && current != null, onClick = onNext) {
                Icon(Icons.Rounded.SkipNext, stringResource(R.string.companion_next))
            }
        }
        Text(volumeLabel, style = MaterialTheme.typography.labelLarge)
        Slider(
            value = (volume ?: snapshot.volume.toFloat()).coerceIn(0f, 1f),
            enabled = enabled,
            onValueChange = { volume = it },
            onValueChangeFinished = { volume?.let { onVolume(it.toDouble()) }; volume = null },
            modifier = Modifier.semantics { contentDescription = volumeLabel },
        )
    }
}

private fun formatTime(ms: Long): String {
    val seconds = ms.coerceAtLeast(0) / 1000
    return "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}"
}

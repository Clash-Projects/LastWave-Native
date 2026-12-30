package com.lastwave.app.ui.setup

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lastwave.app.R
import com.lastwave.app.data.local.FirstRun
import com.lastwave.app.data.scrobbler.ExtraService
import com.lastwave.app.diagnostics.SentryReporting
import com.lastwave.app.ui.settings.ScrobblerConnectionState
import com.lastwave.app.ui.settings.ScrobblerIntegrationCard
import com.lastwave.app.ui.settings.SettingsViewModel

@Composable
internal fun Note(text: String) {
    Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Spacer(Modifier.height(16.dp))
}

@Composable
internal fun Welcome(imported: Boolean, onImport: () -> Unit) {
    WaveArtwork(0, Modifier.fillMaxWidth().height(180.dp))
    Spacer(Modifier.height(24.dp))
    Note("Discover music, bring your library and make the player yours.")
    if (imported) Note("Settings imported. Your appearance and player are ready.")
    else FilledTonalButton(onImport, Modifier.heightIn(min = 48.dp)) { Text("Import Settings") }
}

@Composable
internal fun Account(connected: Boolean, name: String, guest: () -> Unit) {
    WaveArtwork(1, Modifier.fillMaxWidth().height(128.dp))
    Spacer(Modifier.height(24.dp))
    Text("YouTube Music", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
    Spacer(Modifier.height(8.dp))
    if (connected) Note("Connected" + name.takeIf { it.isNotBlank() }?.let { " as $it" }.orEmpty())
    else {
        Note("Sign in to bring your playlists, liked songs and personal recommendations to LastWave.")
        TextButton(guest, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.login_guest)) }
    }
}

@Composable
internal fun Services(vm: SettingsViewModel, login: () -> Unit) {
    val spotify by vm.spotifyConnected.collectAsStateWithLifecycle()
    val brainz by vm.listenBrainzAccount.collectAsStateWithLifecycle()
    val connections by vm.scrobblerConnections.collectAsStateWithLifecycle()
    val context = LocalContext.current
    Note("Both services are optional. You can connect them later in Settings.")
    Text("Spotify", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
    Note("See looping Canvas artwork on supported songs.")
    if (spotify) Note("Spotify connected")
    else FilledTonalButton(login, Modifier.heightIn(min = 48.dp)) { Text("Connect Spotify") }
    Spacer(Modifier.height(24.dp))
    val service = ExtraService.LISTENBRAINZ
    ScrobblerIntegrationCard(
        service = service,
        account = brainz,
        connection = connections[service] ?: ScrobblerConnectionState(),
        onConnect = { _, token, server -> vm.connectListenBrainz(token, server) },
        onDisconnect = { vm.disconnectScrobbler(service) },
        onOpenTokenPage = {
            runCatching {
                CustomTabsIntent.Builder().build().launchUrl(context, Uri.parse("https://listenbrainz.org/settings/"))
            }.onFailure { Toast.makeText(context, R.string.set_scrobbler_browser_error, Toast.LENGTH_LONG).show() }
        },
    )
}

@Composable
internal fun Taste(setup: FirstRun, artistsPage: Boolean) {
    var genres by remember { mutableStateOf(setup.genres) }
    var moods by remember { mutableStateOf(setup.moods) }
    var artists by remember { mutableStateOf(setup.artists) }
    if (artistsPage) {
        Note("Add up to three artists, separated by commas. We use these names to search YouTube Music for your first picks.")
        OutlinedTextField(
            value = artists,
            onValueChange = {
                if (it.length <= 150 && it.count { c -> c == ',' } < 3) {
                    artists = it
                    setup.taste(genres, moods, artists)
                }
            },
            label = { Text("Favourite artists") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
        )
    } else {
        Note("Pick up to three of each for Home and recommendations. LastWave searches YouTube Music for your picks.")
        Choices("Genres", listOf("Pop", "Rock", "Hip-hop", "R&B", "Jazz", "Indie", "Electronic", "Metal", "Classical", "Bollywood", "K-pop", "Folk"), genres) {
            genres = it
            setup.taste(it, moods, artists)
        }
        Spacer(Modifier.height(16.dp))
        Choices("Song styles", listOf("Acoustic", "Upbeat", "Chill", "Instrumental", "Romantic", "Live"), moods) {
            moods = it
            setup.taste(genres, it, artists)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Choices(title: String, options: List<String>, selected: Set<String>, change: (Set<String>) -> Unit) {
    Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { item ->
            val chosen = item in selected
            FilterChip(chosen, { change(if (chosen) selected - item else selected + item) },
                label = { Text(item) }, enabled = chosen || selected.size < 3, modifier = Modifier.heightIn(min = 48.dp))
        }
    }
}

@Composable
internal fun Access() {
    val context = LocalContext.current
    var reports by remember { mutableStateOf(SentryReporting.isEnabled(context)) }
    Note("Everything here is optional. Change your choices anytime in Settings.")
    fun unavailable() = Toast.makeText(context, "Unavailable on this device", Toast.LENGTH_SHORT).show()
    if (Build.VERSION.SDK_INT >= 33) {
        val permission = Manifest.permission.POST_NOTIFICATIONS
        var allowed by remember { mutableStateOf(context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED) }
        val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed = it }
        AccessRow("Notifications", "Get download and update alerts.", allowed) {
            runCatching { request.launch(permission) }.onFailure { unavailable() }
        }
    }
    if (Build.VERSION.SDK_INT >= 26) {
        fun canInstall() = runCatching { context.packageManager.canRequestPackageInstalls() }.getOrDefault(false)
        var allowed by remember { mutableStateOf(canInstall()) }
        val request = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { allowed = canInstall() }
        AccessRow("Install updates", "Allow LastWave to request app installs. Android asks before installing.", allowed) {
            runCatching {
                request.launch(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}")))
            }.onFailure { unavailable() }
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.settings_crash_reporting), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        Switch(reports, {
            SentryReporting.setEnabled(context, it)
            reports = it
        })
    }
    Text(stringResource(R.string.settings_crash_reporting_sub) + ". " + stringResource(R.string.settings_usage_statistics_note),
        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun AccessRow(title: String, detail: String, allowed: Boolean, request: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        if (allowed) Text("Allowed", color = MaterialTheme.colorScheme.primary)
        else TextButton(request, Modifier.heightIn(min = 48.dp)) { Text("Allow") }
    }
    Note(detail)
}

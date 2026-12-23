package com.lastwave.app.tv

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lastwave.app.data.download.TrackDownloadManager
import com.lastwave.app.data.local.*
import com.lastwave.app.diagnostics.SentryReporting
import com.lastwave.app.ui.navigation.Screen
import com.lastwave.app.ui.settings.SettingsViewModel

@Composable
internal fun TvSettingsScreen(onNavigate: (String) -> Unit, viewModel: SettingsViewModel = hiltViewModel()) {
    val misc by viewModel.misc.collectAsStateWithLifecycle()
    val theme by viewModel.theme.collectAsStateWithLifecycle()
    val ytSync by viewModel.ytSyncEnabled.collectAsStateWithLifecycle()
    val historySync by viewModel.ytHistorySyncEnabled.collectAsStateWithLifecycle()
    val eq by viewModel.equalizer.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var reporting by remember { mutableStateOf(SentryReporting.isEnabled(context)) }
    TvSettingsLayout(listOf(
        TvSettingsGroup("Accounts", Icons.Rounded.AccountCircle, listOf(
            tvLink("YouTube Music account") { onNavigate("tv_youtube_account") },
            tvLink("Spotify account") { onNavigate("tv_spotify_account") },
            tvLink("Last.fm, scrobbling, backup and language") { onNavigate("tv_native_settings") },
            tvToggle("YouTube playlist sync", ytSync) { viewModel.setYtSyncEnabled(it) },
            tvToggle("YouTube history sync", historySync) { viewModel.setYtHistorySyncEnabled(it) },
            tvToggle("Spotify playlist sync", misc.spotifyPlaylistsSyncEnabled) { viewModel.setSpotifyPlaylistsSyncEnabled(it) },
        )),
        TvSettingsGroup("Playback", Icons.Rounded.PlayCircle, listOf(tvLink("Automix") { onNavigate("tv_automix") }) + tvPlaybackSettings(misc, viewModel)),
        TvSettingsGroup("Sound", Icons.Rounded.GraphicEq, listOf(
            tvLink("Equalizer and audio output") { onNavigate("tv_audio_settings") },
            tvToggle("Equalizer", eq.enabled) { viewModel.setEqualizerEnabled(it) },
        ) + tvQualitySettings(misc, viewModel)),
        TvSettingsGroup("Lyrics", Icons.Rounded.Lyrics, tvLyricsSettings(misc, viewModel)),
        TvSettingsGroup("Appearance", Icons.Rounded.Palette, listOf(
            tvChoice("Theme", theme.themeMode, ThemeMode.entries, { it.name.tvLabel() }) { viewModel.setThemeMode(it) },
            tvToggle("LastWave theme", theme.isLastWaveTheme) { viewModel.setLastWaveTheme(it) },
            tvChoice("Accent colour", theme.mode, AccentMode.entries, { it.name.tvLabel() }) { viewModel.setAccentMode(it) },
            tvToggle("Pure black", theme.amoled) { viewModel.setAmoled(it) },
            tvLink("Home sections") { onNavigate(Screen.HomeSections.route) },
        ) + tvPlayerColourSettings(misc, viewModel)),
        TvSettingsGroup("App", Icons.Rounded.Tv, listOf(
            tvLink("App updates") { onNavigate("tv_updates") },
            tvLink("Downloads") { onNavigate(Screen.Downloads.route) },
            tvLink("Storage") { onNavigate(Screen.Storage.route) },
            tvLink("Provider modules") { onNavigate(Screen.ProviderModules.route) },
            tvLink("Permissions") { onNavigate("tv_permissions") },
            tvToggle("Crash reporting", reporting) { reporting = it; SentryReporting.setEnabled(context, it) },
        )),
        TvSettingsGroup("Phone settings", Icons.Rounded.Smartphone, tvPhoneSettings(misc, viewModel)),
        TvSettingsGroup("Find a setting", Icons.Rounded.Search, emptyList()),
    ))
}

internal fun enabled(value: Boolean): String = if (value) "On" else "Off"
internal fun <T> nextEnum(value: T, values: List<T>): T = values[(values.indexOf(value) + 1).mod(values.size)]

@Composable
internal fun TvPermissionsScreen() {
    val context = LocalContext.current
    val request = LocalTvRequestPermission.current
    var refresh by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) { refresh++; onPauseOrDispose { } }
    val permissions = listOfNotNull(
        "Local audio and download restore" to TrackDownloadManager.getRequiredAudioPermission(),
        if (Build.VERSION.SDK_INT >= 33) "Notifications" to Manifest.permission.POST_NOTIFICATIONS else null,
        if (context.packageManager.hasSystemFeature(PackageManager.FEATURE_MICROPHONE)) "Microphone for recognition" to Manifest.permission.RECORD_AUDIO else null,
    )
    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item { TvHeading("Permissions") }
        item { Text("Streaming uses the network and foreground media service without a storage or microphone grant. Grant local audio access to scan device files. Notification access is optional.", style = MaterialTheme.typography.bodyLarge) }
        items(permissions, key = { it.second }) { (label, permission) ->
            val granted = remember(refresh, permission) { ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED }
            TvSettingRow(label, if (granted) "Granted" else "Request", { request(permission); refresh++ })
        }
    }
}

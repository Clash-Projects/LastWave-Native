package com.lastwave.app.tv

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lastwave.app.data.download.TrackDownloadManager
import com.lastwave.app.diagnostics.SentryReporting
import com.lastwave.app.data.local.*
import com.lastwave.app.playback.haptics.*
import com.lastwave.app.ui.navigation.Screen
import com.lastwave.app.ui.player.LyricsStyle
import com.lastwave.app.ui.settings.SettingsViewModel

internal data class TvPreference(val title: String, val value: String, val change: () -> Unit)

@Composable
internal fun TvSettingsScreen(onNavigate: (String) -> Unit, viewModel: SettingsViewModel = hiltViewModel()) {
    val misc by viewModel.misc.collectAsStateWithLifecycle()
    val theme by viewModel.theme.collectAsStateWithLifecycle()
    val ytSync by viewModel.ytSyncEnabled.collectAsStateWithLifecycle()
    val historySync by viewModel.ytHistorySyncEnabled.collectAsStateWithLifecycle()
    val usb by viewModel.usbExclusiveEnabled.collectAsStateWithLifecycle()
    val direct by viewModel.internalDirectEnabled.collectAsStateWithLifecycle()
    val softwareVolume by viewModel.forceSoftwareVolume.collectAsStateWithLifecycle()
    val eq by viewModel.equalizer.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    val preferences = tvPreferences(misc, viewModel) + listOf(
        TvPreference("Theme", theme.themeMode.name) { viewModel.setThemeMode(nextEnum(theme.themeMode, ThemeMode.entries)) },
        TvPreference("Accent", theme.mode.name) { viewModel.setAccentMode(nextEnum(theme.mode, AccentMode.entries)) },
        TvPreference("LastWave theme", enabled(theme.isLastWaveTheme)) { viewModel.setLastWaveTheme(!theme.isLastWaveTheme) },
        TvPreference("AMOLED", enabled(theme.amoled)) { viewModel.setAmoled(!theme.amoled) },
        TvPreference("YouTube playlist sync", enabled(ytSync)) { viewModel.setYtSyncEnabled(!ytSync) },
        TvPreference("YouTube history sync", enabled(historySync)) { viewModel.setYtHistorySyncEnabled(!historySync) },
        TvPreference("USB exclusive output", enabled(usb)) { viewModel.setUsbExclusiveEnabled(!usb) },
        TvPreference("Internal direct output", enabled(direct)) { viewModel.setInternalDirectEnabled(!direct) },
        TvPreference("Software volume", enabled(softwareVolume)) { viewModel.setForceSoftwareVolume(!softwareVolume) },
        TvPreference("Equalizer", enabled(eq.enabled)) { viewModel.setEqualizerEnabled(!eq.enabled) },
    )
    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(8.dp)) {
        item { TvHeading("Settings") }
        item { OutlinedTextField(query, { query = it }, label = { Text("Find a setting") }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
        item { TvButton("Accounts, backup, integrations and advanced settings", { onNavigate("tv_native_settings") }) }
        item { TvButton("YouTube account", { onNavigate("tv_youtube_account") }) }
        item { TvButton("Spotify account", { onNavigate("tv_spotify_account") }) }
        item { TvButton("Permissions", { onNavigate("tv_permissions") }) }
        item { TvButton("TV app updates", { onNavigate("tv_updates") }) }
        item { TvButton("Automix", { onNavigate("tv_automix") }) }
        item { TvButton("Downloads", { onNavigate(Screen.Downloads.route) }) }
        item { TvButton("Provider modules", { onNavigate(Screen.ProviderModules.route) }) }
        item {
            val context = LocalContext.current
            var reporting by remember { mutableStateOf(SentryReporting.isEnabled(context)) }
            TvButton("Crash reporting: ${enabled(reporting)}", {
                reporting = !reporting
                SentryReporting.setEnabled(context, reporting)
            })
        }
        items(preferences.filter { it.title.contains(query, ignoreCase = true) }, key = { it.title }) { setting ->
            TvButton("${setting.title}: ${setting.value}", setting.change, Modifier.fillMaxWidth())
        }
    }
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
            TvButton("$label: ${if (granted) "Granted" else "Request"}", { request(permission); refresh++ }, Modifier.fillMaxWidth())
        }
    }
}

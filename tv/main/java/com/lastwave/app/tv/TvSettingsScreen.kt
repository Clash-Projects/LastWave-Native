package com.lastwave.app.tv

import android.Manifest
import android.content.pm.PackageManager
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
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lastwave.app.data.download.TrackDownloadManager
import com.lastwave.app.data.local.*
import com.lastwave.app.ui.navigation.Screen
import com.lastwave.app.ui.settings.SettingsViewModel

@Composable
internal fun TvSettingsScreen(onNavigate: (String) -> Unit, viewModel: SettingsViewModel = hiltViewModel()) {
    val misc by viewModel.misc.collectAsStateWithLifecycle()
    val theme by viewModel.theme.collectAsStateWithLifecycle()
    val account by viewModel.ytConnection.collectAsStateWithLifecycle()
    val ytSync by viewModel.ytSyncEnabled.collectAsStateWithLifecycle()
    val historySync by viewModel.ytHistorySyncEnabled.collectAsStateWithLifecycle()
    val eq by viewModel.equalizer.collectAsStateWithLifecycle()
    val update by viewModel.updateInfo.collectAsStateWithLifecycle()
    val ui by viewModel.uiState.collectAsStateWithLifecycle()
    // With LastWave green on, no other colour is used.
    val colours: List<TvPreference> = if (theme.isLastWaveTheme) emptyList() else {
        listOf(tvChoice("Accent colour", theme.mode, AccentMode.entries, ::tvAccentLabel) { viewModel.setAccentMode(it) }) + tvPlayerColourSettings(misc, viewModel)
    }
    TvSettingsLayout(listOf(
        TvSettingsGroup("Accounts", Icons.Rounded.AccountCircle, listOf(
            tvLink("YouTube Music account", if (account.isConnected) account.accountName.ifBlank { "Connected" } else "Not connected") { onNavigate("tv_youtube_account") },
            tvToggle("Sync playlists with YouTube", ytSync) { viewModel.setYtSyncEnabled(it) },
            tvToggle("Sync history with YouTube", historySync) { viewModel.setYtHistorySyncEnabled(it) },
            tvLink("Sync choices and backup") { onNavigate("tv_native_settings") },
        )),
        TvSettingsGroup("Playback", Icons.Rounded.PlayCircle, listOf(tvLink("Automix") { onNavigate("tv_automix") }) + tvPlaybackSettings(misc, viewModel)),
        TvSettingsGroup("Sound", Icons.Rounded.GraphicEq, listOf(
            tvLink("Equalizer, loudness and effects") { onNavigate("tv_audio_settings") },
            tvToggle("Equalizer", eq.enabled) { viewModel.setEqualizerEnabled(it) },
        ) + tvQualitySettings(misc, viewModel)),
        TvSettingsGroup("Lyrics", Icons.Rounded.Lyrics, tvLyricsSettings(misc, viewModel)),
        TvSettingsGroup("Appearance", Icons.Rounded.Palette, listOf(
            tvChoice("Theme", theme.themeMode, ThemeMode.entries, { if (it == ThemeMode.SYSTEM) "Same as the TV" else it.name.tvLabel() }) { viewModel.setThemeMode(it) },
            tvToggle("Pure black", theme.amoled) { viewModel.setAmoled(it) },
            tvToggle("LastWave green", theme.isLastWaveTheme) { viewModel.setLastWaveTheme(it) },
        ) + colours + listOf(tvLink("Home sections") { onNavigate(Screen.HomeSections.route) })),
        TvSettingsGroup("App", Icons.Rounded.Tv, listOf(
            tvLink("App updates", if (update.isUpdateAvailable) "New version" else update.currentVersion) { onNavigate("tv_updates") },
            tvChoice("Language", AppLanguage.fromTag(misc.appLanguageTag), AppLanguage.SELECTABLE, {
                if (it == AppLanguage.SYSTEM) "Same as the TV" else it.nativeDisplayName()
            }) { viewModel.setAppLanguage(it) },
            tvLink("Downloads") { onNavigate(Screen.Downloads.route) },
            tvLink("Storage") { onNavigate(Screen.Storage.route) },
            tvLink("Addons") { onNavigate(Screen.ProviderModules.route) },
            tvLink("Permissions") { onNavigate("tv_permissions") },
        )),
        TvSettingsGroup("Find a setting", Icons.Rounded.Search, emptyList()),
    ))
    ui.toastMessage?.let { TvNoticeDialog(it, viewModel::dismissToast) }
}

private fun tvAccentLabel(mode: AccentMode): String = when (mode) {
    AccentMode.MANUAL -> "Saved colour"
    AccentMode.DYNAMIC -> "From the wallpaper"
    AccentMode.MONOCHROME -> "Black and white"
}

internal fun enabled(value: Boolean): String = if (value) "On" else "Off"

@Composable
internal fun TvPermissionsScreen() {
    val context = LocalContext.current
    val request = LocalTvRequestPermission.current
    var refresh by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) { refresh++; onPauseOrDispose { } }
    val permissions = listOfNotNull(
        "Music on this TV" to TrackDownloadManager.getRequiredAudioPermission(),
        if (context.packageManager.hasSystemFeature(PackageManager.FEATURE_MICROPHONE)) "Microphone, to identify songs" to Manifest.permission.RECORD_AUDIO else null,
    )
    LazyColumn(Modifier.fillMaxSize().focusRestorer(), verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(start = 4.dp, end = 4.dp, bottom = 40.dp)) {
        item { TvHeading("Permissions") }
        item { Text("Streaming needs none of these. Allow only what you want to use.", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        items(permissions, key = { it.second }) { (label, permission) ->
            val granted = remember(refresh, permission) { ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED }
            TvSettingRow(label, if (granted) "Allowed" else "Not allowed", { request(permission); refresh++ })
        }
    }
}

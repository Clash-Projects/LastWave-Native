package com.lastwave.wear.ui.screens

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Watch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.FilledTonalButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import androidx.wear.compose.ui.tooling.preview.WearPreviewDevices
import com.lastwave.core.sync.WearCachePreferences
import com.lastwave.core.sync.WearStorageStats
import com.lastwave.wear.data.OutputMode
import com.lastwave.wear.data.WearPreferences
import com.lastwave.wear.playback.WearCacheManager
import com.lastwave.wear.ui.theme.LastWaveWearTheme
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
    outputMode: OutputMode,
    isPhoneConnected: Boolean,
    ytAccountName: String?,
    albumArtBackground: Boolean,
    cacheManager: WearCacheManager,
    preferences: WearPreferences,
    onSetOutputMode: (OutputMode) -> Unit,
    onToggleAlbumArtBackground: (Boolean) -> Unit,
    onSyncNow: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var stats by remember { mutableStateOf(cacheManager.getStorageStats()) }
    var confirmClear by remember { mutableStateOf(false) }

    SettingsContent(
        outputMode = outputMode,
        isPhoneConnected = isPhoneConnected,
        ytAccountName = ytAccountName,
        albumArtBackground = albumArtBackground,
        stats = stats,
        confirmClear = confirmClear,
        onSetOutputMode = onSetOutputMode,
        onToggleAlbumArtBackground = onToggleAlbumArtBackground,
        onSyncNow = onSyncNow,
        onOpenBluetooth = {
            runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }
        },
        onSelectCacheCap = { capBytes ->
            scope.launch {
                preferences.setMaxCacheBytes(capBytes)
                cacheManager.setMaxCacheLimit(capBytes)
                stats = cacheManager.getStorageStats()
            }
        },
        onClearCacheClick = {
            if (!confirmClear) {
                confirmClear = true
            } else {
                cacheManager.clearCache()
                stats = cacheManager.getStorageStats()
                confirmClear = false
            }
        },
    )
}

@Composable
private fun SettingsContent(
    outputMode: OutputMode,
    isPhoneConnected: Boolean,
    ytAccountName: String?,
    albumArtBackground: Boolean,
    stats: WearStorageStats,
    confirmClear: Boolean,
    onSetOutputMode: (OutputMode) -> Unit,
    onToggleAlbumArtBackground: (Boolean) -> Unit,
    onSyncNow: () -> Unit,
    onOpenBluetooth: () -> Unit,
    onSelectCacheCap: (Long) -> Unit,
    onClearCacheClick: () -> Unit,
) {
    val listState = rememberTransformingLazyColumnState()
    val transformationSpec = rememberTransformationSpec()

    val usedMb = stats.usedCacheBytes / 1_000_000L
    val maxMb = stats.maxCacheBytes / 1_000_000L
    val freeMb = stats.availableDiskBytes / 1_000_000L

    val caps = listOf(
        WearCachePreferences.CAP_250_MB to "250 MB",
        WearCachePreferences.CAP_500_MB to "500 MB",
        WearCachePreferences.CAP_1_GB to "1 GB",
        WearCachePreferences.CAP_2_GB to "2 GB",
    )

    ScreenScaffold(scrollState = listState) { contentPadding ->
        TransformingLazyColumn(
            state = listState,
            contentPadding = contentPadding,
            modifier = Modifier.fillMaxSize(),
        ) {
            item {
                ListHeader(
                    modifier = Modifier.transformedHeight(this, transformationSpec),
                    transformation = SurfaceTransformation(transformationSpec),
                ) {
                    Text("Settings")
                }
            }

            item {
                FilledTonalButton(
                    onClick = onSyncNow,
                    transformation = SurfaceTransformation(transformationSpec),
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec),
                    icon = { Icon(Icons.Rounded.Sync, contentDescription = null) },
                    label = { Text(if (isPhoneConnected) "Phone Connected" else "Phone Offline") },
                    secondaryLabel = { Text("Tap to sync now") },
                )
            }

            item {
                FilledTonalButton(
                    onClick = {
                        onSetOutputMode(if (outputMode == OutputMode.PHONE) OutputMode.WATCH else OutputMode.PHONE)
                    },
                    transformation = SurfaceTransformation(transformationSpec),
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec),
                    icon = {
                        Icon(
                            imageVector = if (outputMode == OutputMode.WATCH) Icons.Rounded.Watch else Icons.Rounded.PhoneAndroid,
                            contentDescription = null,
                        )
                    },
                    label = { Text("Playback Target") },
                    secondaryLabel = {
                        Text(
                            if (outputMode == OutputMode.WATCH) {
                                if (!ytAccountName.isNullOrBlank()) "Standalone • $ytAccountName"
                                else "Standalone • Wi-Fi / LTE"
                            } else {
                                "Phone Remote"
                            }
                        )
                    },
                )
            }

            item {
                FilledTonalButton(
                    onClick = onOpenBluetooth,
                    transformation = SurfaceTransformation(transformationSpec),
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec),
                    icon = { Icon(Icons.Rounded.Bluetooth, contentDescription = null) },
                    label = { Text("Bluetooth Audio") },
                    secondaryLabel = { Text("Pair watch earbuds") },
                )
            }

            item {
                FilledTonalButton(
                    onClick = { onToggleAlbumArtBackground(!albumArtBackground) },
                    transformation = SurfaceTransformation(transformationSpec),
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec),
                    colors = if (albumArtBackground) {
                        ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    } else {
                        ButtonDefaults.filledTonalButtonColors()
                    },
                    icon = { Icon(Icons.Rounded.Image, contentDescription = null) },
                    label = { Text("Album Art Background") },
                    secondaryLabel = {
                        Text(if (albumArtBackground) "On • Uses more battery" else "Off • Pure OLED black")
                    },
                )
            }

            item {
                ListHeader(
                    modifier = Modifier.transformedHeight(this, transformationSpec),
                    transformation = SurfaceTransformation(transformationSpec),
                ) {
                    Text("Cache ($usedMb / $maxMb MB)")
                }
            }

            items(caps) { (capBytes, label) ->
                val selected = stats.maxCacheBytes == capBytes
                Button(
                    onClick = { onSelectCacheCap(capBytes) },
                    transformation = SurfaceTransformation(transformationSpec),
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec),
                    colors = if (selected) {
                        ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    } else {
                        ButtonDefaults.filledTonalButtonColors()
                    },
                    icon = if (selected) {
                        { Icon(Icons.Rounded.Check, contentDescription = "Selected") }
                    } else null,
                    label = { Text("Limit: $label") },
                )
            }

            item {
                FilledTonalButton(
                    onClick = onClearCacheClick,
                    transformation = SurfaceTransformation(transformationSpec),
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = if (confirmClear) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = if (confirmClear) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurface,
                    ),
                    icon = { Icon(Icons.Rounded.DeleteOutline, contentDescription = null) },
                    label = { Text(if (confirmClear) "Tap again to clear" else "Clear Audio Cache") },
                    secondaryLabel = { Text("$freeMb MB free on watch") },
                )
            }
        }
    }
}

@WearPreviewDevices
@Composable
internal fun SettingsScreenPreview() {
    LastWaveWearTheme(artworkUrl = null) {
        AppScaffold {
            SettingsContent(
                outputMode = OutputMode.PHONE,
                isPhoneConnected = true,
                ytAccountName = "YouTube Music",
                albumArtBackground = true,
                stats = WearStorageStats(
                    usedCacheBytes = 142_000_000L,
                    maxCacheBytes = WearCachePreferences.CAP_500_MB,
                    availableDiskBytes = 4_200_000_000L,
                ),
                confirmClear = false,
                onSetOutputMode = {},
                onToggleAlbumArtBackground = {},
                onSyncNow = {},
                onOpenBluetooth = {},
                onSelectCacheCap = {},
                onClearCacheClick = {},
            )
        }
    }
}

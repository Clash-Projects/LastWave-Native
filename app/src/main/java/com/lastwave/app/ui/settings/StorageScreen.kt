package com.lastwave.app.ui.settings

import com.lastwave.app.ui.theme.LiquidSlider
import androidx.compose.runtime.ReadOnlyComposable
import com.lastwave.app.ui.skin.SkinCard
import com.lastwave.app.ui.skin.SkinCornerShape
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.MusicNote
import com.lastwave.app.ui.skin.SkinAlertDialog as AlertDialog
import com.lastwave.app.ui.theme.ThemedButton as Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import com.lastwave.app.ui.theme.ThemedFilledTonalButton as FilledTonalButton
import com.lastwave.app.ui.theme.ThemedIcon as Icon
import com.lastwave.app.ui.theme.ThemedIconButton as IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import com.lastwave.app.ui.theme.ThemedTextButton as TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.lastwave.app.R
import com.lastwave.app.data.local.CacheStoragePolicy
import com.lastwave.app.data.local.db.DownloadedTrackEntity
import com.lastwave.app.ui.player.MiniPlayerAwareSnackbarHost
import kotlinx.coroutines.delay
import java.text.DateFormat
import java.util.Date

private val cacheLimitOptions = listOf(128, 192, 256, 320, 512, 768, 1024, 1536, 2048, 3072, 4000)
private val storageCardShape @Composable @ReadOnlyComposable get() = SkinCornerShape(28.dp)
private val storageIconShape @Composable @ReadOnlyComposable get() = SkinCornerShape(14.dp)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StorageScreen(
    onBack: () -> Unit,
    onOpenDownloads: () -> Unit,
    viewModel: StorageViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var tracksAwaitingDeleteConsent by remember { mutableStateOf<List<DownloadedTrackEntity>?>(null) }
    val deleteConsentLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult(),
    ) { result ->
        tracksAwaitingDeleteConsent?.let { tracks ->
            viewModel.onDeleteDownloadedMusicConsentResult(
                tracks,
                result.resultCode == android.app.Activity.RESULT_OK,
            )
        }
        tracksAwaitingDeleteConsent = null
    }
    var showClearCacheDialog by rememberSaveable { mutableStateOf(false) }
    var showDeleteDownloadsDialog by rememberSaveable { mutableStateOf(false) }
    var pendingCacheLimit by remember { mutableStateOf<Int?>(null) }
    var sliderIndex by remember(state.cacheLimitMb) {
        mutableFloatStateOf(cacheLimitOptions.indexOf(state.cacheLimitMb).coerceAtLeast(0).toFloat())
    }
    val resetCacheLimitSelection = {
        pendingCacheLimit = null
        sliderIndex = cacheLimitOptions.indexOf(state.cacheLimitMb).coerceAtLeast(0).toFloat()
    }

    LaunchedEffect(viewModel) {
        viewModel.refreshCacheUsage()
        viewModel.events.collect { event ->
            when (event) {
                is StorageViewModel.Event.Message ->
                    snackbarHostState.showSnackbar(context.getString(event.stringRes))
                is StorageViewModel.Event.DeleteConsentRequired -> {
                    tracksAwaitingDeleteConsent = event.tracks
                    runCatching {
                        deleteConsentLauncher.launch(IntentSenderRequest.Builder(event.request).build())
                    }.onFailure {
                        tracksAwaitingDeleteConsent = null
                        snackbarHostState.showSnackbar(context.getString(R.string.storage_operation_failed))
                    }
                }
            }
        }
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(viewModel) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                delay(1_500)
                viewModel.refreshCacheUsage()
            }
        }
    }

    if (showClearCacheDialog) {
        AlertDialog(
            onDismissRequest = { showClearCacheDialog = false },
            title = { Text(stringResource(R.string.storage_clear_cache_title)) },
            text = { Text(stringResource(R.string.storage_clear_cache_message)) },
            confirmButton = {
                TextButton(onClick = {
                    showClearCacheDialog = false
                    viewModel.clearCache()
                }) { Text(stringResource(R.string.storage_clear_cache)) }
            },
            dismissButton = {
                TextButton(onClick = { showClearCacheDialog = false }) {
                    Text(stringResource(android.R.string.cancel))
                }
            },
        )
    }

    if (showDeleteDownloadsDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDownloadsDialog = false },
            title = { Text(stringResource(R.string.storage_delete_downloads_title)) },
            text = {
                Text(
                    stringResource(
                        R.string.storage_delete_downloads_message,
                        state.downloadCount,
                        Formatter.formatShortFileSize(context, state.downloadBytes),
                    ),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteDownloadsDialog = false
                        viewModel.deleteDownloadedMusic()
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) { Text(stringResource(R.string.storage_delete_downloads)) }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDownloadsDialog = false }) {
                    Text(stringResource(android.R.string.cancel))
                }
            },
        )
    }

    pendingCacheLimit?.let { newLimit ->
        AlertDialog(
            onDismissRequest = resetCacheLimitSelection,
            title = { Text(stringResource(R.string.storage_limit_warning_title)) },
            text = { Text(stringResource(R.string.storage_limit_warning)) },
            confirmButton = {
                TextButton(onClick = {
                    pendingCacheLimit = null
                    viewModel.setCacheLimit(newLimit)
                }) { Text(stringResource(R.string.storage_limit_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = resetCacheLimitSelection) {
                    Text(stringResource(android.R.string.cancel))
                }
            },
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_storage_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.storage_back))
                    }
                },
            )
        },
        snackbarHost = { MiniPlayerAwareSnackbarHost(snackbarHostState) },
    ) { insets ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(insets)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .padding(bottom = 92.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SkinCard(
                shape = storageCardShape,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
            ) {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        StorageIconBadge(
                            icon = Icons.Rounded.Album,
                            container = MaterialTheme.colorScheme.primaryContainer,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                stringResource(R.string.storage_cached_media),
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Medium,
                            )
                            Text(
                                stringResource(
                                    R.string.storage_cache_usage,
                                    Formatter.formatShortFileSize(context, state.cacheBytes),
                                    Formatter.formatShortFileSize(
                                        context,
                                        state.cacheLimitMb * CacheStoragePolicy.MEGABYTE_BYTES,
                                    ),
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Text(
                        stringResource(
                            R.string.storage_cache_artwork_usage,
                            Formatter.formatShortFileSize(context, state.artworkCacheBytes),
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        stringResource(
                            R.string.storage_cache_audio_usage,
                            Formatter.formatShortFileSize(context, state.streamedAudioCacheBytes),
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    LinearWavyProgressIndicator(
                        progress = {
                            (
                                state.cacheBytes.toFloat() /
                                    (state.cacheLimitMb * CacheStoragePolicy.MEGABYTE_BYTES).toFloat()
                            ).coerceIn(0f, 1f)
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(stringResource(R.string.storage_cache_limit), style = MaterialTheme.typography.titleSmall)
                    Text(
                        stringResource(
                            R.string.storage_cache_limit_summary,
                            Formatter.formatShortFileSize(
                                context,
                                cacheLimitOptions[sliderIndex.toInt().coerceIn(cacheLimitOptions.indices)] * CacheStoragePolicy.MEGABYTE_BYTES,
                            ),
                            Formatter.formatShortFileSize(
                                context,
                                CacheStoragePolicy.MAX_LIMIT_MB * CacheStoragePolicy.MEGABYTE_BYTES,
                            ),
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    LiquidSlider(
                        value = sliderIndex,
                        onValueChange = { sliderIndex = it },
                        onValueChangeFinished = {
                            val newLimit = cacheLimitOptions[sliderIndex.toInt().coerceIn(cacheLimitOptions.indices)]
                            if (newLimit != state.cacheLimitMb) {
                                val newLimitBytes = newLimit.toLong() * CacheStoragePolicy.MEGABYTE_BYTES
                                if (newLimitBytes < state.cacheBytes) pendingCacheLimit = newLimit
                                else viewModel.setCacheLimit(newLimit)
                            }
                        },
                        steps = cacheLimitOptions.size - 2,
                        valueRange = 0f..(cacheLimitOptions.size - 1).toFloat(),
                    )
                    Text(
                        stringResource(R.string.storage_quality_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (state.lastCacheClearAtEpochMs > 0L) {
                        Text(
                            stringResource(
                                R.string.storage_cache_last_cleared,
                                DateFormat.getDateTimeInstance().format(Date(state.lastCacheClearAtEpochMs)),
                                Formatter.formatShortFileSize(context, state.lastCacheClearFreedBytes),
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    FilledTonalButton(onClick = { showClearCacheDialog = true }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Rounded.DeleteSweep, contentDescription = null)
                        Text(stringResource(R.string.storage_clear_cache), modifier = Modifier.padding(start = 8.dp))
                    }
                }
            }

            SkinCard(
                shape = storageCardShape,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
            ) {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        StorageIconBadge(
                            icon = Icons.Rounded.MusicNote,
                            container = MaterialTheme.colorScheme.secondaryContainer,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                stringResource(R.string.storage_downloaded_music),
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Medium,
                            )
                            Text(
                                stringResource(
                                    R.string.storage_download_usage,
                                    state.downloadCount,
                                    Formatter.formatShortFileSize(context, state.downloadBytes),
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Button(
                        onClick = { showDeleteDownloadsDialog = true },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = state.downloadCount > 0,
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    ) {
                        Icon(Icons.Rounded.DeleteSweep, contentDescription = null)
                        Text(stringResource(R.string.storage_delete_downloads), modifier = Modifier.padding(start = 8.dp))
                    }
                    TextButton(onClick = onOpenDownloads, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Rounded.FolderOpen, contentDescription = null)
                        Text(stringResource(R.string.storage_manage_downloads), modifier = Modifier.padding(start = 8.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun StorageIconBadge(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    container: Color,
    tint: Color,
) {
    Box(
        modifier = Modifier
            .size(44.dp)
            .background(container, storageIconShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
    }
}

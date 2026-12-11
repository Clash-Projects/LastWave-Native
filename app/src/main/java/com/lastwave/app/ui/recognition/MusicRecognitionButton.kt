package com.lastwave.app.ui.recognition

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.QueuePlayNext
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.lastwave.app.R
import com.lastwave.app.data.recognition.AudioSourceDetector
import com.lastwave.app.data.recognition.RecognizedSong
import com.lastwave.app.ui.common.HeaderActionIcon

/**
 * Header action that listens to the room and identifies the playing song.
 * [key] keeps each screen's recognition state separate when several are composed
 * at once (pager tabs).
 */
@Composable
fun MusicRecognitionButton(key: String, onMatchSearch: ((String) -> Unit)? = null) {
    val viewModel: MusicRecognitionViewModel = hiltViewModel(key = key)
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current

    val mediaProjectionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            viewModel.startWithProjectionResult(context, result.resultCode, result.data!!, autoRoute = true)
        } else {
            // User declined the capture prompt: fall back gracefully to microphone
            viewModel.start(context = context)
        }
    }

    val startCaptureFlow = {
        val shouldUseInternal = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            AudioSourceDetector.shouldUseInternalPlaybackCapture(context)
        if (shouldUseInternal) {
            val mediaProjectionManager = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as? MediaProjectionManager
            val captureIntent = mediaProjectionManager?.createScreenCaptureIntent()
            if (captureIntent != null) {
                try {
                    mediaProjectionLauncher.launch(captureIntent)
                } catch (e: Exception) {
                    viewModel.start(context = context)
                }
            } else {
                viewModel.start(context = context)
            }
        } else {
            viewModel.start(context = context)
        }
    }

    val currentStartCaptureFlow by rememberUpdatedState(startCaptureFlow)
    DisposableEffect(context, viewModel) {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        var hadInternalRoute = AudioSourceDetector.shouldUseInternalPlaybackCapture(context)
        val callback = object : AudioDeviceCallback() {
            private fun onDevicesChanged() {
                val usesInternalRoute = AudioSourceDetector.shouldUseInternalPlaybackCapture(context)
                val connectedInternalRoute = usesInternalRoute && !hadInternalRoute
                hadInternalRoute = usesInternalRoute
                if (connectedInternalRoute && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
                    viewModel.state.value == RecognitionState.Listening &&
                    !viewModel.hasPlaybackCaptureGrant
                ) {
                    viewModel.dismiss(context)
                    currentStartCaptureFlow()
                }
            }

            override fun onAudioDevicesAdded(addedDevices: Array<AudioDeviceInfo>) = onDevicesChanged()
            override fun onAudioDevicesRemoved(removedDevices: Array<AudioDeviceInfo>) = onDevicesChanged()
        }
        audioManager?.registerAudioDeviceCallback(callback, Handler(Looper.getMainLooper()))
        onDispose { audioManager?.unregisterAudioDeviceCallback(callback) }
    }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startCaptureFlow() else viewModel.onPermissionDenied()
    }
    val begin = {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        if (granted) startCaptureFlow() else permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
    }

    HeaderActionIcon(Icons.Rounded.GraphicEq, stringResource(R.string.recognize_music), begin)

    if (state != RecognitionState.Idle) {
        RecognitionSheet(
            state = state,
            onRetry = begin,
            onDismiss = { viewModel.dismiss(context) },
            onOpenSettings = {
                context.startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
                viewModel.dismiss(context)
            },
            onPlay = { song ->
                // JellyWave: a host screen can take the match and search its own library instead of playing from YouTube.
                if (onMatchSearch != null) {
                    viewModel.dismiss(context)
                    onMatchSearch(listOf(song.title, song.artist).filter { it.isNotBlank() }.joinToString(" "))
                } else {
                    viewModel.playSong(song)
                }
            },
            onAddToQueue = viewModel::addToQueue,
            onPlayNext = viewModel::playNext,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RecognitionSheet(
    state: RecognitionState,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
    onOpenSettings: () -> Unit,
    onPlay: (RecognizedSong) -> Unit,
    onAddToQueue: (RecognizedSong) -> Unit,
    onPlayNext: (RecognizedSong) -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            when (state) {
                RecognitionState.Listening -> {
                    PulsingMic()
                    Text(stringResource(R.string.recognize_listening), style = MaterialTheme.typography.titleLarge)
                    Text(
                        stringResource(R.string.recognize_listening_hint),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    TextButton(onClick = onDismiss) { Text(stringResource(R.string.recognize_cancel)) }
                }
                RecognitionState.Identifying -> {
                    PulsingMic()
                    Text(stringResource(R.string.recognize_identifying), style = MaterialTheme.typography.titleLarge)
                    TextButton(onClick = onDismiss) { Text(stringResource(R.string.recognize_cancel)) }
                }
                is RecognitionState.Found -> {
                    val song = state.song
                    if (song.coverUrl != null) {
                        AsyncImage(
                            model = song.coverUrl,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(176.dp).clip(RoundedCornerShape(16.dp)),
                        )
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(song.title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        if (song.artist.isNotBlank()) {
                            Text(song.artist, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        if (!song.album.isNullOrBlank()) {
                            Text(song.album, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    state.error?.let { error ->
                        Text(
                            stringResource(error.messageRes()),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                            textAlign = TextAlign.Center,
                        )
                    }
                    if (state.isResolving) {
                        CircularProgressIndicator(modifier = Modifier.size(32.dp))
                        Text(stringResource(R.string.pd_loading), style = MaterialTheme.typography.bodyMedium)
                    } else {
                        Button(onClick = { onPlay(song) }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                            Text(stringResource(R.string.menu_quick_play), modifier = Modifier.padding(start = 8.dp))
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            RecognitionActionTile(
                                icon = Icons.Rounded.QueueMusic,
                                label = stringResource(R.string.menu_add_queue),
                                modifier = Modifier.weight(1f),
                                onClick = { onAddToQueue(song) },
                            )
                            RecognitionActionTile(
                                icon = Icons.Rounded.QueuePlayNext,
                                label = stringResource(R.string.menu_quick_play_next),
                                modifier = Modifier.weight(1f),
                                onClick = { onPlayNext(song) },
                            )
                        }
                    }
                    TextButton(onClick = onDismiss) { Text(stringResource(R.string.recognize_close)) }
                }
                is RecognitionState.Failed -> {
                    Text(
                        stringResource(state.error.messageRes()),
                        style = MaterialTheme.typography.bodyLarge,
                        textAlign = TextAlign.Center,
                    )
                    if (state.error == RecognitionError.PERMISSION) {
                        Button(onClick = onOpenSettings, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.recognize_open_settings))
                        }
                        TextButton(onClick = onRetry) { Text(stringResource(R.string.recognize_retry)) }
                    } else {
                        Button(onClick = onRetry, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.recognize_retry))
                        }
                    }
                    TextButton(onClick = onDismiss) { Text(stringResource(R.string.recognize_cancel)) }
                }
                RecognitionState.Idle -> Unit
            }
        }
    }
}

@Composable
private fun RecognitionActionTile(icon: ImageVector, label: String, modifier: Modifier, onClick: () -> Unit) {
    FilledTonalButton(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        modifier = modifier.heightIn(min = 64.dp),
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
            Text(label, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
        }
    }
}

/** Active-listening cue: the ring breathes while the microphone is open. */
@Composable
private fun PulsingMic() {
    val pulse = rememberInfiniteTransition(label = "listen")
    val scale by pulse.animateFloat(
        initialValue = 1f,
        targetValue = 1.5f,
        animationSpec = infiniteRepeatable(tween(1100), RepeatMode.Restart),
        label = "scale",
    )
    val alpha by pulse.animateFloat(
        initialValue = 0.45f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(tween(1100), RepeatMode.Restart),
        label = "alpha",
    )
    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(120.dp)) {
        Box(
            Modifier
                .size(72.dp)
                .scale(scale)
                .graphicsLayer { this.alpha = alpha }
                .background(MaterialTheme.colorScheme.primary, CircleShape),
        )
        Box(
            Modifier.size(72.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.Mic, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(40.dp))
        }
    }
}

private fun RecognitionError.messageRes() = when (this) {
    RecognitionError.PERMISSION -> R.string.recognize_error_permission
    RecognitionError.MICROPHONE -> R.string.recognize_error_mic
    RecognitionError.SILENCE -> R.string.recognize_error_silence
    RecognitionError.NO_MATCH -> R.string.recognize_error_no_match
    RecognitionError.RATE_LIMITED -> R.string.recognize_error_rate_limited
    RecognitionError.NETWORK -> R.string.recognize_error_network
    RecognitionError.PLAYBACK -> R.string.recognize_error_playback
}

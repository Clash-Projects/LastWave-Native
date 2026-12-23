package com.lastwave.app.tv

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.Alignment
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Icon
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lastwave.app.ui.recognition.MusicRecognitionViewModel
import com.lastwave.app.ui.recognition.RecognitionState

@Composable
internal fun TvRecognitionScreen(viewModel: MusicRecognitionViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val state by viewModel.state.collectAsStateWithLifecycle()
    val hasMic = context.packageManager.hasSystemFeature(PackageManager.FEATURE_MICROPHONE)
    var internalAudio by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf<String?>(null) }
    val projection = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            viewModel.startWithProjectionResult(context, result.resultCode, result.data!!)
        } else notice = "Audio capture was not allowed. Playback is unaffected."
    }
    val startCapture: () -> Unit = {
        if (internalAudio && Build.VERSION.SDK_INT >= 29) {
            val manager = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as? MediaProjectionManager
            runCatching { projection.launch(checkNotNull(manager).createScreenCaptureIntent()) }
                .onFailure { notice = "Internal audio capture is unavailable on this TV." }
        } else viewModel.start(context = context)
    }
    val microphone = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startCapture() else viewModel.onPermissionDenied()
    }
    val start: (Boolean) -> Unit = { internal ->
        internalAudio = internal
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) startCapture()
        else runCatching { microphone.launch(Manifest.permission.RECORD_AUDIO) }.onFailure { viewModel.onPermissionDenied() }
    }
    DisposableEffect(viewModel) { onDispose { viewModel.dismiss(context) } }
    val busy = state == RecognitionState.Listening || state == RecognitionState.Identifying
    BackHandler(busy) { viewModel.dismiss(context) }
    val found = state as? RecognitionState.Found
    TvRecognitionLayout(
        status = when (val current = state) {
            RecognitionState.Listening -> "Listening…"
            RecognitionState.Identifying -> "Identifying…"
            is RecognitionState.Found -> if (current.isResolving) "Opening song…" else current.error?.let { "This song could not be opened. Check your connection and try again." }
            is RecognitionState.Failed -> "Recognition: ${current.error.name.tvLabel()}. Try again or use Search."
            else -> notice ?: if (hasMic) null else "This TV has no microphone that apps can record from. You can still identify what this TV is playing."
        },
        busy = busy,
        title = found?.song?.title, artist = found?.song?.artist, cover = found?.song?.coverUrl,
        onPlay = { found?.let { viewModel.playSong(it.song) } },
        onCancel = { viewModel.dismiss(context) },
        onListen = if (hasMic) ({ start(false) }) else null,
        onDeviceAudio = if (Build.VERSION.SDK_INT >= 29) ({ start(true) }) else null,
    )
}

/** One thing in the middle: the microphone, or the song it found. */
@Composable
internal fun TvRecognitionLayout(
    status: String?,
    busy: Boolean,
    title: String?,
    artist: String?,
    cover: String?,
    onPlay: () -> Unit,
    onCancel: () -> Unit,
    onListen: (() -> Unit)?,
    onDeviceAudio: (() -> Unit)?,
) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize().padding(bottom = 27.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically)) {
        if (title != null) TvArtwork(cover, Modifier.size(220.dp), RoundedCornerShape(16.dp), sizePx = 600)
        else Box(Modifier.size(168.dp).background(if (busy) colors.primary else colors.primaryContainer, CircleShape), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.Mic, contentDescription = null, Modifier.size(72.dp), tint = if (busy) colors.onPrimary else colors.onPrimaryContainer)
        }
        Text(title ?: "Identify music", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(status ?: artist ?: "Find the name of a song playing near you or on this TV.", style = MaterialTheme.typography.titleMedium, color = colors.onSurfaceVariant, textAlign = TextAlign.Center)
        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            if (busy) TvButton("Cancel", onCancel, icon = Icons.Rounded.Close)
            else {
                if (title != null) TvButton("Play this song", onPlay, icon = Icons.Rounded.PlayArrow, selected = true)
                if (onListen != null) TvButton("Listen with microphone", onListen, icon = Icons.Rounded.Mic)
                if (onDeviceAudio != null) TvButton("Identify this TV's sound", onDeviceAudio, icon = Icons.Rounded.Tv)
            }
        }
    }
}

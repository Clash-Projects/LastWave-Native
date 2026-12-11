package com.lastwave.app.tv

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
import androidx.compose.foundation.lazy.LazyColumn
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
    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(20.dp), contentPadding = PaddingValues(16.dp)) {
        item { TvHeading("Identify music") }
        if (busy) {
            item { TvMessage(if (state == RecognitionState.Listening) "Listening…" else "Identifying…") }
            item { TvButton("Cancel", { viewModel.dismiss(context) }) }
        } else {
            if (hasMic) item { TvButton("Listen with microphone", { start(false) }) }
            else item { TvMessage("This TV has no microphone. A remote microphone is managed by Google Assistant and may not be available for recording.") }
            if (Build.VERSION.SDK_INT >= 29) item { TvButton("Identify device audio", { start(true) }) }
        }
        when (val current = state) {
            is RecognitionState.Found -> {
                if (current.isResolving) item { TvMessage("Opening song…") }
                if (current.error != null) item { TvMessage("This song could not be opened. Check your connection and try again.") }
                item { TvTrackRow(current.song.title, current.song.artist, current.song.coverUrl, { viewModel.playSong(current.song) }) }
                item { TvButton("Play this song", { viewModel.playSong(current.song) }) }
            }
            is RecognitionState.Failed -> item { TvMessage("Recognition: ${current.error.name.lowercase().replace('_', ' ')}. Try again or use Search.") }
            else -> Unit
        }
        notice?.let { item { TvMessage(it) } }
    }
}

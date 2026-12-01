package com.lastwave.app.tv

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lastwave.app.ui.auth.AuthViewModel
import com.lastwave.app.ui.navigation.Screen
import com.lastwave.app.ui.settings.SpotifyLoginViewModel
import com.lastwave.app.ui.settings.YouTubeLoginViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun TvLoginScreen(onNavigate: (String) -> Unit, viewModel: AuthViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var error by remember { mutableStateOf<String?>(null) }
    val restore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let {
            scope.launch {
                try {
                    val content = withContext(Dispatchers.IO) {
                        context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                    }
                    if (content != null) viewModel.restoreBackupOnly(content) else error = "Could not read backup."
                } catch (cancel: kotlinx.coroutines.CancellationException) { throw cancel }
                catch (failure: Exception) { error = failure.localizedMessage ?: "Could not open backup." }
            }
        }
    }
    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(20.dp), contentPadding = PaddingValues(16.dp)) {
        item { TvHeading("Welcome to LastWave") }
        item { Text("Your music, on the big screen. Use the directional pad to choose and press Select to open.") }
        item { TvButton("Continue as guest", viewModel::continueAsGuest) }
        item { TvButton("Connect YouTube Music", { onNavigate("tv_youtube_account") }) }
        item { TvButton("Restore a backup", {
            runCatching { restore.launch(arrayOf("application/json", "text/plain", "*/*")) }
                .onFailure { error = "A file picker is unavailable on this TV." }
        }) }
        item { TvButton("Open downloads", { onNavigate(Screen.Downloads.route) }) }
        error?.let { message -> item { TvMessage(message) } }
    }
}

@Composable
internal fun TvYouTubeAccountScreen(onNavigate: (String) -> Unit, viewModel: YouTubeLoginViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    // Session secrets deliberately never enter saveable state or diagnostic output.
    var cookies by remember { mutableStateOf("") }
    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(20.dp), contentPadding = PaddingValues(16.dp)) {
        item { TvHeading("YouTube Music") }
        item { Text("Sign in with the existing browser flow, or enter your exported session cookies using a keyboard. Cookies stay on this device.") }
        item { TvButton("Open browser sign-in", { onNavigate(Screen.YouTubeLogin.route) }) }
        item { OutlinedTextField(cookies, { cookies = it }, label = { Text("Session cookies") }, modifier = Modifier.fillMaxWidth(), visualTransformation = PasswordVisualTransformation()) }
        if (!state.verifying) item { TvButton("Connect", { viewModel.attemptCookieConnect(cookies); cookies = "" }) }
        if (state.verifying) item { TvMessage("Connecting…") }
        state.connectedName?.let { name -> item { TvMessage("Connected as $name") } }
        state.errorMessage?.let { message -> item { TvMessage(message, viewModel::dismissError) } }
    }
}

@Composable
internal fun TvSpotifyAccountScreen(onNavigate: (String) -> Unit, viewModel: SpotifyLoginViewModel = hiltViewModel()) {
    val connected by viewModel.isConnected.collectAsStateWithLifecycle()
    var cookie by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(20.dp), contentPadding = PaddingValues(16.dp)) {
        item { TvHeading("Spotify") }
        item { TvMessage(if (connected) "Connected" else "Connect to import playlists and use Spotify Canvas.") }
        item { TvButton("Open browser sign-in", { onNavigate(Screen.SpotifyLogin.route) }) }
        item { OutlinedTextField(cookie, { cookie = it }, label = { Text("sp_dc cookie") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth()) }
        if (!busy) item { TvButton("Connect", {
            busy = true
            viewModel.saveSpdc(cookie) { outcome ->
                busy = false
                cookie = ""
                message = when (outcome) {
                    SpotifyLoginViewModel.Outcome.CONNECTED -> "Connected"
                    SpotifyLoginViewModel.Outcome.SESSION_REFUSED -> "Spotify refused this session. Sign in again and export a new cookie."
                    SpotifyLoginViewModel.Outcome.FAILED -> "Could not save session."
                }
            }
        }) }
        if (connected) item { TvButton("Disconnect", viewModel::clearConnection) }
        if (busy) item { TvMessage("Connecting…") }
        message?.let { item { TvMessage(it) } }
    }
}

package com.lastwave.app.tv

import android.content.Context
import android.content.ContextWrapper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel as composeViewModel
import com.lastwave.app.R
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
    TvWelcomeLayout(
        error = error,
        actions = listOf(
            TvPageAction("Continue as guest", Icons.Rounded.PlayArrow) { viewModel.continueAsGuest() },
            TvPageAction("Connect YouTube Music", Icons.Rounded.AccountCircle) { onNavigate("tv_youtube_account") },
            TvPageAction("Restore a backup", Icons.Rounded.Restore) {
                runCatching { restore.launch(arrayOf("application/json", "text/plain", "*/*")) }
                    .onFailure { error = "A file picker is unavailable on this TV." }
            },
            TvPageAction("Open downloads", Icons.Rounded.Download) { onNavigate(Screen.Downloads.route) },
        ),
    )
}

@Composable
internal fun TvWelcomeLayout(error: String?, actions: List<TvPageAction>) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxSize().padding(end = 60.dp), horizontalArrangement = Arrangement.spacedBy(64.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(painterResource(R.drawable.ic_lastwave_logo_mono), contentDescription = null, Modifier.size(96.dp), tint = colors.primary)
            Text("LastWave", style = MaterialTheme.typography.displayMedium, fontWeight = FontWeight.Bold)
            Text("Your music, on the big screen.", style = MaterialTheme.typography.titleLarge, color = colors.onSurfaceVariant)
            Text("Move with the arrows and press OK to choose.", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
        Column(Modifier.width(340.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            actions.forEachIndexed { index, action ->
                TvButton(action.label, action.onClick, Modifier.fillMaxWidth(), action.icon, selected = index == 0)
            }
            if (error != null) Text(error, style = MaterialTheme.typography.bodySmall, color = colors.error)
        }
    }
}

@Composable
internal fun TvYouTubeAccountScreen(viewModel: YouTubeLoginViewModel = hiltViewModel(LocalContext.current.tvAuthOwner())) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    // Session secrets deliberately never enter saveable state or diagnostic output.
    var cookies by remember { mutableStateOf("") }
    var browser by remember { mutableStateOf(false) }
    var browserAttempt by remember { mutableStateOf(false) }
    LaunchedEffect(browserAttempt, state.verifying, state.connectedName, state.errorMessage) {
        if (browserAttempt && !state.verifying && state.connectedName != null && state.errorMessage == null) {
            browser = false
            browserAttempt = false
        }
    }
    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(20.dp), contentPadding = PaddingValues(16.dp)) {
        item { TvHeading("YouTube Music") }
        item { Text("Sign in with the remote, or enter exported session cookies using a keyboard. Cookies stay on this device.") }
        if (!state.verifying) item { TvButton("Open browser sign-in", { browserAttempt = false; viewModel.dismissError(); browser = true }) }
        item { OutlinedTextField(cookies, { cookies = it }, label = { Text("Session cookies") }, modifier = Modifier.fillMaxWidth(), visualTransformation = PasswordVisualTransformation(), maxLines = 3) }
        if (!state.verifying && cookies.isNotBlank()) item { TvButton("Connect", { viewModel.attemptCookieConnect(cookies); cookies = "" }) }
        if (state.verifying) item { TvMessage("Connecting…") }
        state.connectedName?.let { name -> item { TvMessage("Connected as $name") } }
        state.errorMessage?.let { message -> item { TvMessage(message, viewModel::dismissError) } }
    }
    if (browser) TvBrowserLoginDialog(
        provider = TvLoginProvider.YOUTUBE,
        busy = state.verifying,
        status = state.errorMessage ?: state.connectedName?.let { "Connected as $it" },
        onCookie = { browserAttempt = true; viewModel.attemptConnect(it) },
        onDismiss = { browser = false },
    )
}

@Composable
internal fun TvSpotifyAccountScreen(viewModel: SpotifyLoginViewModel = hiltViewModel(LocalContext.current.tvAuthOwner())) {
    val connected by viewModel.isConnected.collectAsStateWithLifecycle()
    val operation: TvSpotifySignInState = composeViewModel(viewModelStoreOwner = LocalContext.current.tvAuthOwner())
    var cookie by remember { mutableStateOf("") }
    var browser by remember { mutableStateOf(false) }
    val busy = operation.busy
    val message = when (operation.outcome) {
        SpotifyLoginViewModel.Outcome.CONNECTED -> "Connected"
        SpotifyLoginViewModel.Outcome.SESSION_REFUSED -> "Spotify refused this session. Sign in again or enter a fresh cookie."
        SpotifyLoginViewModel.Outcome.FAILED -> "Could not save session."
        null -> null
    }
    val connect: (String) -> Unit = { operation.connect(viewModel, it) }
    LaunchedEffect(operation.outcome) {
        if (operation.outcome != null && operation.outcome != SpotifyLoginViewModel.Outcome.FAILED) cookie = ""
        if (operation.outcome == SpotifyLoginViewModel.Outcome.CONNECTED) browser = false
    }
    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(20.dp), contentPadding = PaddingValues(16.dp)) {
        item { TvHeading("Spotify") }
        item { TvMessage(if (connected) "Connected" else "Connect to import playlists and use Spotify Canvas.") }
        if (!busy) item { TvButton("Open browser sign-in", { operation.clearOutcome(); browser = true }) }
        item { OutlinedTextField(cookie, { cookie = it }, label = { Text("sp_dc cookie") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth()) }
        if (!busy && cookie.isNotBlank()) item { TvButton("Connect", { connect(cookie) }) }
        if (connected && !busy) item { TvButton("Disconnect", viewModel::clearConnection) }
        if (busy) item { TvMessage("Connecting…") }
        message?.let { item { TvMessage(it) } }
    }
    if (browser) TvBrowserLoginDialog(
        provider = TvLoginProvider.SPOTIFY,
        busy = busy,
        status = message,
        onCookie = connect,
        onDismiss = { browser = false },
    )
}

internal class TvSpotifySignInState : ViewModel() {
    var busy by mutableStateOf(false)
        private set
    var outcome by mutableStateOf<SpotifyLoginViewModel.Outcome?>(null)
        private set

    fun clearOutcome() { outcome = null }

    fun connect(viewModel: SpotifyLoginViewModel, cookie: String) {
        if (busy) return
        busy = true
        outcome = null
        viewModel.saveSpdc(cookie.trim()) {
            busy = false
            outcome = it
        }
    }
}

// Authentication must finish even when the user navigates away from its TV screen.
private fun Context.tvAuthOwner(): TvActivity {
    var context = this
    while (context is ContextWrapper) {
        if (context is TvActivity) return context
        context = context.baseContext
    }
    error("TV sign-in requires TvActivity")
}

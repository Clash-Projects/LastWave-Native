package com.lastwave.app.tv

import android.content.Context
import android.content.ContextWrapper
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lastwave.app.R
import com.lastwave.app.ui.auth.AuthViewModel
import com.lastwave.app.ui.auth.WebAuthState
import com.lastwave.app.ui.navigation.Screen
import com.lastwave.app.ui.settings.SettingsViewModel
import com.lastwave.app.ui.settings.YouTubeLoginViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun TvLoginScreen(onNavigate: (String) -> Unit, viewModel: AuthViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var error by remember { mutableStateOf<String?>(null) }
    val auth by viewModel.webAuthState.collectAsStateWithLifecycle()
    val restoring = auth == WebAuthState.RestoringBackup
    val restore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let {
            scope.launch {
                try {
                    val content = withContext(Dispatchers.IO) {
                        context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                    }
                    if (content != null) viewModel.restoreBackupOnly(content) else error = "Could not read that backup."
                } catch (cancel: kotlinx.coroutines.CancellationException) { throw cancel }
                catch (failure: Exception) { error = "Could not open that backup. Choose the file again." }
            }
        }
    }
    TvWelcomeLayout(
        error = error ?: (auth as? WebAuthState.Error)?.message,
        actions = listOf(
            TvPageAction("Continue as guest", Icons.Rounded.PlayArrow) { if (!restoring) viewModel.continueAsGuest() },
            TvPageAction("Connect YouTube Music", Icons.Rounded.AccountCircle) { onNavigate("tv_youtube_account") },
            TvPageAction(if (restoring) "Restoring your backup…" else "Restore a backup", Icons.Rounded.Restore) {
                if (restoring) return@TvPageAction
                error = null
                viewModel.dismissError()
                runCatching { restore.launch(arrayOf("application/json", "text/plain", "*/*")) }
                    .onFailure { error = TV_NO_FILE_APP }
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
internal fun TvYouTubeAccountScreen(
    viewModel: YouTubeLoginViewModel = hiltViewModel(LocalContext.current.tvAuthOwner()),
    settings: SettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val account by settings.ytConnection.collectAsStateWithLifecycle()
    val ui by settings.uiState.collectAsStateWithLifecycle()
    val back = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
    // Session secrets deliberately never enter saveable state or diagnostic output.
    var cookies by remember { mutableStateOf("") }
    var browser by remember { mutableStateOf(false) }
    var browserAttempt by remember { mutableStateOf(false) }
    var leaving by remember { mutableStateOf(false) }
    LaunchedEffect(browserAttempt, state.verifying, state.connectedName, state.errorMessage) {
        if (browserAttempt && !state.verifying && state.connectedName != null && state.errorMessage == null) {
            browser = false
            browserAttempt = false
        }
    }
    val name = account.accountName.ifBlank { state.connectedName ?: "your account" }
    TvYouTubeAccountLayout(
        status = when {
            state.verifying -> "Connecting"
            account.isConnected -> "Connected as $name"
            else -> "Sign in to see your playlists, likes and mixes here."
        },
        connected = account.isConnected, busy = state.verifying, error = state.errorMessage,
        cookies = cookies, onCookies = { cookies = it },
        onSignIn = { if (!state.verifying) { browserAttempt = false; viewModel.dismissError(); browser = true } },
        onConnect = { if (!state.verifying) { viewModel.attemptCookieConnect(cookies); cookies = "" } },
        onSignOut = { leaving = true }, onDone = { back?.onBackPressed() },
    )
    if (browser) TvBrowserLoginDialog(
        provider = TvLoginProvider.YOUTUBE,
        busy = state.verifying,
        status = state.errorMessage,
        onCookie = { browserAttempt = true; viewModel.attemptConnect(it) },
        onDismiss = { browser = false },
    )
    if (leaving) TvConfirmDialog("Sign out of YouTube Music?", "Playlists from your account leave this TV. Your account itself is not changed.", "Sign out", { leaving = false }) {
        settings.disconnectYouTube()
    }
    ui.toastMessage?.let { TvNoticeDialog(it, settings::dismissToast) }
}

@Composable
internal fun TvYouTubeAccountLayout(
    status: String, connected: Boolean, busy: Boolean, error: String?, cookies: String, onCookies: (String) -> Unit,
    onSignIn: () -> Unit, onConnect: () -> Unit, onSignOut: () -> Unit, onDone: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(16.dp), contentPadding = PaddingValues(start = 6.dp, end = 6.dp, bottom = 40.dp)) {
        item(key = "title") { TvHeading("YouTube Music") }
        item(key = "status") { if (busy) TvWorkLine(status) else Text(status, style = MaterialTheme.typography.bodyLarge) }
        if (error != null && !busy) item(key = "error") { Text(error, style = MaterialTheme.typography.bodyLarge, color = colors.error) }
        if (connected) item(key = "done") { TvButton("Done", onDone, Modifier.width(300.dp), Icons.Rounded.Check) }
        item(key = "sign_in") { TvButton(if (connected) "Use another account" else "Sign in", onSignIn, Modifier.width(300.dp), Icons.Rounded.AccountCircle) }
        if (connected) item(key = "sign_out") { TvButton("Sign out", onSignOut, Modifier.width(300.dp), Icons.AutoMirrored.Rounded.Logout) }
        else {
            item(key = "cookies_title") { Text("Or, with a keyboard, paste the cookies of a signed-in browser. They stay on this TV.", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant) }
            item(key = "cookies") { TvTextField(cookies, onCookies, "Session cookies", secret = true, onDone = { if (cookies.isNotBlank()) onConnect() }) }
            if (cookies.isNotBlank()) item(key = "connect") { TvButton("Connect", onConnect) }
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

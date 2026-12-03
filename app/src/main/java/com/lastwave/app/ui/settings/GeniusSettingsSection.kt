package com.lastwave.app.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FormatQuote
import androidx.compose.material.icons.filled.Logout
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lastwave.app.data.behind.GeniusClient
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class GeniusViewModel @Inject constructor(val client: GeniusClient) : ViewModel()

/** Genius token for lyric annotations in "Behind the song". */
@Composable
fun GeniusSettingsSection(vm: GeniusViewModel = hiltViewModel()) {
    val connected by vm.client.connected.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf(false) }
    val primary = MaterialTheme.colorScheme.primaryContainer
    val onPrimary = MaterialTheme.colorScheme.onPrimaryContainer

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionLabel("Genius")
        SettingsGroup(rowCount = if (connected) 2 else 1) { index, position ->
            when (index) {
                0 -> SettingsActionCard(
                    icon = Icons.Filled.FormatQuote, iconContainer = primary, iconTint = onPrimary,
                    title = "Lyric annotations",
                    subtitle = if (connected) "Connected. Annotations and stories show in Behind the song." else "Not connected. Add a free Genius token to see what lyrics mean.",
                    onClick = { editing = true }, position = position,
                )
                else -> SettingsActionCard(
                    icon = Icons.Filled.Logout, iconContainer = primary, iconTint = onPrimary,
                    title = "Disconnect", subtitle = "Forget the token", danger = true,
                    onClick = { vm.client.disconnect() }, position = position,
                )
            }
        }
    }
    if (editing) {
        val scope = rememberCoroutineScope()
        val uri = LocalUriHandler.current
        var token by remember { mutableStateOf("") }
        var busy by remember { mutableStateOf(false) }
        var error by remember { mutableStateOf<String?>(null) }
        AlertDialog(
            onDismissRequest = { editing = false },
            title = { Text("Genius") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Create a free API client at genius.com/api-clients (any name and URL), then generate a Client Access Token and paste it here.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    TextButton(onClick = { runCatching { uri.openUri("https://genius.com/api-clients") } }) { Text("Open genius.com/api-clients") }
                    OutlinedTextField(
                        token, { token = it }, label = { Text("Client access token") }, singleLine = true,
                        visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth(),
                    )
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !busy && token.isNotBlank(),
                    onClick = {
                        busy = true; error = null
                        scope.launch {
                            val err = vm.client.connect(token)
                            busy = false
                            if (err == null) editing = false else error = err
                        }
                    },
                ) { Text(if (busy) "Checking…" else "Connect") }
            },
            dismissButton = { TextButton(onClick = { editing = false }) { Text("Cancel") } },
        )
    }
}

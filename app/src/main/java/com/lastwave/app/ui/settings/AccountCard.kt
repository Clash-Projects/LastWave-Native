package com.lastwave.app.ui.settings

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.lastwave.app.data.account.AccountSync
import kotlinx.coroutines.launch

/**
 * One account: your Jellyfin sign-in carries your other connections (Last.fm, Spotify, YouTube Music, ListenBrainz, Genius,
 * DroppedNeedle) and JellyWave settings, encrypted on your own server. Signing in on a new phone restores them.
 */
@Composable
fun AccountCard() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val acc = remember { AccountSync.get(context) }
    var last by remember { mutableStateOf(acc.lastBackup()) }
    var busy by remember { mutableStateOf(false) }
    var ask by remember { mutableStateOf<String?>(null) } // "restore" or "backup"
    var pw by remember { mutableStateOf("") }
    fun toast(t: String) = Toast.makeText(context, t, Toast.LENGTH_LONG).show()

    fun backup(password: String?) {
        busy = true
        scope.launch {
            val s = acc.session()
            val ok = s != null && acc.push(s, password, force = true)
            last = acc.lastBackup(); busy = false
            if (s == null) toast("Sign in to Jellyfin first")
            else if (ok) toast("Connections saved to your account")
            else if (password == null && !acc.hasKey()) ask = "backup"
            else toast("Couldn't save (server unreachable?)")
        }
    }

    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("One account", style = MaterialTheme.typography.titleMedium)
            Text(
                "Your Jellyfin sign-in keeps your other connections and JellyWave settings, encrypted with your password, on your own server. " +
                    "Sign in on a new phone and they come back. Spotify and YouTube sign-ins can expire and may need a refresh.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                if (last > 0) "Last saved " + android.text.format.DateUtils.getRelativeTimeSpanString(last, System.currentTimeMillis(), android.text.format.DateUtils.MINUTE_IN_MILLIS)
                else "Not saved yet",
                style = MaterialTheme.typography.labelMedium,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(enabled = !busy, onClick = { if (acc.hasKey()) backup(null) else ask = "backup" }) { Text(if (busy) "Saving…" else "Save now") }
                TextButton(enabled = !busy, onClick = { ask = "restore" }) { Text("Restore here") }
            }
            TextButton(enabled = !busy, onClick = { ask = "backup" }) { Text("Changed my Jellyfin password") }
        }
    }

    ask?.let { mode ->
        AlertDialog(
            onDismissRequest = { ask = null; pw = "" },
            title = { Text(if (mode == "restore") "Restore from your account" else "Your Jellyfin password") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        if (mode == "restore") "Enter the Jellyfin password the account was saved with. This replaces the connections and settings on this phone."
                        else "It unlocks the encrypted copy. It is not stored, only a key made from it.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    OutlinedTextField(value = pw, onValueChange = { pw = it }, singleLine = true, visualTransformation = PasswordVisualTransformation())
                }
            },
            confirmButton = {
                TextButton(enabled = pw.isNotEmpty() && !busy, onClick = {
                    val p = pw; pw = ""; ask = null
                    if (mode == "backup") backup(p) else {
                        busy = true
                        scope.launch {
                            val s = acc.session()
                            val r = if (s == null) AccountSync.Pull.FAILED else acc.pull(s, p, overwrite = true)
                            last = acc.lastBackup(); busy = false
                            toast(
                                when (r) {
                                    AccountSync.Pull.OK -> "Restored. Reopen the app to see everything."
                                    AccountSync.Pull.NONE -> "Nothing saved on this server yet"
                                    AccountSync.Pull.WRONG_PASSWORD -> "That password doesn't open it (use the one it was saved with)"
                                    AccountSync.Pull.FAILED -> "Couldn't reach the server"
                                },
                            )
                        }
                    }
                }) { Text(if (mode == "restore") "Restore" else "Save") }
            },
            dismissButton = { TextButton(onClick = { ask = null; pw = "" }) { Text("Cancel") } },
        )
    }
}

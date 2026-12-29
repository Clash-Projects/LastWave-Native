package com.lastwave.app.ui.settings

import com.lastwave.app.ui.skin.SkinCard
import com.lastwave.app.ui.skin.SkinCornerShape
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import com.lastwave.app.ui.theme.ThemedButton as Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import com.lastwave.app.ui.theme.ThemedOutlinedButton as OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import com.lastwave.app.ui.theme.ThemedTextButton as TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lastwave.app.data.scrobbler.LastFmTransferViewModel
import com.lastwave.app.data.scrobbler.ScrobblerAccount
import com.lastwave.app.ui.common.ExpressiveMotion
import com.lastwave.app.ui.theme.ExpressivePillShape

@Composable
internal fun LastFmTransferCard(
    listenBrainz: ScrobblerAccount,
    onConnectListenBrainz: () -> Unit,
    viewModel: LastFmTransferViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val session by viewModel.session.collectAsStateWithLifecycle()
    var user by rememberSaveable { mutableStateOf<String?>(null) }
    val username = user ?: session.username

    SkinCard(
        shape = CardOuterShape,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        modifier = Modifier.fillMaxWidth().animateContentSize(ExpressiveMotion.spatialDefault()),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Copy Last.fm history", style = MaterialTheme.typography.titleMedium)
            Text(
                "Copies every scrobble from a Last.fm profile, with its original date, to this phone or to your " +
                    "ListenBrainz account. Running it again won't create duplicates.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedTextField(
                value = username,
                onValueChange = { user = it },
                label = { Text("Last.fm username") },
                singleLine = true,
                enabled = !state.running,
                shape = SkinCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth(),
            )
            if (listenBrainz.connected) {
                Text(
                    "ListenBrainz: ${listenBrainz.user}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Text(
                    "Connect ListenBrainz to also copy them there.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TextButton(onClick = onConnectListenBrainz) { Text("Connect ListenBrainz") }
            }
            if (state.running) {
                if (state.total > 0) {
                    LinearProgressIndicator(
                        progress = { (state.imported + state.skipped).toFloat() / state.total },
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                OutlinedButton(onClick = viewModel::cancel, shape = ExpressivePillShape, modifier = Modifier.fillMaxWidth()) {
                    Text("Cancel")
                }
            } else {
                Button(
                    onClick = { viewModel.start(username, toPhone = true) },
                    enabled = username.isNotBlank(),
                    shape = ExpressivePillShape,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Save to this phone") }
                if (listenBrainz.connected) {
                    OutlinedButton(
                        onClick = { viewModel.start(username) },
                        enabled = username.isNotBlank(),
                        shape = ExpressivePillShape,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Copy to ListenBrainz") }
                }
            }
            state.message?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

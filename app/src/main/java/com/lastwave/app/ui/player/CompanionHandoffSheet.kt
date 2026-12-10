package com.lastwave.app.ui.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.lastwave.app.R
import com.lastwave.app.data.companion.CompanionClient
import com.lastwave.app.data.companion.CompanionCredentials
import com.lastwave.app.data.companion.CompanionHandoffController
import com.lastwave.app.data.companion.HandoffPlaybackAdapter
import com.lastwave.app.data.companion.ResolvedHandoff
import com.lastwave.app.playback.MusicPlayer
import com.lastwave.app.playback.MusicPlayerState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CompanionHandoffSheet(
    credentials: CompanionCredentials,
    player: MusicPlayer,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val client = remember(credentials) { CompanionClient(credentials.endpoint, credentials.token) }
    val controller = remember(player) {
        CompanionHandoffController(
            playback = object : HandoffPlaybackAdapter {
                override fun currentState(): MusicPlayerState = player.state.value
                override fun pauseLocal() = player.pause()
                override fun applyHandoff(handoff: ResolvedHandoff) {
                    player.applyHandoff(
                        tracks = handoff.queue,
                        startIndex = handoff.currentIndex,
                        positionMs = handoff.positionMs,
                        isPlaying = handoff.isPlaying,
                        shuffle = handoff.shuffle,
                        repeatMode = handoff.repeatMode,
                        sourceLabel = handoff.sourceLabel,
                    )
                }
            },
        )
    }

    var busy by remember { mutableStateOf(false) }
    var statusRes by remember { mutableStateOf<Int?>(null) }
    var errorRes by remember { mutableStateOf<Int?>(null) }
    val address = "${credentials.endpoint.host}:${credentials.endpoint.port}"

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(Icons.Rounded.Devices, contentDescription = null, modifier = Modifier.size(22.dp))
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.companion_handoff_title), style = MaterialTheme.typography.titleMedium)
                    Text(address, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (busy) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Button(
                    enabled = !busy,
                    onClick = {
                        busy = true
                        statusRes = null
                        errorRes = null
                        scope.launch {
                            try {
                                controller.pushToDesktop(client).fold(
                                    onSuccess = { statusRes = R.string.companion_handoff_pushed },
                                    onFailure = { error ->
                                        if (error is CancellationException) throw error
                                        errorRes = if (error is IllegalStateException) {
                                            R.string.companion_handoff_nothing_local
                                        } else {
                                            R.string.companion_handoff_failed
                                        }
                                    },
                                )
                            } finally {
                                busy = false
                            }
                        }
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(R.string.companion_handoff_push))
                }
                OutlinedButton(
                    enabled = !busy,
                    onClick = {
                        busy = true
                        statusRes = null
                        errorRes = null
                        scope.launch {
                            try {
                                controller.pullFromDesktop(client, pauseSource = true).fold(
                                    onSuccess = { statusRes = R.string.companion_handoff_pulled },
                                    onFailure = { error ->
                                        if (error is CancellationException) throw error
                                        errorRes = if (error is IllegalStateException) {
                                            R.string.companion_handoff_nothing_desktop
                                        } else {
                                            R.string.companion_handoff_failed
                                        }
                                    },
                                )
                            } finally {
                                busy = false
                            }
                        }
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(R.string.companion_handoff_pull))
                }
            }

            statusRes?.let { Text(stringResource(it), style = MaterialTheme.typography.bodySmall) }
            errorRes?.let { Text(stringResource(it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
            Spacer(Modifier.height(12.dp))
        }
    }
}

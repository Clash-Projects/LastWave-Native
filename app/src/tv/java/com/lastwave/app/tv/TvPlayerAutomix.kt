package com.lastwave.app.tv

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lastwave.app.playback.MusicPlayer
import com.lastwave.app.playback.automix.api.BlendPhase
import com.lastwave.app.playback.automix.api.DeckBlendTelemetry
import com.lastwave.app.playback.automix.api.ThermalProfile
import com.lastwave.app.playback.automix.api.TransitionDurationMode
import com.lastwave.app.ui.player.PlayerViewModel
import com.lastwave.app.ui.player.automix.AutoMixDeckView
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.sample
import kotlinx.coroutines.FlowPreview

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TvAutomixScreen(onNavigate: (String) -> Unit, viewModel: TvPlayerViewModel = hiltViewModel()) {
    val playerViewModel: PlayerViewModel = LocalTvPlayerViewModel.current ?: hiltViewModel()
    val mix by viewModel.autoMix.collectAsStateWithLifecycle()
    val settings by playerViewModel.settings.collectAsStateWithLifecycle()
    val error by viewModel.message.collectAsStateWithLifecycle()
    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item { TvHeading("Automix") }
        item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                TvButton("Now playing", { onNavigate("tv_player") })
                TvButton(if (mix.autoMixEnabled) "Automix: On" else "Automix: Off", { viewModel.setAutoMix(!mix.autoMixEnabled) })
                TvButton("Duration: ${if (mix.durationMode == TransitionDurationMode.AUTO) "Auto" else "Manual"}", {
                    viewModel.setDurationMode(if (mix.durationMode == TransitionDurationMode.AUTO) TransitionDurationMode.MANUAL else TransitionDurationMode.AUTO)
                })
            }
        }
        if (mix.durationMode == TransitionDurationMode.MANUAL) item {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Target transition: ${mix.targetDurationSeconds} seconds", style = MaterialTheme.typography.titleLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    TvButton("Shorter transition${if (mix.targetDurationSeconds == 12) " (minimum)" else ""}", { viewModel.setDuration(mix.targetDurationSeconds - 1) })
                    TvButton("Longer transition${if (mix.targetDurationSeconds == 30) " (maximum)" else ""}", { viewModel.setDuration(mix.targetDurationSeconds + 1) })
                }
            }
        }
        item {
            TvButton(if (mix.spectralFilterSweepsEnabled) "Spectral sweeps: On" else "Spectral sweeps: Off", {
                viewModel.setSweeps(!mix.spectralFilterSweepsEnabled)
            })
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Thermal profile: ${mix.thermalProfile.name.lowercase()}", style = MaterialTheme.typography.titleLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    ThermalProfile.entries.forEach { profile ->
                        TvButton(profile.name.lowercase().replaceFirstChar { it.uppercase() }, { viewModel.setThermalProfile(profile) })
                    }
                }
            }
        }
        item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                TvButton("Crossfade: ${if (settings.crossfadeEnabled) "On" else "Off"}", { viewModel.setCrossfade(!settings.crossfadeEnabled) })
                if (settings.crossfadeEnabled) {
                    TvButton("Crossfade: ${settings.crossfadeSeconds}s", { viewModel.setCrossfadeSeconds(if (settings.crossfadeSeconds >= 12) 1 else settings.crossfadeSeconds + 1) })
                }
            }
        }
        item { TvMixTelemetry(playerViewModel.player) }
        error?.let { item { Text(it, style = MaterialTheme.typography.bodyLarge) } }
    }
}

@Composable
@OptIn(FlowPreview::class)
private fun TvMixTelemetry(player: MusicPlayer) {
    val telemetryFlow = remember(player) { player.state.map { it.deckBlendTelemetry }.distinctUntilChanged().sample(100L) }
    val telemetry by telemetryFlow.collectAsStateWithLifecycle(initialValue = DeckBlendTelemetry.IDLE)
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        TvHeading("Live transition")
        Text("Phase: ${telemetry.phase.name.lowercase().replace('_', ' ')}", style = MaterialTheme.typography.titleMedium)
        Text("Transition: ${telemetry.activeTransitionStyle.name.lowercase().replace('_', ' ')}", style = MaterialTheme.typography.titleMedium)
        telemetry.syncedBpm?.let { Text("Tempo: %.1f BPM".format(it), style = MaterialTheme.typography.titleMedium) }
        telemetry.harmonicKeyPair?.let { Text("Harmonic keys: $it", style = MaterialTheme.typography.titleMedium) }
        telemetry.incomingTrackPreview?.let { incoming ->
            Text("Incoming: ${incoming.title} · ${incoming.artist}", style = MaterialTheme.typography.titleMedium)
        }
        if (telemetry.isArmedOrBlending) {
            LinearProgressIndicator(progress = { telemetry.clampedProgress }, modifier = Modifier.fillMaxWidth())
            Text("Vocal protection: ${if (telemetry.isVocalProtected) "Active" else "Inactive"}", style = MaterialTheme.typography.bodyLarge)
        }
        val view = telemetry.view
        if (view != null) {
            TvMixDecks(player, telemetry)
        } else if (telemetry.phase == BlendPhase.IDLE) {
            Text("Queue two songs to see the engine's next transition here.", style = MaterialTheme.typography.bodyLarge)
        }
    }
}

@Composable
private fun TvMixDecks(player: MusicPlayer, telemetry: DeckBlendTelemetry) {
    val view = telemetry.view ?: return
    val progress by player.progressState.collectAsStateWithLifecycle()
    val head = when (telemetry.phase) {
        BlendPhase.BLENDING -> view.cueOutMs + telemetry.clampedProgress * view.overlapMs.toDouble()
        BlendPhase.MIX_COMPLETED -> (view.cueOutMs + view.overlapMs).toDouble()
        else -> progress.positionMs.toDouble()
    }
    AutoMixDeckView(view, head, Modifier.fillMaxWidth().height(380.dp))
}

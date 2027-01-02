package com.lastwave.app.tv

import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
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
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.sample

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TvAutomixScreen(onNavigate: (String) -> Unit, viewModel: TvPlayerViewModel = hiltViewModel()) {
    val playerViewModel: PlayerViewModel = LocalTvPlayerViewModel.current ?: hiltViewModel()
    val mix by viewModel.autoMix.collectAsStateWithLifecycle()
    val settings by playerViewModel.settings.collectAsStateWithLifecycle()
    val error by viewModel.message.collectAsStateWithLifecycle()
    var choosing by remember { mutableStateOf(false) }
    LazyColumn(Modifier.fillMaxSize().focusRestorer(), verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(start = 4.dp, end = 4.dp, bottom = 40.dp)) {
        item { TvHeading("Automix") }
        item { TvSettingRow("Automix", enabled(mix.autoMixEnabled), { viewModel.setAutoMix(!mix.autoMixEnabled) }) }
        item {
            TvSettingRow("Transition length", if (mix.durationMode == TransitionDurationMode.AUTO) "Automatic" else "Set by you", {
                viewModel.setDurationMode(if (mix.durationMode == TransitionDurationMode.AUTO) TransitionDurationMode.MANUAL else TransitionDurationMode.AUTO)
            })
        }
        if (mix.durationMode == TransitionDurationMode.MANUAL) item {
            TvSliderRow("Length", mix.targetDurationSeconds.toFloat(), 12f..30f, 1f, "${mix.targetDurationSeconds} s") { viewModel.setDuration(it.toInt()) }
        }
        item { TvSettingRow("Spectral sweeps", enabled(mix.spectralFilterSweepsEnabled), { viewModel.setSweeps(!mix.spectralFilterSweepsEnabled) }) }
        item { TvSettingRow("Thermal profile", mix.thermalProfile.name.tvLabel(), { choosing = true }) }
        item { TvSettingRow("Crossfade", enabled(settings.crossfadeEnabled), { viewModel.setCrossfade(!settings.crossfadeEnabled) }) }
        if (settings.crossfadeEnabled) item {
            TvSliderRow("Crossfade length", settings.crossfadeSeconds.toFloat(), 1f..12f, 1f, "${settings.crossfadeSeconds} s") { viewModel.setCrossfadeSeconds(it.toInt()) }
        }
        item { TvMixTelemetry(playerViewModel.player) }
        error?.let { item { Text(it, style = MaterialTheme.typography.bodyLarge) } }
    }
    if (choosing) TvOptionsDialog("Thermal profile", ThermalProfile.entries.map { profile ->
        TvOption(profile.name.tvLabel(), profile == mix.thermalProfile) { viewModel.setThermalProfile(profile) }
    }) { choosing = false }
}

@Composable
@OptIn(FlowPreview::class)
private fun TvMixTelemetry(player: MusicPlayer) {
    val telemetryFlow = remember(player) { player.state.map { it.deckBlendTelemetry }.distinctUntilChanged().sample(100L) }
    val telemetry by telemetryFlow.collectAsStateWithLifecycle(initialValue = DeckBlendTelemetry.IDLE)
    var focused by remember { mutableStateOf(false) }
    // It takes the focus only so the remote can scroll down to it.
    Column(
        Modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused }
            .border(2.dp, if (focused) MaterialTheme.colorScheme.onSurface else Color.Transparent, RoundedCornerShape(16.dp))
            .focusable().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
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

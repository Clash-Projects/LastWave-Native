@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.lastwave.app.tv

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lastwave.app.data.local.EQ_BAND_FREQS_HZ
import com.lastwave.app.data.local.EQ_MAX_GAIN_DB
import com.lastwave.app.data.local.EqualizerPresets
import com.lastwave.app.data.local.MAX_USER_EQ_PRESETS
import com.lastwave.app.data.local.eqBandLabel
import com.lastwave.app.data.local.eqPresetNameProblem
import com.lastwave.app.playback.LoudnessMode
import com.lastwave.app.ui.settings.SettingsViewModel
import com.lastwave.app.ui.settings.autoeq.AutoEqViewModel

private enum class TvEqPresetAction { SAVE, RENAME, DELETE }

@Composable
fun TvAudioSettingsScreen(onNavigate: (String) -> Unit, viewModel: SettingsViewModel = hiltViewModel()) {
    var section by rememberSaveable { mutableStateOf("Audio output") }
    val outputTab = remember { FocusRequester() }
    BackHandler(section != "Audio output") { section = "Audio output"; outputTab.requestFocus() }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Audio output", "Equalizer").forEach { title ->
                TvButton(title, { section = title }, if (title == "Audio output") Modifier.focusRequester(outputTab) else Modifier, selected = section == title)
            }
        }
        when (section) {
            "Equalizer" -> TvGraphicEqualizer(viewModel)
            else -> TvAudioOutputPanel(viewModel, onNavigate)
        }
    }
}

@Composable
private fun TvAudioOutputPanel(viewModel: SettingsViewModel, onNavigate: (String) -> Unit, autoEq: AutoEqViewModel = hiltViewModel()) {
    val correction by autoEq.enabled.collectAsStateWithLifecycle()
    val loudness by viewModel.loudness.collectAsStateWithLifecycle()
    val ui by viewModel.uiState.collectAsStateWithLifecycle()
    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item { TvHeading("Audio output") }
        // The TV has no AutoEQ editor, but a restored phone backup can bring a correction along.
        if (correction) item { TvSettingRow("AutoEQ from your phone", enabled(true), { autoEq.setEnabled(false) }) }
        LoudnessMode.entries.forEach { mode -> item {
            TvButton("Loudness: ${mode.name.tvLabel()}", { viewModel.setLoudnessMode(mode) }, Modifier.fillMaxWidth(), selected = mode == loudness.mode)
        } }
        item { TvNumberControl("Loudness preamp", loudness.preampDb.toDouble(), -12.0, 12.0, 0.5, "dB") { viewModel.setLoudnessPreamp(it.toFloat()) } }
        item { TvButton("Automix and crossfade", { onNavigate("tv_automix") }, Modifier.fillMaxWidth()) }
        ui.toastMessage?.let { item { Text(it, style = MaterialTheme.typography.bodyLarge) } }
    }
}

@Composable
private fun TvGraphicEqualizer(viewModel: SettingsViewModel) {
    val eq by viewModel.equalizer.collectAsStateWithLifecycle()
    var presetDialog by remember { mutableStateOf<TvEqPresetAction?>(null) }
    var oldName by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var restoreFocus by remember { mutableStateOf(false) }
    val list = rememberLazyListState()
    val toggle = remember { FocusRequester() }
    LaunchedEffect(restoreFocus) {
        if (restoreFocus) {
            list.scrollToItem(1)
            withFrameNanos { }
            toggle.requestFocus()
            restoreFocus = false
        }
    }
    val problem = eqPresetNameProblem(name, eq, renaming = oldName.takeIf { presetDialog == TvEqPresetAction.RENAME })
    LazyColumn(Modifier.fillMaxSize(), state = list, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item { TvHeading("15-band equalizer") }
        item { TvSettingRow("Equalizer", enabled(eq.enabled), { viewModel.setEqualizerEnabled(!eq.enabled) }, Modifier.focusRequester(toggle)) }
        item { Text("Active preset: ${eq.presetName}", style = MaterialTheme.typography.titleLarge) }
        items(EqualizerPresets.ALL, key = { "built:${it.name}" }) { preset ->
            TvButton(preset.name, { viewModel.applyEqPreset(preset.name) }, Modifier.fillMaxWidth())
        }
        items(eq.userPresets, key = { "own:${it.name}" }) { preset ->
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TvButton(preset.name, { viewModel.applyEqPreset(preset.name) }, Modifier.fillMaxWidth())
                FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    TvButton("Rename", { name = preset.name; oldName = preset.name; presetDialog = TvEqPresetAction.RENAME })
                    TvButton("Delete", { oldName = preset.name; presetDialog = TvEqPresetAction.DELETE })
                }
            }
        }
        if (eq.userPresets.size < MAX_USER_EQ_PRESETS) item {
            TvButton("Save current curve as a preset", { name = ""; presetDialog = TvEqPresetAction.SAVE }, Modifier.fillMaxWidth())
        }
        EQ_BAND_FREQS_HZ.forEachIndexed { index, frequency -> item(key = "band:$index") {
            TvNumberControl("${eqBandLabel(frequency)} Hz", eq.gainsDb.getOrElse(index) { 0f }.toDouble(), -EQ_MAX_GAIN_DB.toDouble(), EQ_MAX_GAIN_DB.toDouble(), 0.5, "dB") {
                viewModel.setEqBandGain(index, it.toFloat())
            }
        } }
        item { TvButton("Reset to flat", { viewModel.applyEqPreset(EqualizerPresets.FLAT.name) }, Modifier.fillMaxWidth()) }
    }
    presetDialog?.let { action -> TvPlayerDialog(if (action == TvEqPresetAction.DELETE) "Delete equalizer preset?" else "Save equalizer preset", { presetDialog = null }) {
        if (action == TvEqPresetAction.DELETE) {
            item { TvButton("Delete $oldName", { viewModel.deleteEqPreset(oldName); presetDialog = null; restoreFocus = true }, Modifier.fillMaxWidth()) }
        } else {
            item { OutlinedTextField(name, { name = it }, label = { Text("Preset name") }, singleLine = true, isError = problem != null && name.isNotEmpty(), modifier = Modifier.fillMaxWidth()) }
            problem?.let { item { Text(it, style = MaterialTheme.typography.bodyLarge) } }
            if (problem == null) item {
                TvButton("Save preset", {
                    if (action == TvEqPresetAction.SAVE) viewModel.saveEqPreset(name) else viewModel.renameEqPreset(oldName, name)
                    presetDialog = null
                    restoreFocus = true
                }, Modifier.fillMaxWidth())
            }
        }
    } }
}

@Composable
private fun TvNumberControl(label: String, value: Double, min: Double, max: Double, step: Double, unit: String, onChange: (Double) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("$label: %.2f $unit".format(value), style = MaterialTheme.typography.titleMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            TvButton("Decrease $label${if (value <= min) " (minimum)" else ""}", { onChange((value - step).coerceIn(min, max)) })
            TvButton("Increase $label${if (value >= max) " (maximum)" else ""}", { onChange((value + step).coerceIn(min, max)) })
        }
    }
}

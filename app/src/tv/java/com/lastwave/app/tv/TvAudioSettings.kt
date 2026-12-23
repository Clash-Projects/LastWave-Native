@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.lastwave.app.tv

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.text.style.TextOverflow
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
    var choosing by remember { mutableStateOf(false) }
    LazyColumn(Modifier.fillMaxSize().focusRestorer(), verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(start = 4.dp, end = 4.dp, bottom = 40.dp)) {
        item { TvHeading("Audio output") }
        // The TV has no AutoEQ editor, but a restored phone backup can bring a correction along.
        if (correction) item { TvSettingRow("AutoEQ from your phone", enabled(true), { autoEq.setEnabled(false) }) }
        item { TvSettingRow("Loudness", loudness.mode.name.tvLabel(), { choosing = true }) }
        item { TvSliderRow("Loudness preamp", loudness.preampDb, -12f..12f, 0.5f, "%.1f dB".format(loudness.preampDb)) { viewModel.setLoudnessPreamp(it) } }
        item { TvSettingRow("Automix and crossfade", "", { onNavigate("tv_automix") }) }
        ui.toastMessage?.let { item { Text(it, style = MaterialTheme.typography.bodyLarge) } }
    }
    if (choosing) TvOptionsDialog("Loudness", LoudnessMode.entries.map { mode ->
        TvOption(mode.name.tvLabel(), mode == loudness.mode) { viewModel.setLoudnessMode(mode) }
    }) { choosing = false }
}

@Composable
private fun TvGraphicEqualizer(viewModel: SettingsViewModel) {
    val eq by viewModel.equalizer.collectAsStateWithLifecycle()
    var presetDialog by remember { mutableStateOf<TvEqPresetAction?>(null) }
    var picking by remember { mutableStateOf(false) }
    var managing by remember { mutableStateOf<String?>(null) }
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
    LazyColumn(Modifier.fillMaxSize(), state = list, verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(start = 4.dp, end = 4.dp, bottom = 40.dp)) {
        item { TvHeading("15-band equalizer") }
        item { TvSettingRow("Equalizer", enabled(eq.enabled), { viewModel.setEqualizerEnabled(!eq.enabled) }, Modifier.focusRequester(toggle)) }
        item { TvSettingRow("Preset", eq.presetName, { picking = true }) }
        if (eq.userPresets.size < MAX_USER_EQ_PRESETS) item {
            TvSettingRow("Save this curve as a preset", "", { name = ""; presetDialog = TvEqPresetAction.SAVE })
        }
        EQ_BAND_FREQS_HZ.forEachIndexed { index, frequency -> item(key = "band:$index") {
            val gain = eq.gainsDb.getOrElse(index) { 0f }
            TvSliderRow("${eqBandLabel(frequency)} Hz", gain, -EQ_MAX_GAIN_DB..EQ_MAX_GAIN_DB, 0.5f, "%.1f dB".format(gain)) { viewModel.setEqBandGain(index, it) }
        } }
        item { TvSettingRow("Reset to flat", "", { viewModel.applyEqPreset(EqualizerPresets.FLAT.name) }) }
    }
    if (picking) TvPlayerDialog("Preset", { picking = false }) {
        val wide = Modifier.fillMaxWidth()
        fun pick(preset: String) { viewModel.applyEqPreset(preset); picking = false }
        items(eq.userPresets, key = { "own:${it.name}" }) { preset ->
            TvAction(preset.name, { pick(preset.name) }, wide, onHold = { managing = preset.name; picking = false }, shape = RoundedCornerShape(24.dp)) {
                Row(Modifier.heightIn(min = 48.dp).padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(preset.name, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("Hold OK to edit", style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        items(EqualizerPresets.ALL, key = { "built:${it.name}" }) { preset ->
            TvButton(preset.name, { pick(preset.name) }, wide, Icons.Rounded.Check.takeIf { preset.name == eq.presetName }, preset.name == eq.presetName)
        }
    }
    managing?.let { preset -> TvPlayerDialog(preset, { managing = null }) {
        item { TvButton("Rename", { name = preset; oldName = preset; presetDialog = TvEqPresetAction.RENAME; managing = null }, Modifier.fillMaxWidth()) }
        item { TvButton("Delete", { oldName = preset; presetDialog = TvEqPresetAction.DELETE; managing = null }, Modifier.fillMaxWidth()) }
    } }
    presetDialog?.let { action -> TvPlayerDialog(if (action == TvEqPresetAction.DELETE) "Delete equalizer preset?" else "Save equalizer preset", { presetDialog = null }) {
        if (action == TvEqPresetAction.DELETE) {
            item { TvButton("Delete $oldName", { viewModel.deleteEqPreset(oldName); presetDialog = null; restoreFocus = true }, Modifier.fillMaxWidth()) }
        } else {
            item { TvTextField(name, { name = it }, "Preset name", error = problem != null && name.isNotEmpty()) }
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

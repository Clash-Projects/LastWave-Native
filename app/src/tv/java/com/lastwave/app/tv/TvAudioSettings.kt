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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lastwave.app.data.autoeq.AutoEqTargets
import com.lastwave.app.data.autoeq.PeqFilterType
import com.lastwave.app.data.autoeq.PeqSettings
import com.lastwave.app.data.local.DsdOutputMode
import com.lastwave.app.data.local.EQ_BAND_FREQS_HZ
import com.lastwave.app.data.local.EQ_MAX_GAIN_DB
import com.lastwave.app.data.local.EqualizerPresets
import com.lastwave.app.data.local.MAX_USER_EQ_PRESETS
import com.lastwave.app.data.local.eqBandLabel
import com.lastwave.app.data.local.eqPresetNameProblem
import com.lastwave.app.playback.LoudnessMode
import com.lastwave.app.playback.usb.UsbExclusivePrefs
import com.lastwave.app.playback.usb.UsbVolumeMode
import com.lastwave.app.ui.settings.SettingsViewModel
import com.lastwave.app.ui.settings.autoeq.AutoEqViewModel
import com.lastwave.app.util.FileExportHelper

private enum class TvEqPresetAction { SAVE, RENAME, DELETE }

@Composable
fun TvAudioSettingsScreen(onNavigate: (String) -> Unit, viewModel: SettingsViewModel = hiltViewModel()) {
    var section by rememberSaveable { mutableStateOf("Audio output") }
    val outputTab = remember { FocusRequester() }
    BackHandler(section != "Audio output") { section = "Audio output"; outputTab.requestFocus() }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Audio output", "Equalizer", "AutoEQ", "Parametric EQ").forEach { title ->
                TvButton(title, { section = title }, if (title == "Audio output") Modifier.focusRequester(outputTab) else Modifier)
            }
        }
        when (section) {
            "Equalizer" -> TvGraphicEqualizer(viewModel)
            "AutoEQ" -> TvAutoEqPanel()
            "Parametric EQ" -> TvParametricEqPanel()
            else -> TvAudioOutputPanel(viewModel, onNavigate)
        }
    }
}

@Composable
private fun TvAudioOutputPanel(viewModel: SettingsViewModel, onNavigate: (String) -> Unit) {
    val misc by viewModel.misc.collectAsStateWithLifecycle()
    val usb by viewModel.usbExclusiveEnabled.collectAsStateWithLifecycle()
    val buffer by viewModel.usbBufferDurationMs.collectAsStateWithLifecycle()
    val direct by viewModel.internalDirectEnabled.collectAsStateWithLifecycle()
    val volume by viewModel.usbVolumeMode.collectAsStateWithLifecycle()
    val loudness by viewModel.loudness.collectAsStateWithLifecycle()
    val ui by viewModel.uiState.collectAsStateWithLifecycle()
    val player = LocalTvPlayerViewModel.current?.player
    var signal by remember { mutableStateOf(false) }
    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item { TvHeading("Audio output") }
        item { TvButton("Signal path and USB device access", { signal = true }, Modifier.fillMaxWidth()) }
        item { TvButton("Bit-perfect: ${enabled(misc.isBitPerfectEnabled)}", { viewModel.setBitPerfectEnabled(!misc.isBitPerfectEnabled) }, Modifier.fillMaxWidth()) }
        item { TvButton("USB exclusive: ${enabled(usb)}", { viewModel.setUsbExclusiveEnabled(!usb) }, Modifier.fillMaxWidth()) }
        item { TvNumberControl("USB buffer", buffer.toDouble(), 40.0, 480.0, UsbExclusivePrefs.BUFFER_STEP_MS.toDouble(), "ms") { viewModel.setUsbBufferDuration(it.toInt()) } }
        item { TvButton("Internal direct output: ${enabled(direct)}", { viewModel.setInternalDirectEnabled(!direct) }, Modifier.fillMaxWidth()) }
        UsbVolumeMode.entries.forEach { mode -> item {
            TvButton("${if (mode == volume) "Selected · " else ""}${mode.title}", { viewModel.setUsbVolumeMode(mode) }, Modifier.fillMaxWidth())
        } }
        item { TvButton("Studio Master clarity: ${enabled(misc.isStudioMasterClarityEnabled)}", { viewModel.setStudioMasterClarity(!misc.isStudioMasterClarityEnabled) }, Modifier.fillMaxWidth()) }
        item { TvButton("Clarity preset: ${listOf("Reference", "Speaker", "Headphone", "DAC")[misc.clarityPreset.coerceIn(0, 3)]}", { viewModel.setClarityPreset((misc.clarityPreset + 1) % 4) }, Modifier.fillMaxWidth()) }
        item { TvButton("Clarity spatial bypass: ${enabled(misc.clarityAtmosBypass)}", { viewModel.setClarityAtmosBypass(!misc.clarityAtmosBypass) }, Modifier.fillMaxWidth()) }
        item { TvButton("System audio effects: ${enabled(misc.systemEffectsMode)}", { viewModel.setSystemEffectsMode(!misc.systemEffectsMode) }, Modifier.fillMaxWidth()) }
        DsdOutputMode.entries.forEach { mode -> item {
            TvButton("DSD: ${mode.name}", { viewModel.setDsdOutputMode(mode) }, Modifier.fillMaxWidth())
        } }
        LoudnessMode.entries.forEach { mode -> item {
            TvButton("Loudness: ${mode.name}${if (mode == loudness.mode) " · Selected" else ""}", { viewModel.setLoudnessMode(mode) }, Modifier.fillMaxWidth())
        } }
        item { TvNumberControl("Loudness preamp", loudness.preampDb.toDouble(), -12.0, 12.0, 0.5, "dB") { viewModel.setLoudnessPreamp(it.toFloat()) } }
        item { TvButton("Automix and crossfade", { onNavigate("tv_automix") }, Modifier.fillMaxWidth()) }
        ui.toastMessage?.let { item { Text(it, style = MaterialTheme.typography.bodyLarge) } }
    }
    if (signal && player != null) TvPlayerSignalPathDialog(player) { signal = false }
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
        item { TvButton("Equalizer: ${enabled(eq.enabled)}", { viewModel.setEqualizerEnabled(!eq.enabled) }, Modifier.fillMaxWidth().focusRequester(toggle)) }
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
private fun TvAutoEqPanel(viewModel: AutoEqViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val active by viewModel.enabled.collectAsStateWithLifecycle()
    val query by viewModel.query.collectAsStateWithLifecycle()
    val results by viewModel.results.collectAsStateWithLifecycle()
    val index by viewModel.indexState.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val auto by viewModel.autoPerDevice.collectAsStateWithLifecycle()
    val device by viewModel.currentDevice.collectAsStateWithLifecycle()
    val profiles by viewModel.deviceProfiles.collectAsStateWithLifecycle()
    val labels by viewModel.deviceLabels.collectAsStateWithLifecycle()
    var message by remember { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    LaunchedEffect(viewModel) { viewModel.loadIndex(); viewModel.messages.collect { message = context.getString(it) } }
    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item { TvHeading("AutoEQ") }
        item { TvButton("Correction: ${enabled(active)}", { viewModel.setEnabled(!active) }, Modifier.fillMaxWidth()) }
        item { Text(state.entry?.name ?: "No headphone profile selected", style = MaterialTheme.typography.titleLarge) }
        item { TvButton("Per-device profiles: ${enabled(auto)}", { viewModel.setAutoPerDevice(!auto) }, Modifier.fillMaxWidth()) }
        device?.let { current -> item { TvButton("Save for ${current.label}", { viewModel.saveForCurrentDevice() }, Modifier.fillMaxWidth()) } }
        items(profiles.keys.toList(), key = { it }) { key ->
            TvButton("Forget saved output: ${labels[key] ?: key}", { viewModel.forgetDevice(key) }, Modifier.fillMaxWidth())
        }
        item { OutlinedTextField(query, viewModel::setQuery, label = { Text("Find headphones or speakers") }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
        if (index == AutoEqViewModel.IndexState.ERROR) item { TvMessage("AutoEQ catalogue could not load.") { viewModel.loadIndex(true) } }
        if (index == AutoEqViewModel.IndexState.LOADING || busy) item { Text("Loading correction…", style = MaterialTheme.typography.bodyLarge) }
        message?.let { item { Text(it, style = MaterialTheme.typography.bodyLarge) } }
        items(results, key = { it.encodedPath }) { entry ->
            TvButton("${entry.name} · ${entry.subtitle}", { if (!busy) viewModel.select(entry) { message = "Profile loaded" } }, Modifier.fillMaxWidth())
        }
        item { TvHeading("Target and tone") }
        item { TvButton("Original target", { viewModel.setTarget(AutoEqTargets.DEFAULT_TARGET_ID) }, Modifier.fillMaxWidth()) }
        items(viewModel.targets, key = { "target:${it.id}" }) { target ->
            TvButton("${target.name}${if (state.targetId == target.id) " · Selected" else ""}", { viewModel.setTarget(target.id) }, Modifier.fillMaxWidth())
        }
        item { TvNumberControl("Bass", state.bassDb, -12.0, 12.0, 0.5, "dB") { viewModel.setBass(it) } }
        item { TvNumberControl("Tilt", state.tiltDbPerOctave, -1.5, 1.5, 0.1, "dB/octave") { viewModel.setTilt(it) } }
        item { TvButton("Reset to measured profile", { viewModel.resetToProfile() }, Modifier.fillMaxWidth()) }
        item { TvButton("Clear correction", { viewModel.clearProfile() }, Modifier.fillMaxWidth()) }
    }
}

@Composable
private fun TvParametricEqPanel(viewModel: AutoEqViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val active by viewModel.enabled.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var imported by remember { mutableStateOf("") }
    var importOpen by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var filtersBeforeDelete by remember { mutableStateOf<Int?>(null) }
    val addFilter = remember { FocusRequester() }
    val list = rememberLazyListState()
    LaunchedEffect(filtersBeforeDelete, state.settings.filters.size) {
        if (filtersBeforeDelete?.let { state.settings.filters.size < it } == true) {
            list.scrollToItem(5 + state.settings.filters.size)
            withFrameNanos { }
            addFilter.requestFocus()
            filtersBeforeDelete = null
        }
    }
    LazyColumn(Modifier.fillMaxSize(), state = list, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item { TvHeading("Parametric EQ") }
        item { TvButton("Parametric EQ: ${enabled(active)}", { viewModel.setEnabled(!active) }, Modifier.fillMaxWidth()) }
        item { TvButton("Start manual EQ", { viewModel.startManual() }, Modifier.fillMaxWidth()) }
        item { TvNumberControl("Preamp", state.settings.preampDb, -30.0, 20.0, 0.5, "dB") { viewModel.setPreamp(it) } }
        item { TvButton("Calculate safe preamp", { viewModel.autoPreamp() }, Modifier.fillMaxWidth()) }
        state.settings.filters.forEachIndexed { index, filter -> item(key = "filter:$index") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                TvHeading("Filter ${index + 1}")
                TvButton("${filter.type.code}: ${enabled(filter.enabled)}", { viewModel.updateFilter(index, filter.copy(enabled = !filter.enabled)) }, Modifier.fillMaxWidth())
                TvButton("Shape: ${filter.type.name}", {
                    val types = PeqFilterType.entries
                    viewModel.updateFilter(index, filter.copy(type = types[(types.indexOf(filter.type) + 1) % types.size]))
                }, Modifier.fillMaxWidth())
                TvNumberControl("Frequency", filter.frequencyHz, 10.0, 22_000.0, (filter.frequencyHz * 0.05).coerceAtLeast(1.0), "Hz") { viewModel.updateFilter(index, filter.copy(frequencyHz = it)) }
                if (filter.type.hasGain) TvNumberControl("Gain", filter.gainDb, -30.0, 30.0, 0.5, "dB") { viewModel.updateFilter(index, filter.copy(gainDb = it)) }
                TvNumberControl("Q", filter.q, 0.05, 20.0, 0.05, "") { viewModel.updateFilter(index, filter.copy(q = it)) }
                TvButton("Remove filter ${index + 1}", { filtersBeforeDelete = state.settings.filters.size; viewModel.removeFilter(index) }, Modifier.fillMaxWidth())
            }
        } }
        if (state.settings.filters.size < PeqSettings.MAX_FILTERS) item(key = "add_filter") { TvButton("Add filter", { viewModel.addFilter() }, Modifier.fillMaxWidth().focusRequester(addFilter)) }
        item { TvButton("Import Equalizer APO settings", { importOpen = true }, Modifier.fillMaxWidth()) }
        item { TvButton("Share Equalizer APO settings", {
            try { FileExportHelper(context.applicationContext).shareText(viewModel.exportSettings(), "LastWave parametric EQ") }
            catch (_: Exception) { message = "No compatible sharing app is installed on this TV." }
        }, Modifier.fillMaxWidth()) }
        message?.let { item { Text(it, style = MaterialTheme.typography.bodyLarge) } }
    }
    if (importOpen) TvPlayerDialog("Import parametric EQ", { importOpen = false }) {
        item { OutlinedTextField(imported, { imported = it }, label = { Text("Equalizer APO text") }, modifier = Modifier.fillMaxWidth()) }
        item { TvButton("Import", {
            if (viewModel.importSettings(imported)) importOpen = false else message = "No valid filters were found in that text."
        }, Modifier.fillMaxWidth()) }
    }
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

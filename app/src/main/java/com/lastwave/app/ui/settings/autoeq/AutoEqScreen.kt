package com.lastwave.app.ui.settings.autoeq

import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lastwave.app.R
import com.lastwave.app.data.autoeq.AutoEqMeasurement
import com.lastwave.app.data.autoeq.AutoEqState
import com.lastwave.app.data.autoeq.AutoEqTargets
import com.lastwave.app.data.autoeq.PeqFilter
import com.lastwave.app.data.autoeq.PeqFilterType
import com.lastwave.app.data.autoeq.PeqMath
import com.lastwave.app.data.autoeq.PeqSettings
import java.util.Locale
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.roundToInt

/** Full-screen AutoEQ editor, opened from Settings → Audio or Player controls. */
@Composable
fun AutoEqDialog(
    onDismiss: () -> Unit,
    onOpenGraphicEq: (() -> Unit)? = null,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            AutoEqScreen(
                onBack = onDismiss,
                onOpenGraphicEq = onOpenGraphicEq,
            )
        }
    }
}

/** One-line status for the Settings row. */
@Composable
fun autoEqSummary(viewModel: AutoEqViewModel = hiltViewModel()): String {
    val enabled by viewModel.enabled.collectAsStateWithLifecycle()
    val state by viewModel.state.collectAsStateWithLifecycle()
    return when {
        !enabled -> stringResource(R.string.autoeq_row_off)
        state.isCustom -> stringResource(R.string.autoeq_row_custom, state.entry?.name ?: stringResource(R.string.autoeq_manual))
        state.entry != null -> stringResource(R.string.autoeq_row_on, state.entry!!.name)
        else -> stringResource(R.string.autoeq_row_off)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AutoEqScreen(
    onBack: () -> Unit,
    onOpenGraphicEq: (() -> Unit)? = null,
    viewModel: AutoEqViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val enabled by viewModel.enabled.collectAsStateWithLifecycle()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val measurement by viewModel.measurement.collectAsStateWithLifecycle()
    val device by viewModel.currentDevice.collectAsStateWithLifecycle()
    val deviceProfiles by viewModel.deviceProfiles.collectAsStateWithLifecycle()
    val deviceLabels by viewModel.deviceLabels.collectAsStateWithLifecycle()
    val autoPerDevice by viewModel.autoPerDevice.collectAsStateWithLifecycle()
    val clipboardManager = LocalClipboardManager.current
    var searchOpen by remember { mutableStateOf(false) }
    var expandedFilter by remember { mutableStateOf(-1) }
    var importDialogOpen by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        viewModel.messages.collect { res -> Toast.makeText(context, context.getString(res), Toast.LENGTH_SHORT).show() }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 4.dp, end = 16.dp, top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.common_close))
                }
                Text(
                    stringResource(R.string.autoeq_title),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                Switch(checked = enabled, onCheckedChange = viewModel::setEnabled)
            }
            if (busy) LinearWavyProgressIndicator(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp))
        }

        if (onOpenGraphicEq != null) {
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.weight(1f),
                        ) {
                            Row(
                                modifier = Modifier.padding(vertical = 8.dp, horizontal = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                            ) {
                                Icon(
                                    Icons.Rounded.Headphones,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    "AutoEQ / PEQ",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = Color.Transparent,
                            modifier = Modifier
                                .weight(1f)
                                .clickable(onClick = onOpenGraphicEq),
                        ) {
                            Row(
                                modifier = Modifier.padding(vertical = 8.dp, horizontal = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                            ) {
                                Icon(
                                    Icons.Rounded.GraphicEq,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    "15-Band Graphic",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }

        item { ProfileCard(state, busy = busy, onSearch = { searchOpen = true }, viewModel = viewModel) }

        item {
            SectionCard {
                Text(stringResource(R.string.autoeq_curve_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(8.dp))
                ResponseChart(state = state, measurement = measurement, targetDelta = viewModel.targetDelta(state))
            }
        }

        if (state.base != null) {
            item { TargetCard(state = state, viewModel = viewModel) }
        }

        item {
            SectionCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(R.string.autoeq_filters_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                    )
                    if (state.isCustom) {
                        AssistChip(onClick = {}, label = { Text(stringResource(R.string.autoeq_custom)) })
                        Spacer(Modifier.width(4.dp))
                    }
                    IconButton(
                        onClick = { importDialogOpen = true },
                        modifier = Modifier.size(36.dp),
                    ) {
                        Icon(
                            Icons.Rounded.FileDownload,
                            contentDescription = stringResource(R.string.autoeq_import),
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    IconButton(
                        onClick = {
                            val exported = viewModel.exportSettings()
                            clipboardManager.setText(AnnotatedString(exported))
                            Toast.makeText(context, R.string.autoeq_export_copied, Toast.LENGTH_SHORT).show()
                            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, exported)
                                putExtra(Intent.EXTRA_TITLE, "ParametricEQ.txt")
                            }
                            context.startActivity(Intent.createChooser(sendIntent, context.getString(R.string.autoeq_export_share)))
                        },
                        enabled = state.settings.filters.isNotEmpty(),
                        modifier = Modifier.size(36.dp),
                    ) {
                        Icon(
                            Icons.Rounded.Share,
                            contentDescription = stringResource(R.string.autoeq_export),
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                Text(
                    stringResource(R.string.autoeq_filters_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                PreampRow(state.settings, viewModel)
                if (state.settings.filters.isEmpty()) {
                    TextButton(onClick = { viewModel.startManual() }) { Text(stringResource(R.string.autoeq_manual_start)) }
                }
            }
        }
        itemsIndexed(state.settings.filters) { index, filter ->
            FilterRow(
                index = index,
                filter = filter,
                expanded = expandedFilter == index,
                onToggleExpanded = { expandedFilter = if (expandedFilter == index) -1 else index },
                onChange = { viewModel.updateFilter(index, it) },
                onDelete = {
                    expandedFilter = -1
                    viewModel.removeFilter(index)
                },
            )
        }
        if (state.settings.filters.isNotEmpty() && state.settings.filters.size < PeqSettings.MAX_FILTERS) {
            item {
                OutlinedButton(onClick = { viewModel.addFilter() }, modifier = Modifier.padding(horizontal = 16.dp)) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.autoeq_add_filter))
                }
            }
        }

        item {
            SectionCard {
                Text(stringResource(R.string.autoeq_devices_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(R.string.autoeq_devices_auto),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    Switch(checked = autoPerDevice, onCheckedChange = viewModel::setAutoPerDevice)
                }
                val current = device
                if (current != null) {
                    FilledTonalButton(onClick = { viewModel.saveForCurrentDevice() }, enabled = state.settings.filters.isNotEmpty()) {
                        Icon(Icons.Rounded.Headphones, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.autoeq_devices_save, current.label), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                deviceProfiles.forEach { (key, saved) ->
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.weight(1f)) {
                            Text(deviceLabels[key] ?: key, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text(
                                profileLabel(saved),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(onClick = { viewModel.forgetDevice(key) }) {
                            Icon(Icons.Rounded.Delete, contentDescription = stringResource(R.string.autoeq_devices_forget))
                        }
                    }
                }
            }
        }

        item {
            Text(
                stringResource(R.string.autoeq_attribution, state.entry?.subtitle ?: "—"),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            )
            Spacer(Modifier.height(24.dp))
        }
    }

    if (searchOpen) {
        SearchSheet(viewModel = viewModel, onDismiss = { searchOpen = false })
    }
    if (importDialogOpen) {
        ImportPeqDialog(
            onDismiss = { importDialogOpen = false },
            onImport = { viewModel.importSettings(it) },
        )
    }
}

@Composable
private fun profileLabel(state: AutoEqState): String {
    val name = state.entry?.name ?: stringResource(R.string.autoeq_manual)
    return if (state.isCustom) "$name \u2022 ${stringResource(R.string.autoeq_custom)}" else name
}

@Composable
private fun SectionCard(content: @Composable () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        Column(Modifier.padding(16.dp)) { content() }
    }
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun ProfileCard(state: AutoEqState, busy: Boolean, onSearch: () -> Unit, viewModel: AutoEqViewModel) {
    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Headphones, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    state.entry?.name ?: if (state.settings.filters.isNotEmpty()) {
                        stringResource(R.string.autoeq_manual)
                    } else {
                        stringResource(R.string.autoeq_no_profile)
                    },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                state.entry?.let {
                    Text(it.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (state.isCustom) {
                    Text(
                        stringResource(R.string.autoeq_custom_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.tertiary,
                    )
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onSearch) {
                Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.autoeq_choose))
            }
            if (state.isCustom && state.base != null) {
                OutlinedButton(onClick = { viewModel.resetToProfile() }) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.autoeq_reset))
                }
            }
            OutlinedButton(onClick = { viewModel.clearProfile() }, enabled = !busy) {
                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.autoeq_reset_default))
            }
        }
    }
}

@Composable
private fun TargetCard(state: AutoEqState, viewModel: AutoEqViewModel) {
    SectionCard {
        Text(stringResource(R.string.autoeq_target_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text(
            stringResource(R.string.autoeq_target_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        var menuOpen by remember { mutableStateOf(false) }
        val currentName = if (state.targetId == AutoEqTargets.DEFAULT_TARGET_ID) {
            stringResource(R.string.autoeq_target_default)
        } else {
            viewModel.targets.firstOrNull { it.id == state.targetId }?.name ?: state.targetId
        }
        Box {
            OutlinedButton(onClick = { menuOpen = true }, modifier = Modifier.fillMaxWidth()) {
                Text(currentName, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Icon(Icons.Rounded.ExpandMore, contentDescription = null)
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.autoeq_target_default)) },
                    onClick = {
                        menuOpen = false
                        viewModel.setTarget(AutoEqTargets.DEFAULT_TARGET_ID)
                    },
                )
                viewModel.targets.forEach { target ->
                    DropdownMenuItem(
                        text = {
                            Text(
                                if (target.family == "in") "${target.name} ${stringResource(R.string.autoeq_target_iem_suffix)}" else target.name,
                            )
                        },
                        onClick = {
                            menuOpen = false
                            viewModel.setTarget(target.id)
                        },
                    )
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        AdjustSlider(
            label = stringResource(R.string.autoeq_bass),
            value = state.bassDb,
            range = -6.0..12.0,
            step = 0.5,
            format = { "%+.1f dB".format(Locale.ROOT, it) },
            onCommit = { viewModel.setBass(it) },
        )
        AdjustSlider(
            label = stringResource(R.string.autoeq_tilt),
            value = state.tiltDbPerOctave,
            range = -1.0..1.0,
            step = 0.1,
            format = { "%+.1f dB/oct".format(Locale.ROOT, it) },
            onCommit = { viewModel.setTilt(it) },
        )
    }
}

@Composable
private fun AdjustSlider(
    label: String,
    value: Double,
    range: ClosedFloatingPointRange<Double>,
    step: Double,
    format: (Double) -> String,
    onCommit: (Double) -> Unit,
) {
    var local by remember(value) { mutableFloatStateOf(value.toFloat()) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Text(format(local.toDouble()), style = MaterialTheme.typography.labelLarge)
    }
    Slider(
        value = local,
        onValueChange = { local = (PeqMath.roundTo(it.toDouble(), step)).toFloat() },
        onValueChangeFinished = { onCommit(local.toDouble()) },
        valueRange = range.start.toFloat()..range.endInclusive.toFloat(),
    )
}

@Composable
private fun PreampRow(settings: PeqSettings, viewModel: AutoEqViewModel) {
    var local by remember(settings.preampDb) { mutableFloatStateOf(settings.preampDb.toFloat()) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.autoeq_preamp), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Text("%+.1f dB".format(Locale.ROOT, local), style = MaterialTheme.typography.labelLarge)
        TextButton(onClick = { viewModel.autoPreamp() }) { Text(stringResource(R.string.autoeq_preamp_auto)) }
    }
    Slider(
        value = local,
        onValueChange = { local = PeqMath.roundTo(it.toDouble(), 0.1).toFloat() },
        onValueChangeFinished = { viewModel.setPreamp(local.toDouble()) },
        valueRange = -24f..6f,
    )
}

@Composable
private fun FilterRow(
    index: Int,
    filter: PeqFilter,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    onChange: (PeqFilter) -> Unit,
    onDelete: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().clickable(onClick = onToggleExpanded),
            ) {
                Text("${index + 1}", style = MaterialTheme.typography.labelLarge, modifier = Modifier.width(24.dp))
                Text(
                    summary(filter),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (filter.enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                Switch(checked = filter.enabled, onCheckedChange = { onChange(filter.copy(enabled = it)) })
                Icon(
                    if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = null,
                    modifier = Modifier.padding(start = 4.dp),
                )
            }
            if (expanded) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    PeqFilterType.entries.forEach { type ->
                        val selected = type == filter.type
                        TextButton(onClick = { onChange(filter.copy(type = type)) }) {
                            Text(
                                type.code,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                var freqInput by remember { mutableStateOf(filter.frequencyHz.roundToInt().toString()) }
                LaunchedEffect(filter.frequencyHz) {
                    val current = freqInput.toDoubleOrNull()
                    if (current == null || kotlin.math.abs(current - filter.frequencyHz) > 0.5) {
                        freqInput = filter.frequencyHz.roundToInt().toString()
                    }
                }

                var gainInput by remember { mutableStateOf("%.1f".format(Locale.ROOT, filter.gainDb)) }
                LaunchedEffect(filter.gainDb) {
                    val current = gainInput.toDoubleOrNull()
                    if (current == null || kotlin.math.abs(current - filter.gainDb) > 0.05) {
                        gainInput = "%.1f".format(Locale.ROOT, filter.gainDb)
                    }
                }

                var qInput by remember { mutableStateOf("%.2f".format(Locale.ROOT, filter.q)) }
                LaunchedEffect(filter.q) {
                    val current = qInput.toDoubleOrNull()
                    if (current == null || kotlin.math.abs(current - filter.q) > 0.005) {
                        qInput = "%.2f".format(Locale.ROOT, filter.q)
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = freqInput,
                        onValueChange = { str ->
                            if (str.isEmpty() || str.matches(Regex("^\\d*$"))) {
                                freqInput = str
                                str.toDoubleOrNull()?.let {
                                    if (it in 20.0..20000.0) onChange(filter.copy(frequencyHz = PeqMath.roundTo(it, 1.0)))
                                }
                            }
                        },
                        label = { Text(stringResource(R.string.autoeq_freq_label)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Number,
                            imeAction = if (filter.type.hasGain) ImeAction.Next else ImeAction.Done,
                        ),
                        keyboardActions = KeyboardActions(
                            onNext = {
                                val fVal = freqInput.toDoubleOrNull()?.coerceIn(20.0, 20000.0) ?: filter.frequencyHz
                                onChange(filter.copy(frequencyHz = PeqMath.roundTo(fVal, 1.0)))
                                freqInput = fVal.roundToInt().toString()
                            },
                        ),
                        textStyle = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    if (filter.type.hasGain) {
                        OutlinedTextField(
                            value = gainInput,
                            onValueChange = { str ->
                                if (str.isEmpty() || str == "-" || str.matches(Regex("^-?\\d*\\.?\\d*$"))) {
                                    gainInput = str
                                    str.toDoubleOrNull()?.let {
                                        if (it in -24.0..24.0) onChange(filter.copy(gainDb = PeqMath.roundTo(it, 0.1)))
                                    }
                                }
                            },
                            label = { Text(stringResource(R.string.autoeq_gain_label)) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, imeAction = ImeAction.Next),
                            keyboardActions = KeyboardActions(
                                onNext = {
                                    val gVal = gainInput.toDoubleOrNull()?.coerceIn(-20.0, 20.0) ?: filter.gainDb
                                    onChange(filter.copy(gainDb = PeqMath.roundTo(gVal, 0.1)))
                                    gainInput = "%.1f".format(Locale.ROOT, gVal)
                                },
                            ),
                            textStyle = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    OutlinedTextField(
                        value = qInput,
                        onValueChange = { str ->
                            if (str.isEmpty() || str.matches(Regex("^\\d*\\.?\\d*$"))) {
                                qInput = str
                                str.toDoubleOrNull()?.let {
                                    if (it in 0.05..20.0) onChange(filter.copy(q = PeqMath.roundTo(it, 0.01)))
                                }
                            }
                        },
                        label = { Text(stringResource(R.string.autoeq_q_label)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(
                            onDone = {
                                val qVal = qInput.toDoubleOrNull()?.coerceIn(0.1, 10.0) ?: filter.q
                                onChange(filter.copy(q = PeqMath.roundTo(qVal, 0.01)))
                                qInput = "%.2f".format(Locale.ROOT, qVal)
                            },
                        ),
                        textStyle = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                }
                LogSlider(
                    label = stringResource(R.string.autoeq_frequency),
                    value = filter.frequencyHz,
                    min = 20.0,
                    max = 20_000.0,
                    format = { formatHz(it) },
                    onCommit = { onChange(filter.copy(frequencyHz = PeqMath.roundTo(it, 1.0))) },
                )
                if (filter.type.hasGain) {
                    var gain by remember(filter.gainDb) { mutableFloatStateOf(filter.gainDb.toFloat()) }
                    Row {
                        Text(stringResource(R.string.autoeq_gain), style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                        Text("%+.1f dB".format(Locale.ROOT, gain), style = MaterialTheme.typography.labelMedium)
                    }
                    Slider(
                        value = gain,
                        onValueChange = { gain = PeqMath.roundTo(it.toDouble(), 0.1).toFloat() },
                        onValueChangeFinished = { onChange(filter.copy(gainDb = gain.toDouble())) },
                        valueRange = -20f..20f,
                    )
                }
                LogSlider(
                    label = stringResource(R.string.autoeq_q),
                    value = filter.q,
                    min = 0.1,
                    max = 10.0,
                    format = { "%.2f".format(Locale.ROOT, it) },
                    onCommit = { onChange(filter.copy(q = PeqMath.roundTo(it, 0.01))) },
                )
                TextButton(onClick = onDelete) {
                    Icon(Icons.Rounded.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.autoeq_remove_filter))
                }
            }
        }
    }
}

@Composable
private fun LogSlider(
    label: String,
    value: Double,
    min: Double,
    max: Double,
    format: (Double) -> String,
    onCommit: (Double) -> Unit,
) {
    val lnMin = ln(min)
    val lnMax = ln(max)
    var position by remember(value) {
        mutableFloatStateOf(((ln(value.coerceIn(min, max)) - lnMin) / (lnMax - lnMin)).toFloat())
    }
    val current = kotlin.math.exp(lnMin + position * (lnMax - lnMin))
    Row {
        Text(label, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
        Text(format(current), style = MaterialTheme.typography.labelMedium)
    }
    Slider(
        value = position,
        onValueChange = { position = it },
        onValueChangeFinished = { onCommit(current) },
    )
}

private fun summary(f: PeqFilter): String = buildString {
    append(f.type.code)
    append(" \u2022 ")
    append(formatHz(f.frequencyHz))
    if (f.type.hasGain) append(" \u2022 %+.1f dB".format(Locale.ROOT, f.gainDb))
    append(" \u2022 Q %.2f".format(Locale.ROOT, f.q))
}

private fun formatHz(hz: Double): String =
    if (hz >= 1000) "%.2f kHz".format(Locale.ROOT, hz / 1000.0).replace(".00", "") else "${hz.roundToInt()} Hz"

/**
 * Correction curve (always) plus, when the lab published its measurement:
 * raw response, chosen target and the corrected result.
 */
@Composable
private fun ResponseChart(state: AutoEqState, measurement: AutoEqMeasurement?, targetDelta: List<Double>?) {
    val eqColor = MaterialTheme.colorScheme.primary
    val rawColor = MaterialTheme.colorScheme.outline
    val targetColor = MaterialTheme.colorScheme.tertiary
    val resultColor = MaterialTheme.colorScheme.secondary
    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
    val grid = PeqMath.LOG_GRID

    val eqCurve = remember(state.settings) {
        grid.map { f -> PeqMath.filtersDb(state.settings.filters, f) }
    }
    val series = remember(state.settings, measurement, targetDelta) {
        val m = measurement ?: return@remember null
        val freqs = m.frequencies
        val delta = targetDelta?.takeIf { state.targetId != AutoEqTargets.DEFAULT_TARGET_ID }
        val target = freqs.indices.map { i ->
            val t = m.target[i]
            if (t.isNaN()) Double.NaN else t + (delta?.let { interpolate(grid, it, freqs[i]) } ?: 0.0) +
                PeqMath.bassShelfDb(state.bassDb, freqs[i]) + PeqMath.tiltDb(state.tiltDbPerOctave, freqs[i])
        }
        val corrected = freqs.indices.map { i -> m.raw[i] + PeqMath.filtersDb(state.settings.filters, freqs[i]) }
        Triple(m.raw.toList(), target, corrected)
    }

    Canvas(modifier = Modifier.fillMaxWidth().height(200.dp)) {
        val values = buildList {
            addAll(eqCurve)
            series?.let { (raw, target, corrected) ->
                addAll(raw)
                addAll(target.filter { !it.isNaN() })
                addAll(corrected)
            }
        }.filter { it.isFinite() }
        val top = ((values.maxOrNull() ?: 6.0).coerceAtLeast(6.0) + 2.0).coerceAtMost(30.0)
        val bottom = ((values.minOrNull() ?: -6.0).coerceAtMost(-6.0) - 2.0).coerceAtLeast(-30.0)
        val logMin = log10(20.0)
        val logMax = log10(20_000.0)
        fun x(f: Double) = ((log10(f) - logMin) / (logMax - logMin) * size.width).toFloat()
        fun y(db: Double) = ((top - db) / (top - bottom) * size.height).toFloat()

        listOf(100.0, 1000.0, 10_000.0).forEach { f ->
            drawLine(gridColor, Offset(x(f), 0f), Offset(x(f), size.height), strokeWidth = 1f)
        }
        drawLine(gridColor, Offset(0f, y(0.0)), Offset(size.width, y(0.0)), strokeWidth = 1.5f)

        fun drawSeries(freqs: DoubleArray, values: List<Double>, color: Color, width: Float, dashed: Boolean = false) {
            val path = Path()
            var started = false
            freqs.indices.forEach { i ->
                val v = values.getOrNull(i) ?: return@forEach
                if (!v.isFinite() || freqs[i] < 20.0 || freqs[i] > 20_000.0) return@forEach
                val px = x(freqs[i])
                val py = y(v)
                if (!started) {
                    path.moveTo(px, py)
                    started = true
                } else {
                    path.lineTo(px, py)
                }
            }
            drawPath(
                path,
                color,
                style = Stroke(width = width, pathEffect = if (dashed) PathEffect.dashPathEffect(floatArrayOf(10f, 8f)) else null),
            )
        }

        series?.let { (raw, target, corrected) ->
            val freqs = measurement!!.frequencies
            drawSeries(freqs, raw, rawColor, 2f)
            drawSeries(freqs, target, targetColor, 2.5f, dashed = true)
            drawSeries(freqs, corrected, resultColor, 2.5f)
        }
        drawSeries(grid, eqCurve, eqColor, 4f)
    }
    Spacer(Modifier.height(6.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Legend(stringResource(R.string.autoeq_legend_eq), eqColor)
        if (series != null) {
            Legend(stringResource(R.string.autoeq_legend_raw), rawColor)
            Legend(stringResource(R.string.autoeq_legend_target), targetColor)
            Legend(stringResource(R.string.autoeq_legend_result), resultColor)
        }
    }
}

@Composable
private fun Legend(label: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.size(10.dp)) { drawCircle(color) }
        Spacer(Modifier.width(4.dp))
        Text(label, style = MaterialTheme.typography.labelSmall)
    }
}

private fun interpolate(grid: DoubleArray, values: List<Double>, f: Double): Double {
    if (values.isEmpty()) return 0.0
    if (f <= grid.first()) return values.first()
    if (f >= grid.last()) return values.last()
    val position = ln(f / grid.first()) / ln(2.0) * 12.0
    val i = position.toInt().coerceIn(0, values.size - 2)
    val t = position - i
    return values[i] + (values[i + 1] - values[i]) * t
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SearchSheet(viewModel: AutoEqViewModel, onDismiss: () -> Unit) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val query by viewModel.query.collectAsStateWithLifecycle()
    val results by viewModel.results.collectAsStateWithLifecycle()
    val indexState by viewModel.indexState.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { viewModel.loadIndex() }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            Text(stringResource(R.string.autoeq_search_title), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = query,
                onValueChange = viewModel::setQuery,
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                placeholder = { Text(stringResource(R.string.autoeq_search_hint)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            when (indexState) {
                AutoEqViewModel.IndexState.LOADING -> Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.autoeq_search_loading), style = MaterialTheme.typography.bodySmall)
                }
                AutoEqViewModel.IndexState.ERROR -> Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(R.string.autoeq_search_error),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = { viewModel.loadIndex(force = true) }) { Text(stringResource(R.string.autoeq_retry)) }
                }
                else -> Unit
            }
            if (busy) LinearWavyProgressIndicator(Modifier.fillMaxWidth())
            LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(min = 200.dp, max = 520.dp)) {
                items(results, key = { it.encodedPath }) { entry ->
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clickable(enabled = !busy) { viewModel.select(entry, onDone = onDismiss) }
                            .padding(vertical = 10.dp),
                    ) {
                        Text(entry.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                        Text(entry.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    HorizontalDivider()
                }
            }
            if (query.isNotBlank() && results.isEmpty() && indexState == AutoEqViewModel.IndexState.READY) {
                Text(
                    stringResource(R.string.autoeq_search_empty),
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(vertical = 12.dp),
                )
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun ImportPeqDialog(
    onDismiss: () -> Unit,
    onImport: (String) -> Boolean,
) {
    var text by remember { mutableStateOf("") }
    var error by remember { mutableStateOf(false) }
    val clipboardManager = LocalClipboardManager.current
    val context = LocalContext.current

    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent(),
    ) { uri ->
        if (uri != null) {
            try {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    val content = stream.bufferedReader().use { it.readText() }
                    text = content
                    error = false
                }
            } catch (_: Exception) {}
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.autoeq_import_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            clipboardManager.getText()?.text?.let { clipText ->
                                text = clipText
                                error = false
                            }
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Rounded.ContentPaste, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.autoeq_import_clipboard), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    OutlinedButton(
                        onClick = { filePickerLauncher.launch("*/*") },
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.autoeq_import_file), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                OutlinedTextField(
                    value = text,
                    onValueChange = {
                        text = it
                        error = false
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 120.dp, max = 220.dp),
                    placeholder = { Text(stringResource(R.string.autoeq_import_hint)) },
                    isError = error,
                    supportingText = if (error) {
                        { Text(stringResource(R.string.autoeq_import_error), color = MaterialTheme.colorScheme.error) }
                    } else null,
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (onImport(text)) {
                        onDismiss()
                    } else {
                        error = true
                    }
                },
                enabled = text.isNotBlank(),
            ) {
                Text(stringResource(R.string.autoeq_import_apply))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.common_cancel))
            }
        },
    )
}

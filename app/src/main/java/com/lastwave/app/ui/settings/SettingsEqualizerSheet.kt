package com.lastwave.app.ui.settings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lastwave.app.R
import com.lastwave.app.data.local.EQ_BAND_FREQS_HZ
import com.lastwave.app.data.local.EQ_MAX_GAIN_DB
import com.lastwave.app.data.local.EqualizerPresets
import com.lastwave.app.data.local.EqualizerSettings
import com.lastwave.app.data.local.eqBandLabel
import com.lastwave.app.ui.common.ConnectedButtonGroup
import com.lastwave.app.ui.common.ConnectedButtonItem
import com.lastwave.app.ui.common.adaptiveContentWidth
import com.lastwave.app.ui.common.safeDrawingBottomPadding

internal const val EQ_MAX_DB = EQ_MAX_GAIN_DB

internal fun eqBandCategory(hz: Int): String = when {
    hz <= 40 -> "SUB"
    hz <= 100 -> "BASS"
    hz <= 250 -> "LOW-MID"
    hz <= 1000 -> "MID"
    hz <= 2500 -> "HIGH-MID"
    hz <= 6300 -> "PRES"
    else -> "AIR"
}

@Composable
internal fun EqualizerCurveGraph(
    gains: FloatArray,
    enabled: Boolean,
    modifier: Modifier = Modifier,
) {
    val primaryColor = MaterialTheme.colorScheme.primary
    val onSurfaceVariant = MaterialTheme.colorScheme.onSurfaceVariant
    val outlineVariant = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
    val gridColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.15f)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(130.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLowest)
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val paddingX = 14.dp.toPx()
            val availableW = w - paddingX * 2f
            val baselineY = h / 2f
            val maxDbPx = (h - 22.dp.toPx()) / 2f

            val topY = baselineY - maxDbPx
            val bottomY = baselineY + maxDbPx

            // Baseline (0 dB)
            drawLine(
                color = if (enabled) outlineVariant else outlineVariant.copy(alpha = 0.15f),
                start = Offset(paddingX, baselineY),
                end = Offset(w - paddingX, baselineY),
                strokeWidth = 1.5.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f), 0f),
            )
            // Upper gain limit
            drawLine(
                color = gridColor,
                start = Offset(paddingX, topY),
                end = Offset(w - paddingX, topY),
                strokeWidth = 1.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 6f), 0f),
            )
            // Lower gain limit
            drawLine(
                color = gridColor,
                start = Offset(paddingX, bottomY),
                end = Offset(w - paddingX, bottomY),
                strokeWidth = 1.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 6f), 0f),
            )

            if (gains.isEmpty()) return@Canvas

            val count = gains.size
            val stepX = availableW / (count - 1).coerceAtLeast(1)
            val points = List(count) { i ->
                val x = paddingX + i * stepX
                val gain = if (enabled) gains[i].coerceIn(-EQ_MAX_DB, EQ_MAX_DB) else 0f
                val y = baselineY - (gain / EQ_MAX_DB) * maxDbPx
                Offset(x, y)
            }

            val path = Path()
            val fillPath = Path()

            path.moveTo(points.first().x, points.first().y)
            fillPath.moveTo(points.first().x, baselineY)
            fillPath.lineTo(points.first().x, points.first().y)

            for (i in 0 until points.size - 1) {
                val p0 = points[i]
                val p1 = points[i + 1]
                val controlX1 = p0.x + (p1.x - p0.x) / 2f
                val controlY1 = p0.y
                val controlX2 = p0.x + (p1.x - p0.x) / 2f
                val controlY2 = p1.y
                path.cubicTo(controlX1, controlY1, controlX2, controlY2, p1.x, p1.y)
                fillPath.cubicTo(controlX1, controlY1, controlX2, controlY2, p1.x, p1.y)
            }

            fillPath.lineTo(points.last().x, baselineY)
            fillPath.close()

            if (enabled) {
                drawPath(
                    path = fillPath,
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            primaryColor.copy(alpha = 0.35f),
                            primaryColor.copy(alpha = 0.05f),
                            Color.Transparent,
                        ),
                        startY = topY,
                        endY = bottomY,
                    ),
                )
            }

            drawPath(
                path = path,
                color = if (enabled) primaryColor else onSurfaceVariant.copy(alpha = 0.4f),
                style = Stroke(
                    width = 3.dp.toPx(),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                ),
            )

            for (p in points) {
                val hasBoostOrCut = Math.abs(p.y - baselineY) > 2f && enabled
                drawCircle(
                    color = if (hasBoostOrCut) primaryColor else if (enabled) primaryColor.copy(alpha = 0.7f) else onSurfaceVariant.copy(alpha = 0.3f),
                    radius = if (hasBoostOrCut) 4.5.dp.toPx() else 3.dp.toPx(),
                    center = p,
                )
                if (hasBoostOrCut) {
                    drawCircle(
                        color = Color.White,
                        radius = 2.dp.toPx(),
                        center = p,
                    )
                }
            }
        }

        Column(
            modifier = Modifier.fillMaxHeight().align(Alignment.CenterEnd).padding(end = 2.dp),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.End,
        ) {
            Text("+12dB", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            Text("0dB", fontSize = 9.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f))
            Text("-12dB", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f))
        }
    }
}

@Composable
internal fun EqualizerDialog(
    onDismiss: () -> Unit,
    onOpenAutoEq: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val equalizer by viewModel.equalizer.collectAsStateWithLifecycle()
    val misc by viewModel.misc.collectAsStateWithLifecycle()
    EqualizerSheet(
        eq = equalizer,
        onDismiss = onDismiss,
        onSetEnabled = viewModel::setEqualizerEnabled,
        onPickPreset = viewModel::applyEqPreset,
        onBandPreview = viewModel::previewEqBandGain,
        onBandChange = viewModel::setEqBandGain,
        onOpenAutoEq = onOpenAutoEq,
        onSavePreset = viewModel::saveEqPreset,
        onRenamePreset = viewModel::renameEqPreset,
        onDeletePreset = viewModel::deleteEqPreset,
        isBitPerfectEnabled = misc.isBitPerfectEnabled,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EqualizerSheet(
    eq: EqualizerSettings,
    onDismiss: () -> Unit,
    onSetEnabled: (Boolean) -> Unit,
    onPickPreset: (String) -> Unit,
    onBandPreview: (Int, Float) -> Unit,
    onBandChange: (Int, Float) -> Unit,
    onOpenAutoEq: () -> Unit = {},
    onSavePreset: (String) -> Unit = {},
    onRenamePreset: (String, String) -> Unit = { _, _ -> },
    onDeletePreset: (String) -> Unit = {},
    isBitPerfectEnabled: Boolean = false,
) {
    val localizationContext = androidx.compose.ui.platform.LocalContext.current

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var nameDialogFor by remember { mutableStateOf<String?>(null) }
    var deleteConfirmFor by remember { mutableStateOf<String?>(null) }
    var presetMenuOpen by remember { mutableStateOf(false) }
    var bandGroup by rememberSaveable { mutableStateOf(0) }
    var gains by remember(eq.gainsDb) {
        mutableStateOf(FloatArray(EQ_BAND_FREQS_HZ.size) { index ->
            eq.gainsDb.getOrNull(index)?.takeIf { it.isFinite() }?.coerceIn(-EQ_MAX_DB, EQ_MAX_DB) ?: 0f
        })
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().adaptiveContentWidth(maxWidth = 640.dp)
                .align(Alignment.CenterHorizontally).statusBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp).padding(bottom = 24.dp + safeDrawingBottomPadding()),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.weight(1f)) {
                    Text(localizationContext.getString(com.lastwave.app.R.string.settings_equalizer), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                    Text(localizationContext.getString(com.lastwave.app.R.string.ui_shape_your_sound), style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(checked = eq.enabled, onCheckedChange = onSetEnabled)
            }
            if (isBitPerfectEnabled) {
                Text(
                    localizationContext.getString(com.lastwave.app.R.string.ui_bit_perfect_mode_bypasses_eq_processing_turn_it_off_in_audio),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            ConnectedButtonGroup(
                items = listOf(ConnectedButtonItem(localizationContext.getString(com.lastwave.app.R.string.settings_equalizer), Icons.Rounded.GraphicEq),
                    ConnectedButtonItem("Auto EQ", Icons.Rounded.Headphones)),
                selectedIndex = 0,
                onSelect = { if (it == 1) onOpenAutoEq() },
            )
            EqualizerCurveGraph(gains = gains, enabled = eq.enabled)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(localizationContext.getString(com.lastwave.app.R.string.ui_find_your_sound), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                ConnectedButtonGroup(
                    items = EqualizerPresets.BASS_PRESETS.map { ConnectedButtonItem(it.name) },
                    selectedIndex = EqualizerPresets.BASS_PRESETS.indexOfFirst { it.name == eq.presetName },
                    onSelect = { onPickPreset(EqualizerPresets.BASS_PRESETS[it].name) },
                )
                Box {
                    FilledTonalButton(
                        onClick = { presetMenuOpen = true },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    ) {
                        Text(eq.presetName, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Icon(Icons.Rounded.ExpandMore, contentDescription = localizationContext.getString(com.lastwave.app.R.string.ui_choose_a_preset))
                    }
                    DropdownMenu(expanded = presetMenuOpen, onDismissRequest = { presetMenuOpen = false }) {
                        (EqualizerPresets.ALL + eq.userPresets).forEach { preset ->
                            DropdownMenuItem(text = { Text(preset.name) }, onClick = {
                                presetMenuOpen = false
                                onPickPreset(preset.name)
                            })
                        }
                    }
                }
            }
            Surface(shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
                Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    ConnectedButtonGroup(
                        items = listOf(com.lastwave.app.util.AppLocaleManager.wrap(localizationContext).getString(com.lastwave.app.R.string.autoeq_bass), "Mids", "Treble").map { ConnectedButtonItem(it) },
                        selectedIndex = bandGroup,
                        onSelect = { bandGroup = it },
                    )
                    Row(Modifier.fillMaxWidth().alpha(if (eq.enabled) 1f else 0.45f),
                        horizontalArrangement = Arrangement.SpaceEvenly) {
                        val startBand = bandGroup * 5
                        for (index in startBand until startBand + 5) {
                            EqNativeSlider(
                                gainDb = gains[index], hz = EQ_BAND_FREQS_HZ[index], enabled = eq.enabled,
                                onGainChange = { value ->
                                    gains = gains.copyOf().also { it[index] = value }
                                    onBandPreview(index, value)
                                },
                                onChangeFinished = { onBandChange(index, gains[index]) },
                            )
                        }
                    }
                    Text(localizationContext.getString(com.lastwave.app.R.string.ui_1_s_db_drag_a_band_to_fine_tune, (EQ_MAX_DB.toInt()).toString()), style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth())
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = { onPickPreset(EqualizerPresets.FLAT.name) }) {
                    Icon(Icons.Rounded.RestartAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.set_eq_reset))
                }
                if (eq.userPresets.size < com.lastwave.app.data.local.MAX_USER_EQ_PRESETS) {
                    TextButton(onClick = { nameDialogFor = "" }) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(localizationContext.getString(com.lastwave.app.R.string.ui_save_preset_828897))
                    }
                }
            }
            if (eq.isUserPreset(eq.presetName)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(localizationContext.getString(com.lastwave.app.R.string.ui_edits_save_automatically), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                    TextButton(onClick = { nameDialogFor = eq.presetName }) { Text(localizationContext.getString(com.lastwave.app.R.string.common_rename)) }
                    TextButton(onClick = { deleteConfirmFor = eq.presetName }) { Text(localizationContext.getString(com.lastwave.app.R.string.common_delete)) }
                }
            }
        }
    }
    nameDialogFor?.let { renaming ->
        EqPresetNameDialog(eq = eq, renaming = renaming.ifEmpty { null }, onDismiss = { nameDialogFor = null },
            onConfirm = { name ->
                if (renaming.isEmpty()) onSavePreset(name) else onRenamePreset(renaming, name)
                nameDialogFor = null
            })
    }
    deleteConfirmFor?.let { name ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { deleteConfirmFor = null },
            title = { Text(localizationContext.getString(com.lastwave.app.R.string.dl_delete_title, (name).toString())) },
            text = { Text(localizationContext.getString(com.lastwave.app.R.string.ui_the_current_sound_stays_active_as_custom)) },
            confirmButton = { TextButton(onClick = { onDeletePreset(name); deleteConfirmFor = null }) { Text(localizationContext.getString(com.lastwave.app.R.string.common_delete)) } },
            dismissButton = { TextButton(onClick = { deleteConfirmFor = null }) { Text(localizationContext.getString(com.lastwave.app.R.string.common_cancel)) } },
        )
    }
}

/** Name for a new preset (renaming == null) or a new name for [renaming]. */
@Composable
private fun EqPresetNameDialog(
    eq: com.lastwave.app.data.local.EqualizerSettings,
    renaming: String?,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    val localizationContext = androidx.compose.ui.platform.LocalContext.current

    var name by remember {
        mutableStateOf(renaming ?: com.lastwave.app.data.local.nextEqPresetName(eq))
    }
    val problem = com.lastwave.app.data.local.eqPresetNameProblem(name, eq, renaming)
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (renaming == null) localizationContext.getString(com.lastwave.app.R.string.ui_save_preset_828897) else localizationContext.getString(com.lastwave.app.R.string.ui_rename_preset_52abbe)) },
        text = {
            androidx.compose.material3.OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(com.lastwave.app.data.local.MAX_EQ_PRESET_NAME_LENGTH + 5) },
                singleLine = true,
                label = { Text(localizationContext.getString(com.lastwave.app.R.string.pl_sort_name)) },
                isError = problem != null,
                supportingText = { problem?.let { Text(it) } },
            )
        },
        confirmButton = {
            androidx.compose.material3.TextButton(
                enabled = problem == null,
                onClick = { onConfirm(com.lastwave.app.data.local.cleanEqPresetName(name)) },
            ) { Text(if (renaming == null) localizationContext.getString(com.lastwave.app.R.string.common_save) else localizationContext.getString(com.lastwave.app.R.string.common_rename)) }
        },
        dismissButton = {
            androidx.compose.material3.TextButton(onClick = onDismiss) { Text(localizationContext.getString(com.lastwave.app.R.string.common_cancel)) }
        },
    )
}

/** Gain steps the fader lands on. Fine enough to feel continuous under a finger. */
private const val EQ_FADER_STEP_DB = 0.1f
/** Within this of 0 dB the fader snaps flat, so flat is easy to hit. */
private const val EQ_FADER_SNAP_DB = 0.2f

@Composable
internal fun EqNativeSlider(
    gainDb: Float,
    hz: Int,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onGainChange: (Float) -> Unit,
    onChangeFinished: () -> Unit,
) {
    val localizationContext = androidx.compose.ui.platform.LocalContext.current

    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    val normalized = ((gainDb + EQ_MAX_DB) / (EQ_MAX_DB * 2f)).coerceIn(0f, 1f)
    var isDragging by remember { mutableStateOf(false) }
    // The finger's exact position, unrounded, for the whole drag. Rounding each
    // event's delta onto the already-rounded gain threw slow movements away
    // (they never added up to a step) and then jumped: the "rough" fader.
    var dragGainDb by remember { mutableStateOf(gainDb) }
    val currentGain by rememberUpdatedState(gainDb)
    val currentOnGainChange by rememberUpdatedState(onGainChange)
    val currentOnChangeFinished by rememberUpdatedState(onChangeFinished)

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Numeric Gain on top in a small pill container
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = when {
                !enabled -> MaterialTheme.colorScheme.surfaceContainer
                gainDb > 0f -> MaterialTheme.colorScheme.primaryContainer
                gainDb < 0f -> MaterialTheme.colorScheme.tertiaryContainer
                else -> MaterialTheme.colorScheme.surfaceContainerHighest
            },
        ) {
            Text(
                text = if (gainDb > 0f) "+${"%.1f".format(gainDb)}" else localizationContext.getString(com.lastwave.app.R.string.settings_language_subtitle, ("%.1f".format(gainDb)).toString()),
                fontSize = 11.sp,
                fontWeight = if (gainDb != 0f) FontWeight.Bold else FontWeight.Medium,
                color = when {
                    !enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                    gainDb > 0f -> MaterialTheme.colorScheme.onPrimaryContainer
                    gainDb < 0f -> MaterialTheme.colorScheme.onTertiaryContainer
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                },
                maxLines = 1,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            )
        }

        Spacer(Modifier.height(6.dp))

        // Vertical Track Box
        val trackHeight = 152.dp
        val thumbHeight = 24.dp
        val thumbWidth = 38.dp

        Box(
            modifier = Modifier
                .width(48.dp)
                .height(trackHeight)
                .semantics {
                    contentDescription = "$hz hertz"
                    progressBarRangeInfo = ProgressBarRangeInfo(gainDb, -EQ_MAX_DB..EQ_MAX_DB)
                    if (!enabled) {
                        disabled()
                    } else {
                        setProgress { value ->
                            currentOnGainChange(value.coerceIn(-EQ_MAX_DB, EQ_MAX_DB))
                            currentOnChangeFinished()
                            true
                        }
                    }
                }
                .clip(RoundedCornerShape(22.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                .pointerInput(enabled) {
                    if (!enabled) return@pointerInput
                    detectVerticalDragGestures(
                        onDragStart = {
                            isDragging = true
                            dragGainDb = currentGain
                        },
                        onDragEnd = {
                            isDragging = false
                            currentOnChangeFinished()
                        },
                        onDragCancel = {
                            isDragging = false
                            currentOnChangeFinished()
                        },
                    ) { change, dragAmount ->
                        change.consume()
                        val dbPerPixel = (EQ_MAX_DB * 2f) / size.height.toFloat()
                        dragGainDb = (dragGainDb - dragAmount * dbPerPixel).coerceIn(-EQ_MAX_DB, EQ_MAX_DB)
                        val newGain = dragGainDb.let {
                            if (kotlin.math.abs(it) < EQ_FADER_SNAP_DB) {
                                0f
                            } else {
                                (Math.round(it / EQ_FADER_STEP_DB) * EQ_FADER_STEP_DB)
                                    .coerceIn(-EQ_MAX_DB, EQ_MAX_DB)
                            }
                        }
                        if (newGain != currentGain) {
                            if (newGain == 0f && currentGain != 0f) {
                                haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                            }
                            currentOnGainChange(newGain)
                        }
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            // Center Baseline Line (0 dB)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp)
                    .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
            )

            // Active Level Fill (from baseline to thumb)
            val baselineFraction = 0.5f
            val topFraction = if (normalized >= baselineFraction) 1f - normalized else 1f - baselineFraction
            val heightFraction = Math.abs(normalized - baselineFraction)

            if (heightFraction > 0.01f && enabled) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.55f)
                        .fillMaxHeight(heightFraction)
                        .align(Alignment.TopCenter)
                        .graphicsLayer {
                            translationY = size.height * topFraction
                        }
                        .clip(RoundedCornerShape(6.dp))
                        .background(
                            if (gainDb > 0f) {
                                Brush.verticalGradient(
                                    listOf(
                                        MaterialTheme.colorScheme.primary,
                                        MaterialTheme.colorScheme.primaryContainer,
                                    ),
                                )
                            } else {
                                Brush.verticalGradient(
                                    listOf(
                                        MaterialTheme.colorScheme.tertiaryContainer,
                                        MaterialTheme.colorScheme.tertiary,
                                    ),
                                )
                            },
                        ),
                )
            }

            // Tactile Hardware Capsule Thumb Knob
            Box(
                modifier = Modifier
                    .size(width = thumbWidth, height = thumbHeight)
                    .align(Alignment.TopCenter)
                    .graphicsLayer {
                        val maxTravel = (trackHeight - thumbHeight).toPx()
                        translationY = maxTravel * (1f - normalized)
                    }
                    .shadow(if (isDragging) 8.dp else 3.dp, RoundedCornerShape(12.dp))
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                // Double grip ridges
                Column(
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        modifier = Modifier
                            .size(width = 14.dp, height = 2.dp)
                            .clip(RoundedCornerShape(1.dp))
                            .background(
                                if (enabled) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                            ),
                    )
                    Box(
                        modifier = Modifier
                            .size(width = 14.dp, height = 2.dp)
                            .clip(RoundedCornerShape(1.dp))
                            .background(
                                if (enabled) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                            ),
                    )
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        // Frequency Label
        Text(
            text = eqBandLabel(hz),
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = if (gainDb != 0f && enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
        )
        Text(
            text = eqBandCategory(hz),
            fontSize = 9.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
            maxLines = 1,
        )
    }
}

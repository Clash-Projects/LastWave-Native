package com.lastwave.app.ui.sound

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.toPath
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lastwave.app.R
import com.lastwave.app.data.skin.OnlineSkinState
import com.lastwave.app.data.sound.SoundControl
import com.lastwave.app.data.sound.SoundLogo
import com.lastwave.app.data.sound.SoundPreset
import com.lastwave.app.data.sound.SoundSpec
import com.lastwave.app.ui.common.ExpressiveInlineLoadingIndicator
import com.lastwave.app.ui.player.MiniPlayerAwareSnackbarHost
import com.lastwave.app.ui.skin.GalleryProblem
import com.lastwave.app.ui.skin.GalleryRow
import com.lastwave.app.ui.skin.SkinAlertDialog
import com.lastwave.app.ui.skin.SkinCornerShape
import com.lastwave.app.ui.skin.SkinGalleryViewModel.OnlineList
import com.lastwave.app.ui.skin.SkinSectionHeader
import com.lastwave.app.ui.skin.byLine
import com.lastwave.app.ui.skin.isUpdate
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** Settings > Sound modules: pick the one that is on, move its controls, add or delete one. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SoundModulesScreen(onBack: () -> Unit, viewModel: SoundModulesViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val installed by viewModel.installed.collectAsStateWithLifecycle()
    val active by viewModel.active.collectAsStateWithLifecycle()
    val trouble by viewModel.trouble.collectAsStateWithLifecycle()
    val notice by viewModel.notice.collectAsStateWithLifecycle()
    val online by viewModel.online.collectAsStateWithLifecycle()
    val states by viewModel.states.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var pendingDelete by remember { mutableStateOf<SoundSpec?>(null) }

    // "*/*": file providers rarely know .json; the parser checks the contents.
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.import(uri)
    }

    LaunchedEffect(notice) {
        val message = when (val n = notice ?: return@LaunchedEffect) {
            is SoundModulesViewModel.Notice.Installed -> context.getString(R.string.sound_installed, n.name).takeIf { n.version == null }
                ?: context.getString(R.string.skin_gallery_now_at, n.name, n.version)
            is SoundModulesViewModel.Notice.Failed -> n.reason?.let { context.getString(R.string.sound_import_failed_reason, it) }
                ?: context.getString(R.string.sound_import_failed)
        }
        snackbar.showSnackbar(message)
        // After, not before: clearing restarts this effect, which would take the message down at once.
        viewModel.clearNotice()
    }

    pendingDelete?.let { sound ->
        SkinAlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text(stringResource(R.string.skin_delete_title, sound.name)) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.delete(sound.id)
                    pendingDelete = null
                }) { Text(stringResource(R.string.skin_delete)) }
            },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text(stringResource(R.string.common_cancel)) } },
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.sound_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null) }
                },
                actions = {
                    IconButton(onClick = { picker.launch(arrayOf("application/json", "*/*")) }) {
                        Icon(Icons.Rounded.Add, contentDescription = stringResource(R.string.sound_import))
                    }
                },
            )
        },
        snackbarHost = { MiniPlayerAwareSnackbarHost(snackbar) },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
        ) {
            item(key = "off") {
                SoundRow(stringResource(R.string.sound_off), stringResource(R.string.sound_off_sub), active == null, { viewModel.turnOn(null) })
            }
            items(installed, key = { "sound/${it.id}" }) { sound ->
                val on = active?.takeIf { it.spec.id == sound.id }
                Column(Modifier.fillMaxWidth()) {
                    SoundRow(
                        title = sound.name,
                        subtitle = listOfNotNull(
                            sound.about,
                            listOfNotNull(sound.author, sound.version?.let { "v$it" }).joinToString(" · ").ifEmpty { null },
                        ).joinToString("\n").ifEmpty { null },
                        logo = { SoundLogoTile(sound.logo, sound.name) },
                        selected = on != null,
                        onSelect = { if (on == null) viewModel.turnOn(sound.id) },
                        onDelete = { pendingDelete = sound },
                    )
                    if (on != null) {
                        trouble?.let {
                            Text(
                                stringResource(
                                    when (it) {
                                        SoundModulesViewModel.Trouble.BYPASSED -> R.string.sound_bypassed
                                        SoundModulesViewModel.Trouble.OVERLOADED -> R.string.sound_overloaded
                                    },
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                            )
                        }
                        SoundControls(
                            sound = sound,
                            values = on.values,
                            onPreset = { viewModel.use(it) },
                            onChange = viewModel::setControl,
                            onDone = { viewModel.saveControls() },
                        )
                        if (sound.controls.isNotEmpty()) {
                            TextButton(onClick = { viewModel.resetControls() }, modifier = Modifier.padding(start = 4.dp)) {
                                Text(stringResource(R.string.sound_reset))
                            }
                        }
                    }
                }
            }
            onlineSounds(online, states, busy, viewModel)
        }
    }
}

private fun LazyListScope.onlineSounds(
    online: OnlineList,
    states: Map<String, OnlineSkinState>,
    busy: String?,
    viewModel: SoundModulesViewModel,
) {
    item(key = "online") {
        SkinSectionHeader(stringResource(R.string.skin_gallery_online)) {
            if (online is OnlineList.Ready) {
                IconButton(onClick = viewModel::browse) {
                    Icon(Icons.Rounded.Refresh, contentDescription = stringResource(R.string.sound_check))
                }
            }
        }
    }
    when (online) {
        OnlineList.Closed -> item(key = "online/browse") {
            ListItem(
                modifier = Modifier.fillMaxWidth().clickable(onClick = viewModel::browse),
                colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.background),
                headlineContent = { Text(stringResource(R.string.sound_browse)) },
                supportingContent = { Text(stringResource(R.string.sound_browse_sub)) },
            )
        }
        OnlineList.Loading -> item(key = "online/loading") {
            Row(
                Modifier.fillMaxWidth().padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ExpressiveInlineLoadingIndicator()
                Text(stringResource(R.string.sound_loading), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        OnlineList.Offline -> item(key = "online/offline") { GalleryProblem(stringResource(R.string.sound_offline), viewModel::browse) }
        OnlineList.Failed -> item(key = "online/failed") { GalleryProblem(stringResource(R.string.sound_failed), viewModel::browse) }
        is OnlineList.Ready -> {
            if (online.skins.isEmpty()) {
                item(key = "online/empty") {
                    Text(
                        stringResource(R.string.sound_none),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
            // Updates first.
            items(online.skins.sortedByDescending { states[it.id].isUpdate }, key = { "online/sound/${it.id}" }) { sound ->
                val state = states[sound.id]
                GalleryRow(
                    name = sound.name,
                    by = byLine(sound.author, sound.version),
                    description = sound.description,
                    preview = null,
                    state = state,
                    installing = busy == sound.id,
                    enabled = busy == null,
                    onInstall = { viewModel.install(sound, state.isUpdate) },
                    picture = { SoundLogoTile(sound.logo, sound.name) },
                )
            }
        }
    }
}

@Composable
private fun SoundRow(
    title: String,
    subtitle: String?,
    selected: Boolean,
    onSelect: () -> Unit,
    onDelete: (() -> Unit)? = null,
    logo: (@Composable () -> Unit)? = null,
) {
    ListItem(
        modifier = Modifier.fillMaxWidth().selectable(selected = selected, role = Role.RadioButton, onClick = onSelect),
        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.background),
        leadingContent = {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                RadioButton(selected = selected, onClick = null)
                logo?.invoke()
            }
        },
        headlineContent = { Text(title) },
        supportingContent = subtitle?.let { text -> @Composable { Text(text) } },
        trailingContent = onDelete?.let { delete ->
            @Composable {
                IconButton(onClick = delete) { Icon(Icons.Rounded.Delete, contentDescription = stringResource(R.string.skin_delete)) }
            }
        },
    )
}

/** Presets, then the controls without a group, then each group behind its own heading. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SoundControls(
    sound: SoundSpec,
    values: Map<String, Float>,
    onPreset: (SoundPreset) -> Unit,
    onChange: (String, Float) -> Unit,
    onDone: () -> Unit,
) {
    val groups = remember(sound) { sound.controls.groupBy { it.group } }
    // Without loose controls the first group shows, so the page never opens on headings alone.
    var open by rememberSaveable(sound.id) { mutableStateOf(listOfNotNull(groups.keys.first().takeIf { null !in groups })) }

    @Composable
    fun Rows(controls: List<SoundControl>) = controls.forEach { control ->
        SoundControlRow(control, values.getValue(control.id), { onChange(control.id, it) }, onDone)
    }

    Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (sound.presets.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                sound.presets.forEach { preset ->
                    FilterChip(
                        selected = preset.values.all { (id, value) -> abs(values.getValue(id) - value) < 1e-4f },
                        onClick = { onPreset(preset) },
                        label = { Text(preset.name) },
                    )
                }
            }
        }
        groups[null]?.let { Rows(it) }
        groups.forEach { (group, controls) ->
            if (group == null) return@forEach
            val isOpen = group in open
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable(role = Role.Button) { open = if (isOpen) open - group else open + group },
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    group,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.semantics { heading() },
                )
                Icon(
                    if (isOpen) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = stringResource(if (isOpen) R.string.sound_group_close else R.string.sound_group_open),
                )
            }
            if (isOpen) Rows(controls)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SoundControlRow(control: SoundControl, value: Float, onChange: (Float) -> Unit, onDone: () -> Unit) {
    val set = { new: Float ->
        onChange(new)
        onDone()
    }
    Column(
        Modifier
            .fillMaxWidth()
            .then(
                if (!control.isSwitch) Modifier
                else Modifier.toggleable(value = value >= 0.5f, role = Role.Switch) { set(if (it) 1f else 0f) },
            ),
    ) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = if (control.isSwitch) 48.dp else 0.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(control.label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                control.about?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            when {
                control.isSwitch -> Switch(checked = value >= 0.5f, onCheckedChange = null)
                control.options.isEmpty() -> Text(control.shown(value), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
            }
        }
        if (control.options.isNotEmpty()) {
            FlowRow(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                control.options.forEachIndexed { index, option ->
                    FilterChip(selected = value.roundToInt() == index, onClick = { set(index.toFloat()) }, label = { Text(option.label) })
                }
            }
        } else if (!control.isSwitch) {
            Slider(
                value = control.along(value),
                onValueChange = { onChange(control.valueAt(it)) },
                onValueChangeFinished = onDone,
                modifier = Modifier.fillMaxWidth().semantics {
                    contentDescription = control.label
                    stateDescription = control.shown(value)
                },
            )
        }
    }
}

/** With a unit the number itself, otherwise how far along the slider is. */
private fun SoundControl.shown(value: Float): String {
    if (unit == null) return "${(along(value) * 100).roundToInt()}%"
    val decimals = if (step >= 1f || max - min >= 50f) 0 else if (max - min >= 5f) 1 else 2
    val number = String.format(Locale.getDefault(), "%.${decimals}f", value)
    return if (unit == "°") "$number°" else "$number $unit"
}

/** The module's logo, or its first letter when the maker drew none. */
@Composable
private fun SoundLogoTile(logo: SoundLogo?, name: String) {
    val shape = SkinCornerShape(12.dp)
    if (logo == null) {
        Box(
            Modifier.size(48.dp).clip(shape).background(MaterialTheme.colorScheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center,
        ) {
            Text(name.take(1).uppercase(), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }
    val paths = remember(logo) { logo.shapes.map { it to it.path.toPath() } }
    val background = remember(logo) { logo.background.map(::Color).let { if (it.size == 1) it + it else it } }
    Canvas(Modifier.size(48.dp).clip(shape)) {
        drawRect(Brush.linearGradient(background))
        scale(size.minDimension / logo.size, pivot = Offset.Zero) {
            paths.forEach { (part, path) ->
                part.fill?.let { drawPath(path, Color(it)) }
                part.stroke?.let { drawPath(path, Color(it), style = Stroke(part.width, cap = StrokeCap.Round, join = StrokeJoin.Round)) }
            }
        }
    }
}

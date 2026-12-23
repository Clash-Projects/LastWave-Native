package com.lastwave.app.ui.sound

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lastwave.app.R
import com.lastwave.app.data.skin.OnlineSkinState
import com.lastwave.app.data.sound.SoundControl
import com.lastwave.app.data.sound.SoundSpec
import com.lastwave.app.ui.common.ExpressiveInlineLoadingIndicator
import com.lastwave.app.ui.player.MiniPlayerAwareSnackbarHost
import com.lastwave.app.ui.skin.GalleryProblem
import com.lastwave.app.ui.skin.GalleryRow
import com.lastwave.app.ui.skin.SkinAlertDialog
import com.lastwave.app.ui.skin.SkinGalleryViewModel.OnlineList
import com.lastwave.app.ui.skin.SkinSectionHeader
import com.lastwave.app.ui.skin.byLine
import com.lastwave.app.ui.skin.isUpdate
import java.util.Locale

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
                                modifier = Modifier.padding(start = 56.dp, end = 16.dp, bottom = 8.dp),
                            )
                        }
                        sound.controls.forEach { control ->
                            SoundControlRow(
                                control = control,
                                value = on.values.getValue(control.id),
                                onChange = { viewModel.setControl(control.id, it) },
                                onDone = { viewModel.saveControls() },
                            )
                        }
                        if (sound.controls.isNotEmpty()) {
                            TextButton(onClick = { viewModel.resetControls() }, modifier = Modifier.padding(start = 44.dp)) {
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
                    hasPicture = false,
                )
            }
        }
    }
}

@Composable
private fun SoundRow(title: String, subtitle: String?, selected: Boolean, onSelect: () -> Unit, onDelete: (() -> Unit)? = null) {
    ListItem(
        modifier = Modifier.fillMaxWidth().selectable(selected = selected, role = Role.RadioButton, onClick = onSelect),
        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.background),
        leadingContent = { RadioButton(selected = selected, onClick = null) },
        headlineContent = { Text(title) },
        supportingContent = subtitle?.let { text -> @Composable { Text(text) } },
        trailingContent = onDelete?.let { delete ->
            @Composable {
                IconButton(onClick = delete) { Icon(Icons.Rounded.Delete, contentDescription = stringResource(R.string.skin_delete)) }
            }
        },
    )
}

@Composable
private fun SoundControlRow(control: SoundControl, value: Float, onChange: (Float) -> Unit, onDone: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(start = 56.dp, end = 16.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(control.label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Text(control.shown(value), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
        }
        Slider(
            value = value,
            onValueChange = onChange,
            onValueChangeFinished = onDone,
            valueRange = control.min..control.max,
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = control.label },
        )
    }
}

/** With a unit the number itself, otherwise how far along the slider is. */
private fun SoundControl.shown(value: Float): String {
    if (unit == null) return "${Math.round(position(value) * 100)}%"
    val number = String.format(Locale.getDefault(), if (max - min >= 5f) "%.0f" else "%.2f", value)
    return if (unit == "°") "$number°" else "$number $unit"
}

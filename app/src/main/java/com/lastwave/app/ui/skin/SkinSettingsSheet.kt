package com.lastwave.app.ui.skin

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import com.lastwave.app.ui.skin.SkinAlertDialog as AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import com.lastwave.app.ui.theme.ThemedSwitch as Switch
import androidx.compose.material3.Text
import com.lastwave.app.ui.theme.ThemedTextButton as TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.lastwave.app.R
import com.lastwave.app.data.skin.Skin
import com.lastwave.app.data.skin.SkinParser
import com.lastwave.app.data.skin.SkinSetting
import com.lastwave.app.data.skin.SkinSettingType
import com.lastwave.app.ui.common.ExpressiveModalSheet
import com.lastwave.app.ui.settings.SectionLabel
import com.lastwave.app.ui.settings.lastWaveSliderColors
import com.lastwave.app.ui.settings.lastWaveSwitchColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.conflate

/** What [skin] lets the user set. It is on, so the app behind the sheet follows every change. */
@Composable
internal fun SkinSettingsSheet(skin: Skin, viewModel: SkinsViewModel, onDismiss: () -> Unit) {
    var picking by rememberSaveable { mutableStateOf<String?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val setting = picking
        if (uri != null && setting != null) viewModel.setPicture(skin.id, setting, uri)
    }
    var confirmReset by remember { mutableStateOf(false) }
    ExpressiveModalSheet(
        title = skin.name,
        subtitle = stringResource(R.string.skin_set_title),
        onDismiss = onDismiss,
        scrollable = true,
        headerTrailing = {
            if (skin.settings.any { skin.values[it.id] != it.default }) {
                TextButton(onClick = { confirmReset = true }) { Text(stringResource(R.string.common_reset)) }
            }
        },
    ) {
        skin.settings
            .filter { it.condition?.holds { name -> skin.values[name.removePrefix("$")] } ?: true }
            .groupBy { it.group }
            .forEach { (group, settings) ->
                if (group != null) {
                    Spacer(Modifier.height(12.dp))
                    SectionLabel(group)
                }
                settings.forEach { setting ->
                    key(setting.id) {
                        SettingControl(
                            setting, skin,
                            onChange = { viewModel.setSetting(skin.id, setting.id, it) },
                            onPickPicture = {
                                picking = setting.id
                                picker.launch(arrayOf("image/*"))
                            },
                        )
                    }
                }
            }
    }
    // After the sheet, so its window opens above the sheet's.
    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            title = { Text(stringResource(R.string.skin_set_reset_title)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmReset = false
                    viewModel.resetSettings(skin.id)
                }) { Text(stringResource(R.string.common_reset)) }
            },
            dismissButton = { TextButton(onClick = { confirmReset = false }) { Text(stringResource(R.string.common_cancel)) } },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SettingControl(setting: SkinSetting, skin: Skin, onChange: (String?) -> Unit, onPickPicture: () -> Unit) {
    val value = skin.values[setting.id] ?: setting.default
    when (setting.type) {
        SkinSettingType.SLIDER -> SliderControl(setting, value, onChange)
        SkinSettingType.COLOR ->
            ColorRow(setting.name, setting.description, SkinParser.color(value), MaterialTheme.colorScheme.primary, onChange)
        SkinSettingType.CHOICE -> {
            LabelColumn(setting.name, setting.description, Modifier.padding(top = 12.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                setting.choices.forEach { choice ->
                    FilterChip(selected = choice.id == value, onClick = { onChange(choice.id) }, label = { Text(choice.name) })
                }
            }
        }
        SkinSettingType.SWITCH -> {
            val on = value.toBoolean()
            Row(
                Modifier
                    .fillMaxWidth()
                    .toggleable(value = on, role = Role.Switch, onValueChange = { onChange("$it") })
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                LabelColumn(setting.name, setting.description, Modifier.weight(1f))
                Switch(checked = on, onCheckedChange = null, onDragCommit = { onChange("$it") }, colors = lastWaveSwitchColors())
            }
        }
        SkinSettingType.TEXT -> TextControl(setting, value, onChange)
        SkinSettingType.PICTURE -> Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            LabelColumn(setting.name, setting.description, Modifier.weight(1f))
            if (value != setting.default) {
                TextButton(onClick = { onChange(null) }) { Text(stringResource(R.string.skin_ed_default)) }
            }
            TextButton(onClick = onPickPicture) { Text(stringResource(R.string.skin_ed_choose)) }
            val file = remember(skin.id, value) { skin.file(value) }
            if (file != null) {
                AsyncImage(
                    file,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(48.dp).clip(SkinCornerShape(8.dp)),
                )
            }
        }
    }
}

@Composable
private fun SliderControl(setting: SkinSetting, value: String, onChange: (String) -> Unit) {
    // The finger's value: each change rereads the skin and restyles the app, so the saved one trails behind.
    var moved by remember { mutableStateOf<String?>(null) }
    var held by remember { mutableStateOf(false) }
    val change by rememberUpdatedState(onChange)
    LaunchedEffect(Unit) {
        snapshotFlow { moved }.conflate().collect { now ->
            if (now != null) {
                change(now)
                delay(LIVE_MS)
            }
        }
    }
    LaunchedEffect(value) { if (!held) moved = null }
    val shown = moved ?: value
    val label = if (setting.unit.isEmpty()) shown else "$shown ${setting.unit}"
    Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        LabelColumn(setting.name, setting.description, Modifier.weight(1f))
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Slider(
        value = shown.toFloat(),
        onValueChange = {
            held = true
            moved = setting.clean(it.toString())
        },
        onValueChangeFinished = {
            held = false
            moved?.let(onChange)
        },
        valueRange = setting.min.toFloat()..setting.max.toFloat(),
        colors = lastWaveSliderColors(),
        modifier = Modifier.semantics {
            contentDescription = setting.name
            stateDescription = label
        },
    )
}

@Composable
private fun TextControl(setting: SkinSetting, value: String, onChange: (String) -> Unit) {
    var text by remember { mutableStateOf(value) }
    var sent by remember { mutableStateOf(value) }
    LaunchedEffect(value) {
        // Not what was typed here, so it was reset.
        if (value != sent) {
            text = value
            sent = value
        }
    }
    LaunchedEffect(text) {
        delay(TYPING_MS)
        if (text != sent) {
            sent = text
            onChange(text)
        }
    }
    OutlinedTextField(
        value = text,
        onValueChange = { text = it.take(SkinSetting.MAX_TEXT) },
        label = { Text(setting.name) },
        supportingText = setting.description?.let { about -> @Composable { Text(about) } },
        singleLine = true,
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
    )
}

private const val LIVE_MS = 150L
private const val TYPING_MS = 400L

package com.lastwave.app.ui.skin

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import com.lastwave.app.ui.skin.SkinAlertDialog as AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.lastwave.app.R
import com.lastwave.app.data.skin.SkinColor
import com.lastwave.app.data.skin.SkinParser

@Composable
internal fun Heading(label: Int) {
    Text(
        stringResource(label),
        style = MaterialTheme.typography.titleLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 28.dp, bottom = 8.dp),
    )
}

@Composable
internal fun Toggle(label: Int, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(value = on, role = Role.Switch, onValueChange = onChange).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(label), Modifier.weight(1f))
        Switch(checked = on, onCheckedChange = null)
    }
}

/** [options] are words of the skin format, shown as they are written there. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun Choices(label: Int, options: List<String>, selected: String?, onPick: (String) -> Unit) {
    Text(stringResource(label), Modifier.padding(top = 12.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { option ->
            FilterChip(
                selected = option.equals(selected, ignoreCase = true),
                onClick = { onPick(option) },
                label = { Text(option) },
            )
        }
    }
}

/** Saves when the finger lifts: each save rereads the skin and restyles the whole app. */
@Composable
internal fun Amount(label: Int, value: Float, range: ClosedFloatingPointRange<Float>, onDone: (Float) -> Unit) {
    var shown by remember(value) { mutableFloatStateOf(value) }
    val name = stringResource(label)
    Text("$name: ${"%.2f".format(shown)}", Modifier.padding(top = 12.dp))
    Slider(
        value = shown.coerceIn(range),
        onValueChange = { shown = it },
        onValueChangeFinished = { onDone(shown) },
        valueRange = range,
        modifier = Modifier.semantics { contentDescription = name },
    )
}

/** A file the skin holds; [onClear] null means it can be replaced but not removed. */
@Composable
internal fun PickRow(label: Int, file: String?, onClear: (() -> Unit)?, onPick: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(label), Modifier.weight(1f))
        if (file != null && onClear != null) {
            TextButton(onClick = onClear) { Text(stringResource(R.string.skin_ed_default)) }
        }
        TextButton(onClick = onPick) { Text(stringResource(R.string.skin_ed_choose)) }
    }
}

internal fun SkinColor.hex(): String = "#%08X".format(argb and 0xFFFFFFFFL)

private fun Color.hex(): String = SkinColor(toArgb().toLong() and 0xFFFFFFFFL).hex()

@Composable
internal fun LabelColumn(label: String, description: String?, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(label)
        description?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** A colour the skin may leave out: [value] is null then, and [shown] is what the app uses instead. */
@Composable
internal fun ColorRow(label: Int, value: SkinColor?, shown: Color, onPick: (String?) -> Unit) =
    ColorRow(stringResource(label), null, value, shown, onPick)

@Composable
internal fun ColorRow(label: String, description: String?, value: SkinColor?, shown: Color, onPick: (String?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val color = value?.toColor() ?: shown
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button) { open = true }.padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LabelColumn(label, description, Modifier.weight(1f))
        Text(
            value?.hex() ?: stringResource(R.string.skin_ed_default),
            Modifier.padding(end = 12.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Box(Modifier.size(28.dp).background(color, CircleShape).border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape))
    }
    if (open) {
        ColorDialog(label, color, onDismiss = { open = false }) {
            open = false
            onPick(it)
        }
    }
}

@Composable
private fun ColorDialog(label: String, start: Color, onDismiss: () -> Unit, onPick: (String?) -> Unit) {
    var hex by remember { mutableStateOf(start.hex()) }
    // Kept beside the hex text: grey has no hue, so reading it back from the colour would lose the slider's place.
    val hsv = remember { FloatArray(3).also { android.graphics.Color.colorToHSV(start.toArgb(), it) } }
    var hue by remember { mutableFloatStateOf(hsv[0]) }
    var saturation by remember { mutableFloatStateOf(hsv[1]) }
    var brightness by remember { mutableFloatStateOf(hsv[2]) }
    fun fromSliders() {
        hex = Color.hsv(hue.coerceIn(0f, 360f), saturation.coerceIn(0f, 1f), brightness.coerceIn(0f, 1f)).hex()
    }
    val parsed = SkinParser.color(hex)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(label) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Box(Modifier.fillMaxWidth().height(48.dp).background(parsed?.toColor() ?: Color.Transparent, SkinCornerShape(12.dp)))
                OutlinedTextField(
                    value = hex,
                    onValueChange = { typed ->
                        hex = typed.take(9)
                        SkinParser.color(hex)?.let {
                            android.graphics.Color.colorToHSV(it.argb.toInt(), hsv)
                            hue = hsv[0]
                            saturation = hsv[1]
                            brightness = hsv[2]
                        }
                    },
                    label = { Text(stringResource(R.string.skin_ed_hex)) },
                    isError = parsed == null,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                )
                HsvSlider(R.string.skin_ed_hue, hue, 360f) { hue = it; fromSliders() }
                HsvSlider(R.string.skin_ed_saturation, saturation, 1f) { saturation = it; fromSliders() }
                HsvSlider(R.string.skin_ed_brightness, brightness, 1f) { brightness = it; fromSliders() }
            }
        },
        confirmButton = {
            TextButton(enabled = parsed != null, onClick = { onPick(hex) }) { Text(stringResource(R.string.common_apply)) }
        },
        dismissButton = {
            TextButton(onClick = { onPick(null) }) { Text(stringResource(R.string.skin_ed_default)) }
        },
    )
}

@Composable
private fun HsvSlider(label: Int, value: Float, max: Float, onChange: (Float) -> Unit) {
    val name = stringResource(label)
    Text(name, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodySmall)
    Slider(
        value = value,
        onValueChange = onChange,
        valueRange = 0f..max,
        modifier = Modifier.semantics { contentDescription = name },
    )
}

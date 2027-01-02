package com.lastwave.app.ui.settings

import com.lastwave.app.ui.theme.LiquidSlider
import com.lastwave.app.ui.skin.SkinCard
import com.lastwave.app.ui.skin.SkinCornerShape
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Casino
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Save
import com.lastwave.app.ui.skin.SkinAlertDialog as AlertDialog
import com.lastwave.app.ui.theme.ThemedButton as Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import com.lastwave.app.ui.theme.ThemedIcon as Icon
import com.lastwave.app.ui.theme.ThemedIconButton as IconButton
import androidx.compose.material3.MaterialTheme
import com.lastwave.app.ui.theme.ThemedOutlinedButton as OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import com.lastwave.app.ui.theme.ThemedTextButton as TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.lastwave.app.data.local.AccentMode
import com.lastwave.app.data.local.SavedAccentPreset
import java.util.Locale
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

@Composable
internal fun AccentSettingsPage(
    currentMode: AccentMode,
    currentHex: String,
    savedPresets: List<SavedAccentPreset>,
    onApply: (Color) -> Unit,
    onPickMonochrome: () -> Unit,
    onSavePreset: (name: String, hex: String) -> Unit,
    onDeletePreset: (String) -> Unit,
) {
    var draftHex by rememberSaveable(currentHex) { mutableStateOf(normalizeAccentHex(currentHex)) }
    var showSaveDialog by rememberSaveable { mutableStateOf(false) }
    var presetName by rememberSaveable { mutableStateOf("") }
    val draftColor = remember(draftHex) { parseAccentColor(draftHex) }
    val hsl = remember(draftHex) { FloatArray(3).also { androidx.core.graphics.ColorUtils.colorToHSL(draftColor.toArgb(), it) } }
    var hue by remember(draftHex) { mutableStateOf(hsl[0]) }
    var saturation by remember(draftHex) { mutableStateOf(hsl[1]) }
    var lightness by remember(draftHex) { mutableStateOf(hsl[2].coerceIn(0.15f, 0.85f)) }
    val selectedColor = Color.hsl(hue, saturation, lightness)
    val selectedHex = selectedColor.toAccentHex()

    Column(
        modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Choose your accent", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text(
                "Shape the color used across buttons, highlights, and selections.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        AccentShowcasePreview(selectedColor)

        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SectionLabel("App presets")
            AccentPresetGrid(
                currentMode = currentMode,
                selectedHex = currentHex,
                onPickPreset = { hex -> onApply(parseAccentColor(hex)) },
                onPickMono = onPickMonochrome,
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Color studio", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text("Drag the dial to choose hue and saturation", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                OutlinedButton(
                    onClick = {
                        hue = kotlin.random.Random.nextFloat() * 360f
                        saturation = 0.58f + kotlin.random.Random.nextFloat() * 0.36f
                        lightness = 0.38f + kotlin.random.Random.nextFloat() * 0.28f
                    },
                    shape = SkinCornerShape(18.dp),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                ) {
                    Icon(Icons.Rounded.Casino, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Roll color")
                }
            }

            HueSaturationDial(
                hue = hue,
                saturation = saturation,
                selectedColor = selectedColor,
                onChange = { newHue, newSaturation ->
                    hue = newHue
                    saturation = newSaturation
                },
            )

            AccentSlider(
                label = "Saturation",
                value = saturation,
                valueLabel = "${(saturation * 100).roundToInt()}%",
                preview = Color.hsl(hue, saturation, lightness),
                onValueChange = { saturation = it },
            )
            AccentSlider(
                label = "Lightness",
                value = lightness,
                valueLabel = "${(lightness * 100).roundToInt()}%",
                preview = Color.hsl(hue, saturation, lightness),
                range = 0.15f..0.85f,
                onValueChange = { lightness = it },
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(Modifier.size(34.dp).clip(CircleShape).background(selectedColor))
                Column(Modifier.weight(1f)) {
                    Text("Color code", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(selectedHex, style = MaterialTheme.typography.titleSmall, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold)
                }
                Text("HSL", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(
                    onClick = { showSaveDialog = true },
                    modifier = Modifier.weight(1f).height(52.dp),
                    shape = SkinCornerShape(18.dp),
                ) {
                    Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Save preset")
                }
                Button(
                    onClick = { onApply(selectedColor) },
                    modifier = Modifier.weight(1f).height(52.dp),
                    shape = SkinCornerShape(18.dp),
                ) {
                    Text("Apply color")
                }
            }
        }

        if (savedPresets.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionLabel("Your saved colors")
                savedPresets.forEach { preset ->
                    SavedAccentPresetRow(
                        preset = preset,
                        onApply = { onApply(parseAccentColor(preset.hex)) },
                        onDelete = { onDeletePreset(preset.name) },
                    )
                }
            }
        }
    }

    if (showSaveDialog) {
        AlertDialog(
            onDismissRequest = { showSaveDialog = false },
            title = { Text("Save color preset") },
            text = {
                OutlinedTextField(
                    value = presetName,
                    onValueChange = { presetName = it.take(28) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("Preset name") },
                    placeholder = { Text("e.g. Sunset gold") },
                )
            },
            confirmButton = {
                TextButton(
                    enabled = presetName.isNotBlank(),
                    onClick = {
                        onSavePreset(presetName.trim(), selectedHex)
                        presetName = ""
                        showSaveDialog = false
                    },
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showSaveDialog = false }) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun AccentShowcasePreview(color: Color) {
    val animatedColor by animateColorAsState(color, animationSpec = tween(180), label = "accentPreview")
    SkinCard(
        shape = SkinCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(Modifier.size(48.dp).clip(SkinCornerShape(16.dp)).background(animatedColor))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("Preview only", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("Buttons & highlights", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            }
            Box(
                Modifier.clip(SkinCornerShape(16.dp)).background(animatedColor).padding(horizontal = 16.dp, vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text("Accent", color = contrastingText(animatedColor), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun HueSaturationDial(
    hue: Float,
    saturation: Float,
    selectedColor: Color,
    onChange: (hue: Float, saturation: Float) -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val dialSize = minOf(maxWidth, 300.dp)
        val density = androidx.compose.ui.platform.LocalDensity.current
        val brushes = remember(dialSize, density) {
            val diameter = with(density) { dialSize.toPx() }
            val center = Offset(diameter / 2f, diameter / 2f)
            val radius = diameter / 2f
            (0 until 360 step 2).map { degree ->
                Brush.radialGradient(
                    colors = listOf(Color.White, Color.hsl(degree.toFloat(), 1f, 0.5f)),
                    center = center,
                    radius = radius,
                )
            }
        }

        Canvas(
            Modifier
                .size(dialSize)
                .semantics { contentDescription = "Hue and saturation color wheel" }
                .pointerInput(Unit) {
                    fun update(position: Offset) {
                        val centerX = size.width / 2f
                        val centerY = size.height / 2f
                        val dx = position.x - centerX
                        val dy = position.y - centerY
                        val newHue = (atan2(dy, dx) * 180f / PI.toFloat() + 90f + 360f) % 360f
                        val newSaturation = (hypot(dx, dy) / (min(size.width, size.height) / 2f)).coerceIn(0f, 1f)
                        onChange(newHue, newSaturation)
                    }
                    detectTapGestures(onTap = ::update)
                }
                .pointerInput(Unit) {
                    fun update(position: Offset) {
                        val dx = position.x - size.width / 2f
                        val dy = position.y - size.height / 2f
                        val newHue = (atan2(dy, dx) * 180f / PI.toFloat() + 90f + 360f) % 360f
                        val newSaturation = (hypot(dx, dy) / (min(size.width, size.height) / 2f)).coerceIn(0f, 1f)
                        onChange(newHue, newSaturation)
                    }
                    detectDragGestures(
                        onDragStart = ::update,
                        onDrag = { change, _ ->
                            update(change.position)
                            change.consume()
                        },
                    )
                },
        ) {
            val radius = size.minDimension / 2f
            brushes.forEachIndexed { index, brush ->
                drawArc(
                    brush = brush,
                    startAngle = index * 2f - 90f,
                    sweepAngle = 2.15f,
                    useCenter = true,
                )
            }
            drawCircle(
                color = Color.Black.copy(alpha = 0.12f),
                radius = radius - 1.dp.toPx(),
                style = Stroke(width = 2.dp.toPx()),
            )
            val markerAngle = (hue - 90f) * PI.toFloat() / 180f
            val marker = Offset(
                x = size.width / 2f + cos(markerAngle) * (radius - 8.dp.toPx()) * saturation,
                y = size.height / 2f + sin(markerAngle) * (radius - 8.dp.toPx()) * saturation,
            )
            drawCircle(Color.White, radius = 15.dp.toPx(), center = marker)
            drawCircle(selectedColor, radius = 10.dp.toPx(), center = marker)
            drawCircle(Color.Black.copy(alpha = 0.18f), radius = 15.dp.toPx(), center = marker, style = Stroke(1.dp.toPx()))
        }
    }
}

@Composable
private fun AccentSlider(
    label: String,
    value: Float,
    valueLabel: String,
    preview: Color,
    range: ClosedFloatingPointRange<Float> = 0f..1f,
    onValueChange: (Float) -> Unit,
) {
    Column {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Medium)
            Text(valueLabel, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        LiquidSlider(
            value = value,
            onValueChange = onValueChange,
            valueRange = range,
            colors = SliderDefaults.colors(thumbColor = preview, activeTrackColor = preview),
        )
    }
}

@Composable
private fun SavedAccentPresetRow(
    preset: SavedAccentPreset,
    onApply: () -> Unit,
    onDelete: () -> Unit,
) {
    SkinCard(
        shape = SkinCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().clickable(onClick = onApply).padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(40.dp).clip(SkinCornerShape(13.dp)).background(parseAccentColor(preset.hex)))
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(preset.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(preset.hex, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, fontFamily = FontFamily.Monospace)
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete ${preset.name}", tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

private fun normalizeAccentHex(hex: String): String = if (hex.startsWith("#")) hex else "#$hex"

private fun parseAccentColor(hex: String): Color = runCatching {
    Color(android.graphics.Color.parseColor(normalizeAccentHex(hex)))
}.getOrElse { Color(0xFF006B58) }

private fun Color.toAccentHex(): String =
    String.format(Locale.ROOT, "#%06X", toArgb() and 0x00FFFFFF)

private fun contrastingText(color: Color): Color =
    if (androidx.core.graphics.ColorUtils.calculateLuminance(color.toArgb()) > 0.48) Color.Black else Color.White

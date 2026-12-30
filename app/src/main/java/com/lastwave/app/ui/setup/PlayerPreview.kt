package com.lastwave.app.ui.setup

import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BrightnessAuto
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lastwave.app.R
import com.lastwave.app.data.local.AccentMode
import com.lastwave.app.data.local.NowPlayingDesign
import com.lastwave.app.data.local.ThemeMode
import com.lastwave.app.playback.MusicPlayerState
import com.lastwave.app.ui.common.ExpressiveMotion
import com.lastwave.app.ui.player.LocalPlayerForeground
import com.lastwave.app.ui.player.TransportRow
import com.lastwave.app.ui.settings.SettingsViewModel
import com.lastwave.app.ui.theme.*
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

private const val Tau = (2 * PI).toFloat()

/** A choice with a picture on the left and two lines of text. */
@Composable
private fun OptionCard(
    title: String,
    detail: String,
    picked: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
    art: @Composable () -> Unit,
) {
    Row(
        modifier.burst(picked).tap(role = Role.RadioButton, onClick = onClick).semantics { selected = picked }
            .glass(selected = picked).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        art()
        Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
            Text(title, fontFamily = DisplayFont, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp)
            Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        CheckBadge(picked, Modifier, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.onPrimary)
    }
}

/** Denser, livelier bars for a richer stream. */
@Composable
private fun Waveform(bars: Int, lively: Boolean) {
    val color = MaterialTheme.colorScheme.primary
    val phase = rememberPhase(2200)
    Canvas(Modifier.size(56.dp)) {
        val pitch = size.width / bars
        repeat(bars) { i ->
            val swing = if (lively) phase.value else 0f
            val height = size.height * (.2f + .7f * abs(sin(i * 1.3f + swing)))
            drawRoundRect(
                color, Offset(i * pitch + pitch * .18f, (size.height - height) / 2f),
                Size(pitch * .64f, height), CornerRadius(pitch),
            )
        }
    }
}

@Composable
internal fun SoundPage(vm: SettingsViewModel) {
    val misc by vm.misc.collectAsStateWithLifecycle()
    ScrollPage {
        PageHeader(stringResource(R.string.setup_sound), stringResource(R.string.setup_sound_hint))
        @Composable
        fun option(order: Int, title: Int, detail: Int, bars: Int, wifi: Int, cellular: Int) {
            val picked = misc.wifiStreamingQuality == wifi
            OptionCard(
                stringResource(title), stringResource(detail), picked,
                Modifier.fillMaxWidth().padding(bottom = 12.dp).reveal(order),
                {
                    vm.setWifiStreamingQuality(wifi)
                    vm.setCellularStreamingQuality(cellular)
                },
            ) { Waveform(bars, picked) }
        }
        option(2, R.string.setup_sound_saver, R.string.setup_sound_saver_detail, 4, 5, 4)
        option(3, R.string.setup_sound_balanced, R.string.setup_sound_balanced_detail, 7, 6, 5)
        option(4, R.string.setup_sound_studio, R.string.setup_sound_studio_detail, 11, 27, 5)
    }
}

private val Accents = listOf(0xFF006B58, 0xFF3D5AFE, 0xFF8E24AA, 0xFFE91E63, 0xFFD32F2F, 0xFFE65100).map { Color(it) }

@Composable
private fun Swatch(color: Color, label: String, picked: Boolean, onClick: () -> Unit, content: @Composable () -> Unit = {}) {
    Box(
        Modifier.size(52.dp).burst(picked).tap(role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = label; selected = picked }
            .border(2.dp, if (picked) MaterialTheme.colorScheme.onSurface else Color.Transparent, CircleShape)
            .padding(5.dp).clip(CircleShape).background(color),
        contentAlignment = Alignment.Center,
    ) { content() }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AppearancePage(vm: SettingsViewModel) {
    val theme by vm.theme.collectAsStateWithLifecycle()
    val colors = MaterialTheme.colorScheme
    val accent = remember(theme.accentColorHex) {
        runCatching { Color(android.graphics.Color.parseColor(theme.accentColorHex)) }.getOrNull()
    }
    val manual = !theme.isLastWaveTheme && theme.mode == AccentMode.MANUAL
    ScrollPage {
        PageHeader(stringResource(R.string.setup_appearance), stringResource(R.string.setup_appearance_hint))
        Label(R.string.setup_theme)
        Row(Modifier.fillMaxWidth().reveal(2), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                Triple(ThemeMode.SYSTEM, Icons.Rounded.BrightnessAuto, R.string.setup_theme_system),
                Triple(ThemeMode.LIGHT, Icons.Rounded.LightMode, R.string.setup_theme_light),
                Triple(ThemeMode.DARK, Icons.Rounded.DarkMode, R.string.setup_theme_dark),
            ).forEach { (mode, icon, label) ->
                val picked = theme.themeMode == mode
                Column(
                    Modifier.weight(1f).tap(role = Role.RadioButton) { vm.setThemeMode(mode) }
                        .semantics { selected = picked }.glass(selected = picked).padding(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(icon, null)
                    Spacer(Modifier.height(4.dp))
                    Text(stringResource(label), style = MaterialTheme.typography.labelLarge)
                }
            }
        }
        Label(R.string.setup_colour)
        FlowRow(
            Modifier.fillMaxWidth().reveal(3),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            // The signature lime on deep teal, taken from the app icon.
            Swatch(Color(0xFF012226), stringResource(R.string.app_name), theme.isLastWaveTheme, { vm.setLastWaveTheme(true) }) {
                WaveBars(Color(0xFFC9FB00))
            }
            if (Build.VERSION.SDK_INT >= 31) {
                val picked = !theme.isLastWaveTheme && theme.mode == AccentMode.DYNAMIC
                Swatch(colors.primaryContainer, stringResource(R.string.setup_accent_wallpaper), picked, {
                    vm.setLastWaveTheme(false)
                    vm.setAccentMode(AccentMode.DYNAMIC)
                }) { Icon(Icons.Rounded.Wallpaper, null, Modifier.size(20.dp), tint = colors.onPrimaryContainer) }
            }
            Accents.forEachIndexed { i, color ->
                val picked = manual && accent == color
                Swatch(color, stringResource(R.string.setup_accent, i + 1), picked, { vm.setManualAccent(color) }) {
                    if (picked) Icon(Icons.Rounded.Check, null, Modifier.size(20.dp), tint = Color.White)
                }
            }
        }
        Label(R.string.setup_finish)
        Row(Modifier.fillMaxWidth().reveal(4).height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            FinishCard(false, theme.liquidGlass, R.string.setup_material, R.string.setup_material_detail) { vm.setLiquidGlass(false) }
            FinishCard(true, theme.liquidGlass, R.string.settings_liquid_glass, R.string.setup_glass_detail) { vm.setLiquidGlass(true) }
        }
        if (theme.liquidGlass && !isLiquidGlassBackdropSupported()) Text(
            stringResource(R.string.setup_tint),
            Modifier.padding(top = 8.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant,
        )
    }
}

@Composable
private fun Label(text: Int) {
    Text(
        stringResource(text),
        Modifier.padding(top = 16.dp, bottom = 8.dp),
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
    )
}

@Composable
private fun WaveBars(color: Color) {
    Canvas(Modifier.size(20.dp)) {
        listOf(.55f, 1f, .8f, .6f).forEachIndexed { i, share ->
            val x = size.width * (i + .5f) / 4f
            val half = size.height * share / 2f
            drawLine(color, Offset(x, center.y - half), Offset(x, center.y + half), 3.dp.toPx(), StrokeCap.Round)
        }
    }
}

/** A tiny picture of the two finishes: a solid bar, or one the colours show through. */
@Composable
private fun RowScope.FinishCard(glass: Boolean, current: Boolean, title: Int, detail: Int, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val picked = glass == current
    Column(
        Modifier.weight(1f).fillMaxHeight().burst(picked).tap(role = Role.RadioButton, onClick = onClick)
            .semantics { selected = picked }.glass(selected = picked).padding(12.dp),
    ) {
        Box(Modifier.fillMaxWidth().height(72.dp).clip(RoundedCornerShape(16.dp))) {
            Canvas(Modifier.matchParentSize()) {
                drawCircle(colors.primary, size.height * .5f, Offset(size.width * .25f, size.height * .55f))
                drawCircle(colors.tertiary, size.height * .4f, Offset(size.width * .7f, size.height * .65f))
            }
            Box(
                Modifier.align(Alignment.BottomCenter).padding(8.dp).fillMaxWidth().height(24.dp).clip(CircleShape)
                    .background(colors.surfaceContainerHighest.copy(alpha = if (glass) .45f else 1f))
                    .border(1.dp, if (glass) Color.White.copy(alpha = .6f) else Color.Transparent, CircleShape),
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(stringResource(title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text(stringResource(detail), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
    }
}

@Composable
internal fun PlayerPage(vm: SettingsViewModel) {
    val theme by vm.theme.collectAsStateWithLifecycle()
    val misc by vm.misc.collectAsStateWithLifecycle()
    val design = misc.nowPlayingDesign.resolved(false)
    val colors = MaterialTheme.colorScheme
    val motion = setupMotion()
    var playing by remember { mutableStateOf(false) }
    var track by remember { mutableIntStateOf(0) }
    val state = remember(playing) { MusicPlayerState(isPlaying = playing) }
    val backdrop = if (theme.liquidGlass && isLiquidGlassBackdropSupported()) rememberBackdrop(colors.surfaceContainer) else null
    val phase = rememberPhase(12_000)
    ScrollPage {
        PageHeader(stringResource(R.string.setup_player), stringResource(R.string.setup_preview))
        Box(Modifier.fillMaxWidth().reveal(2).clip(RoundedCornerShape(32.dp))) {
            Box(
                Modifier.matchParentSize().liquidGlassSource(backdrop).background(
                    Brush.linearGradient(listOf(colors.primaryContainer, colors.surfaceContainer, colors.tertiaryContainer)),
                ),
            )
            Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                WaveLogo(Modifier.size(112.dp), energy = if (playing) 2.2f else .2f, beat = track)
                Spacer(Modifier.height(16.dp))
                Text(
                    stringResource(R.string.setup_preview_title),
                    fontFamily = DisplayFont, fontWeight = FontWeight.ExtraBold, fontSize = 24.sp,
                )
                Text(stringResource(R.string.app_name), color = colors.onSurfaceVariant)
                Canvas(Modifier.fillMaxWidth().padding(vertical = 16.dp).height(6.dp)) {
                    val done = if (playing) phase.value / Tau else .35f
                    drawLine(colors.onSurface.copy(alpha = .18f), Offset(0f, center.y), Offset(size.width, center.y), size.height, StrokeCap.Round)
                    drawLine(colors.primary, Offset(0f, center.y), Offset(size.width * done, center.y), size.height, StrokeCap.Round)
                }
                CompositionLocalProvider(
                    LocalLiquidGlassBackdrop provides backdrop,
                    LocalPlayerForeground provides colors.onSurface,
                ) {
                    val row: @Composable (NowPlayingDesign) -> Unit = { style ->
                        TransportRow(state, style, { track-- }, { playing = !playing }, { track++ })
                    }
                    if (motion) {
                        AnimatedContent(design, transitionSpec = {
                            (scaleIn(ExpressiveMotion.spatialDefault(), initialScale = .7f) +
                                fadeIn(ExpressiveMotion.effectsDefault())) togetherWith fadeOut(ExpressiveMotion.effectsFast())
                        }, label = "player design") { row(it) }
                    } else row(design)
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        Row(
            Modifier.fillMaxWidth().reveal(3).horizontalScroll(rememberScrollState()).height(IntrinsicSize.Max),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            NowPlayingDesign.entries.filter { it.visibleIn(false) }.forEach { style ->
                val picked = style == design
                Box(
                    Modifier.width(120.dp).fillMaxHeight().heightIn(min = 56.dp).burst(picked)
                        .tap(role = Role.RadioButton) { vm.setNowPlayingDesign(style) }
                        .semantics { selected = picked }.glass(selected = picked, corner = 20).padding(12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        style.title,
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        Text(
            design.subtitle,
            Modifier.fillMaxWidth().padding(top = 12.dp),
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant,
        )
    }
}

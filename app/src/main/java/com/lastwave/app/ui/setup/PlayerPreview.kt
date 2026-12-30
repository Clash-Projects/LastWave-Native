package com.lastwave.app.ui.setup

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource
import com.lastwave.app.R
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lastwave.app.data.local.NowPlayingDesign
import com.lastwave.app.playback.MusicPlayerState
import com.lastwave.app.ui.common.ExpressiveMotion
import com.lastwave.app.ui.player.LocalPlayerForeground
import com.lastwave.app.ui.player.TransportRow
import com.lastwave.app.ui.settings.SettingsViewModel
import com.lastwave.app.ui.theme.*
import kotlin.math.*

@Composable
internal fun WaveArtwork(phase: Int, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val motion = setupMotion()
    val reveal = remember { Animatable(if (motion) 0f else 1f) }
    LaunchedEffect(motion) {
        if (motion) reveal.animateTo(1f, ExpressiveMotion.spatialSlow()) else reveal.snapTo(1f)
    }
    val shift = animateFloatAsState(phase.toFloat(), ExpressiveMotion.spatialDefault(), label = "wave")
    val ink = remember(colors) { Brush.horizontalGradient(listOf(colors.primary, colors.tertiary, colors.secondary)) }
    Canvas(modifier) {
        val turn = if (motion) shift.value else phase.toFloat()
        val pitch = size.width / 68
        repeat(68) { i ->
            val t = (i + .5f) / 68
            val envelope = sin(t * PI).toFloat()
            val x = t * size.width
            val y = center.y + size.height * .19f * sin(7f * t + turn) * envelope
            val h = size.height * (.025f + envelope * (.16f + .11f * cos(17f * t + turn) +
                .04f * sin(46f * t - turn))) * (reveal.value * 1.45f - .45f * t).coerceIn(0f, 1f)
            drawLine(ink, Offset(x, y - h), Offset(x, y + h), pitch * .63f, StrokeCap.Round)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PlayerPreview(vm: SettingsViewModel, playerPage: Boolean) {
    val theme by vm.theme.collectAsStateWithLifecycle()
    val misc by vm.misc.collectAsStateWithLifecycle()
    val design = misc.nowPlayingDesign.resolved(false)
    val glass = theme.liquidGlass
    val colors = MaterialTheme.colorScheme
    val motion = setupMotion()
    var playing by remember { mutableStateOf(false) }
    var track by remember { mutableIntStateOf(0) }
    val state = remember(playing) { MusicPlayerState(isPlaying = playing) }
    val backdrop = if (isLiquidGlassBackdropSupported()) rememberBackdrop(colors.surfaceContainer) else null
    Note(stringResource(R.string.setup_preview))
    Box(
        Modifier.fillMaxWidth().height(200.dp).clip(RoundedCornerShape(32.dp)),
        contentAlignment = Alignment.Center,
    ) {
        WaveArtwork(track * 3 + design.ordinal + (if (playing) 2 else 0) + (if (glass) 1 else 0),
            Modifier.matchParentSize().liquidGlassSource(backdrop).background(colors.surfaceContainer))
        CompositionLocalProvider(
            LocalLiquidGlassBackdrop provides backdrop,
            LocalPlayerForeground provides colors.onSurface,
        ) {
            val row: @Composable (NowPlayingDesign) -> Unit = { style ->
                TransportRow(state, style, { track-- }, { playing = !playing }, { track++ })
            }
            if (motion) {
                AnimatedContent(design, transitionSpec = {
                    (scaleIn(ExpressiveMotion.spatialDefault(), initialScale = .84f) +
                        fadeIn(ExpressiveMotion.effectsDefault())) togetherWith fadeOut(ExpressiveMotion.effectsFast())
                }, label = "player design") { row(it) }
            } else row(design)
        }
    }
    Spacer(Modifier.height(24.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (playerPage) {
            NowPlayingDesign.entries.filter { it.visibleIn(false) }.forEach { style ->
                FilterChip(style == design, { vm.setNowPlayingDesign(style) }, { Text(style.title) },
                    modifier = Modifier.heightIn(min = 48.dp))
            }
        } else {
            FilterChip(!glass, { vm.setLiquidGlass(false) }, { Text(stringResource(R.string.setup_material)) }, modifier = Modifier.heightIn(min = 48.dp))
            FilterChip(glass, { vm.setLiquidGlass(true) }, { Text(stringResource(R.string.settings_liquid_glass)) }, modifier = Modifier.heightIn(min = 48.dp))
        }
    }
    if (playerPage) Note(design.subtitle)
    else if (glass && backdrop == null) Note(stringResource(R.string.setup_tint))
}

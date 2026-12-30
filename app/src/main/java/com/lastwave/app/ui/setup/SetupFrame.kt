package com.lastwave.app.ui.setup

import androidx.compose.animation.*
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.lastwave.app.R
import com.lastwave.app.data.local.SetupStep
import com.lastwave.app.ui.common.ExpressiveMotion
import com.lastwave.app.ui.player.rememberPlayerReduceMotion
import com.lastwave.app.ui.theme.LocalRenderingPolicy
import kotlin.math.*

private val SetupStep.title get() = when (this) {
    SetupStep.WELCOME -> R.string.setup_welcome
    SetupStep.ACCOUNT -> R.string.setup_account
    SetupStep.SERVICES -> R.string.setup_services
    SetupStep.TASTE -> R.string.setup_taste
    SetupStep.ARTISTS -> R.string.setup_artists
    SetupStep.APPEARANCE -> R.string.setup_appearance
    SetupStep.PLAYER -> R.string.setup_player
    SetupStep.ACCESS -> R.string.setup_access
}

@Composable
internal fun setupMotion() = LocalRenderingPolicy.current.decorativeMotion && !rememberPlayerReduceMotion()

@Composable
internal fun SetupFrame(
    step: SetupStep,
    index: Int,
    count: Int,
    back: () -> Unit,
    forward: () -> Unit,
    busy: Boolean,
    connected: Boolean,
    content: @Composable (SetupStep) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val motion = setupMotion()
    val direction = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1 else 1
    val progress = animateFloatAsState((index + 1f) / count, ExpressiveMotion.effectsDefault(), label = "progress")
    Surface(Modifier.fillMaxSize(), color = colors.background) {
        Box(Modifier.safeDrawingPadding().imePadding(), contentAlignment = Alignment.Center) {
            Column(Modifier.widthIn(max = 600.dp).fillMaxSize().padding(horizontal = 24.dp)) {
                Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(painterResource(R.drawable.ic_header_logo), stringResource(R.string.app_name), Modifier.size(32.dp), tint = colors.primary)
                    Canvas(Modifier.weight(1f).padding(horizontal = 20.dp).height(24.dp)) {
                        val p = if (motion) progress.value else (index + 1f) / count
                        val n = (size.width / 5.dp.toPx()).roundToInt().coerceAtLeast(1)
                        repeat(n) { i ->
                            val t = (i + .5f) / n
                            val x = size.width * if (layoutDirection == LayoutDirection.Rtl) 1f - t else t
                            val h = size.height * (.08f + .38f * exp(-100f * (p - t).pow(2)) * abs(sin(i * .71f)))
                            drawLine(if (t <= p) colors.primary else colors.surfaceVariant,
                                Offset(x, center.y - h), Offset(x, center.y + h), 2.dp.toPx(), StrokeCap.Round)
                        }
                    }
                    Text("${index + 1} / $count", style = type.labelLarge, color = colors.onSurfaceVariant)
                }
                AnimatedContent(
                    targetState = step,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    transitionSpec = {
                        if (!motion) EnterTransition.None togetherWith ExitTransition.None
                        else {
                            val sign = if (targetState > initialState) direction else -direction
                            (slideInHorizontally(ExpressiveMotion.spatialDefault()) { sign * it / 5 } +
                                fadeIn(ExpressiveMotion.effectsDefault())) togetherWith
                                (slideOutHorizontally(ExpressiveMotion.spatialFast()) { -sign * it / 6 } +
                                    fadeOut(ExpressiveMotion.effectsFast()))
                        }
                    },
                    label = "setup page",
                ) { page ->
                    Column(
                        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 24.dp),
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Text(stringResource(page.title), style = type.displaySmall.copy(fontWeight = FontWeight.Black))
                        Spacer(Modifier.height(20.dp))
                        content(page)
                    }
                }
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    AnimatedVisibility(index > 0, enter = if (motion) expandHorizontally() else EnterTransition.None,
                        exit = if (motion) shrinkHorizontally() else ExitTransition.None) {
                        val source = remember { MutableInteractionSource() }
                        FilledTonalIconButton(back, press(source, motion).size(56.dp), enabled = !busy, interactionSource = source) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.pd_back_cd))
                        }
                    }
                    val source = remember { MutableInteractionSource() }
                    Button(forward, Modifier.weight(1f).then(press(source, motion)).heightIn(min = 56.dp),
                        enabled = !busy, interactionSource = source) {
                        val action = when {
                            step == SetupStep.ACCOUNT && !connected -> stringResource(R.string.setup_sign_in)
                            step == SetupStep.ACCESS -> stringResource(R.string.setup_open)
                            else -> stringResource(R.string.ytlogin_continue)
                        }
                        Text(action, Modifier.weight(1f, fill = false), style = type.titleMedium, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.width(8.dp))
                        Icon(Icons.AutoMirrored.Rounded.ArrowForward, null)
                    }
                }
            }
        }
    }
}

@Composable
private fun press(source: MutableInteractionSource, motion: Boolean): Modifier {
    val down by source.collectIsPressedAsState()
    val scale = animateFloatAsState(if (motion && down) .94f else 1f, ExpressiveMotion.spatialFast(), label = "press")
    return Modifier.graphicsLayer { scaleX = scale.value; scaleY = scale.value }
}

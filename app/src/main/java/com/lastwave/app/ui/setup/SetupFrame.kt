package com.lastwave.app.ui.setup

import androidx.compose.animation.*
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.lastwave.app.R
import com.lastwave.app.data.local.SetupStep
import com.lastwave.app.ui.common.ExpressiveMotion

/** The fixed stage: aurora, living logo and progress on top, Back and Continue under the thumb. */
@Composable
internal fun SetupFrame(
    step: SetupStep,
    index: Int,
    count: Int,
    action: String,
    beat: Int,
    busy: Boolean,
    back: () -> Unit,
    forward: () -> Unit,
    content: @Composable (SetupStep) -> Unit,
) {
    val motion = setupMotion()
    val direction = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1 else 1
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Aurora(index)
        Box(Modifier.safeDrawingPadding().imePadding(), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 640.dp).fillMaxSize()) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 24.dp).heightIn(min = 56.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    WaveLogo(Modifier.size(36.dp), beat = beat)
                    Progress(index, count, Modifier.weight(1f))
                }
                AnimatedContent(
                    targetState = step,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    transitionSpec = {
                        if (!motion) EnterTransition.None togetherWith ExitTransition.None
                        else {
                            val sign = if (targetState > initialState) direction else -direction
                            (slideInHorizontally(ExpressiveMotion.spatialDefault()) { sign * it / 3 } +
                                scaleIn(ExpressiveMotion.spatialDefault(), initialScale = .92f) +
                                fadeIn(ExpressiveMotion.effectsDefault())) togetherWith
                                (slideOutHorizontally(ExpressiveMotion.spatialDefault()) { -sign * it / 3 } +
                                    scaleOut(targetScale = .92f) + fadeOut(ExpressiveMotion.effectsFast()))
                        }
                    },
                    label = "setup page",
                ) { page -> content(page) }
                Footer(index > 0, action, busy, motion, back, forward)
            }
        }
    }
}

/** One segment per step; the current one stretches. */
@Composable
private fun Progress(index: Int, count: Int, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        repeat(count) { i ->
            val weight by animateFloatAsState(if (i == index) 3f else 1f, ExpressiveMotion.spatialDefault(), label = "segment")
            Box(
                Modifier.weight(weight.coerceAtLeast(.1f)).height(6.dp).clip(CircleShape)
                    .background(if (i <= index) colors.primary else colors.onSurface.copy(alpha = .14f)),
            )
        }
    }
}

@Composable
private fun Footer(canGoBack: Boolean, action: String, busy: Boolean, motion: Boolean, back: () -> Unit, forward: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        AnimatedVisibility(
            canGoBack,
            enter = if (motion) expandHorizontally() + fadeIn() else EnterTransition.None,
            exit = if (motion) shrinkHorizontally() + fadeOut() else ExitTransition.None,
        ) {
            Box(
                Modifier.padding(end = 12.dp).size(56.dp).tap(!busy, onClick = back).glass(corner = 28),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.pd_back_cd))
            }
        }
        Box(
            Modifier.weight(1f).heightIn(min = 56.dp).tap(!busy, onClick = forward).clip(CircleShape)
                .background(Brush.horizontalGradient(listOf(colors.primary, colors.tertiary))),
            contentAlignment = Alignment.Center,
        ) {
            if (busy) CircularProgressIndicator(Modifier.size(24.dp), color = colors.onPrimary)
            else AnimatedContent(
                action,
                transitionSpec = {
                    if (!motion) EnterTransition.None togetherWith ExitTransition.None
                    else (slideInVertically { it } + fadeIn()) togetherWith (slideOutVertically { -it } + fadeOut())
                },
                label = "action",
            ) { label ->
                Row(Modifier.padding(horizontal = 24.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        label,
                        Modifier.weight(1f, fill = false),
                        color = colors.onPrimary,
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.width(8.dp))
                    Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, tint = colors.onPrimary)
                }
            }
        }
    }
}

package com.lastwave.app.ui.common

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.toSize
import com.lastwave.app.R
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

@Stable
private class LaunchBrandState(val visible: MutableState<Boolean>) {
    var targetBounds by mutableStateOf<Rect?>(null)
}

private val LocalLaunchBrand = staticCompositionLocalOf<LaunchBrandState?> { null }

@Composable
internal fun launchBrandVisible(): Boolean = LocalLaunchBrand.current?.visible?.value == true

@Composable
private fun LastWaveLogo(modifier: Modifier = Modifier) {
    Icon(
        painter = painterResource(R.drawable.ic_launcher_logo),
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurface,
        modifier = modifier,
    )
}

@Composable
internal fun LastWaveBrand() {
    val launch = LocalLaunchBrand.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.semantics(mergeDescendants = true) { heading() },
    ) {
        LastWaveLogo(
            Modifier.size(36.dp)
                .onGloballyPositioned {
                    launch?.targetBounds = Rect(it.positionInWindow(), it.size.toSize())
                }
                .graphicsLayer { alpha = if (launch?.visible?.value == true) 0f else 1f },
        )
        Text(
            text = stringResource(R.string.app_name),
            style = MaterialTheme.typography.headlineLarge.copy(
                fontSize = 28.sp,
                lineHeight = 36.sp,
                letterSpacing = (-0.5).sp,
            ),
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
    }
}

@Composable
internal fun LaunchBrandHost(
    isLoading: Boolean,
    hasHeader: Boolean,
    content: @Composable () -> Unit,
) {
    val visible = rememberSaveable { mutableStateOf(true) }
    val launch = remember { LaunchBrandState(visible) }
    val progress = remember { Animatable(0f) }
    val background = MaterialTheme.colorScheme.background
    val loading by rememberUpdatedState(isLoading)
    val home by rememberUpdatedState(hasHeader)
    var landOnHeader by remember { mutableStateOf(false) }
    var sourceBounds by remember { mutableStateOf<Rect?>(null) }

    LaunchedEffect(Unit) {
        if (!visible.value) return@LaunchedEffect
        withFrameNanos { }
        delay(750)
        // Login and deep links may have no Home header to land on.
        snapshotFlow { !loading && (!home || launch.targetBounds != null) }.first { it }
        // Keep the flight continuous if a new intent opens another screen mid-animation.
        landOnHeader = home
        progress.animateTo(1f, tween(durationMillis = 650, easing = FastOutSlowInEasing))
        // The overlay and header switch in one snapshot, at identical bounds.
        visible.value = false
    }

    CompositionLocalProvider(LocalLaunchBrand provides launch) {
        Box(Modifier.fillMaxSize()) {
            content()
            if (visible.value) {
                Box(
                    Modifier.fillMaxSize()
                        .drawBehind { drawRect(background, alpha = 1f - progress.value) }
                        .pointerInput(Unit) {
                            awaitPointerEventScope {
                                while (true) awaitPointerEvent().changes.forEach { it.consume() }
                            }
                        },
                ) {
                    // Measure an untransformed wrapper so motion never feeds back into its origin.
                    Box(
                        Modifier.align(Alignment.Center).size(96.dp).onGloballyPositioned {
                            sourceBounds = Rect(it.positionInWindow(), it.size.toSize())
                        },
                    ) {
                        LastWaveLogo(
                            Modifier.fillMaxSize().graphicsLayer {
                                val fraction = progress.value
                                val source = sourceBounds
                                val target = launch.targetBounds
                                if (landOnHeader && source != null && target != null) {
                                    translationX = (target.center.x - source.center.x) * fraction
                                    translationY = (target.center.y - source.center.y) * fraction
                                    scaleX = 1f + (target.width / size.width - 1f) * fraction
                                    scaleY = 1f + (target.height / size.height - 1f) * fraction
                                } else {
                                    alpha = 1f - fraction
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}

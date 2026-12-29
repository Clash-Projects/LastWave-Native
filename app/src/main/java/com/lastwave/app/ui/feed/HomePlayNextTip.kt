package com.lastwave.app.ui.feed

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.lastwave.app.R
import com.lastwave.app.ui.common.LocalBackPreview
import com.lastwave.app.ui.player.LocalPlayerOpen
import kotlinx.coroutines.delay

// Supplied only around the live Home feed. Collection cards never get an anchor.
internal val LocalSongTipAnchor = compositionLocalOf<(@Composable () -> Modifier)?> { null }

@Composable
internal fun HomePlayNextTip(viewModel: FeedViewModel, enabled: Boolean, content: @Composable () -> Unit) {
    var attempted by rememberSaveable { mutableStateOf(false) }
    var target by remember { mutableStateOf<Rect?>(null) }
    var visible by remember { mutableStateOf(false) }
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val active = enabled && !LocalPlayerOpen.current && !LocalBackPreview.current && lifecycle == Lifecycle.State.RESUMED
    val view = LocalView.current
    val margin = with(LocalDensity.current) { 16.dp.roundToPx() }
    val anchor: @Composable () -> Modifier = {
        var bounds by remember { mutableStateOf<Rect?>(null) }
        val rect = bounds
        if (rect != null && rect.width >= margin * 3 && rect.height >= margin * 2 &&
            rect.top > margin * 10 && rect.bottom < view.height - margin * 7) {
            LaunchedEffect(rect) {
                delay(450)
                if (!attempted && target == null) target = rect
            }
        }
        Modifier.onGloballyPositioned { bounds = it.boundsInWindow() }
    }
    val candidate: (@Composable () -> Modifier)? = if (active && !attempted) anchor else null
    CompositionLocalProvider(LocalSongTipAnchor provides candidate, content = content)
    LaunchedEffect(active, target) {
        val rect = target
        if (!active || rect == null) {
            target = null
            visible = false
            return@LaunchedEffect
        }
        if (attempted) return@LaunchedEffect
        attempted = true
        visible = try { viewModel.claimPlayNextTip() } catch (_: java.io.IOException) { false }
        delay(8500)
        visible = false
    }
    val rect = target ?: return
    if (!active || !visible) return
    val provider = remember(rect, margin) {
        object : PopupPositionProvider {
            override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection,
                popupContentSize: IntSize): IntOffset {
                val left = (rect.center.x.toInt() - popupContentSize.width / 2)
                    .coerceIn(margin, (windowSize.width - margin - popupContentSize.width).coerceAtLeast(margin))
                return IntOffset(left, (rect.top.toInt() - popupContentSize.height).coerceAtLeast(margin))
            }
        }
    }
    Popup(popupPositionProvider = provider, onDismissRequest = { visible = false }) {
        val color = MaterialTheme.colorScheme.inverseSurface
        val ink = MaterialTheme.colorScheme.inverseOnSurface
        Column(Modifier.widthIn(max = 328.dp).padding(horizontal = 8.dp)) {
            Surface(shape = RoundedCornerShape(18.dp), color = color, contentColor = ink) {
                Row(Modifier.padding(start = 16.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.play_next_tip), style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f))
                    TextButton(onClick = {
                        visible = false
                        viewModel.dismissPlayNextTip()
                    }) { Text(stringResource(R.string.play_next_tip_dismiss), color = ink) }
                }
            }
            Canvas(Modifier.fillMaxWidth().height(9.dp)) {
                val width = size.width + margin
                val x = rect.center.x - (rect.center.x - width / 2)
                    .coerceIn(margin.toFloat(), (view.width - margin - width).coerceAtLeast(margin.toFloat())) - margin / 2
                drawPath(Path().apply {
                    moveTo(x - size.height, 0f)
                    lineTo(x, size.height)
                    lineTo(x + size.height, 0f)
                    close()
                }, color)
            }
        }
    }
}

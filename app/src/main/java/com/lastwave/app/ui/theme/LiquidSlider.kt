package com.lastwave.app.ui.theme

import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.delay
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderColors
import androidx.compose.material3.SliderDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.lastwave.app.ui.player.rememberPlayerReduceMotion
import kotlin.math.abs
import kotlin.math.roundToInt


internal fun useCapsuleSlider(ios: Boolean, playerTrack: Boolean) = ios || playerTrack

/** The material input layer and the visible thumb share exactly the same end stops. */
internal fun sliderTravel(width: Float, thumb: Float, fraction: Float): Float =
    (width - thumb).coerceAtLeast(0f) * fraction.coerceIn(0f, 1f)

private fun DrawScope.drawRail(width: Float, fraction: Float, active: Color, inactive: Color, ios: Boolean, origin: Float = 0f) {
    val height = (if (ios) 6.dp else 5.dp).toPx()
    val top = center.y - height / 2f
    val radius = CornerRadius(height / 2f)
    val thumb = (if (ios) 40.dp else 36.dp).toPx().coerceAtMost(width)
    val played = sliderTravel(width, thumb, fraction) + thumb / 2f
    val rtl = layoutDirection == LayoutDirection.Rtl
    drawRoundRect(inactive, Offset(origin, top), Size(width, height), radius)
    drawRoundRect(active, Offset(origin + if (rtl) width - played else 0f, top), Size(played, height), radius)
}

/** Keep Material's drag, discrete steps, keyboard, RTL and accessibility actions.
 * Only the visual layer follows the high-frequency playback clock.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LiquidSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    onValueChangeFinished: (() -> Unit)? = null,
    colors: SliderColors = SliderDefaults.colors(),
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
    progress: (() -> Float)? = null,
    externalTrack: Boolean = false,
) {
    if (externalTrack) {
        // Wavy and skin-provided tracks keep their original invisible input layer.
        Slider(
            value = value, onValueChange = onValueChange, modifier = modifier,
            enabled = enabled, valueRange = valueRange, steps = steps,
            onValueChangeFinished = onValueChangeFinished, interactionSource = interactionSource,
            colors = SliderDefaults.colors(
                thumbColor = Color.Transparent, activeTrackColor = Color.Transparent,
                inactiveTrackColor = Color.Transparent, activeTickColor = Color.Transparent,
                inactiveTickColor = Color.Transparent, disabledThumbColor = Color.Transparent,
                disabledActiveTrackColor = Color.Transparent, disabledInactiveTrackColor = Color.Transparent,
                disabledActiveTickColor = Color.Transparent, disabledInactiveTickColor = Color.Transparent,
            ),
        )
        return
    }
    val ios = LocalIosTheme.current
    // The theme owns the control shape. Explicit player tracks are handled above.
    if (!useCapsuleSlider(ios, playerTrack = progress != null)) {
        Slider(
            value = value, onValueChange = onValueChange, modifier = modifier,
            enabled = enabled, valueRange = valueRange, steps = steps,
            onValueChangeFinished = onValueChangeFinished, interactionSource = interactionSource,
            colors = colors,
        )
        return
    }
    val lensWidth = if (ios) 40.dp else 36.dp
    val lensHeight = if (ios) 24.dp else 20.dp
    val fraction = progress ?: {
        ((value - valueRange.start) / (valueRange.endInclusive - valueRange.start).coerceAtLeast(0.000001f))
            .coerceIn(0f, 1f)
    }
    val motion = enabled && LocalRenderingPolicy.current.decorativeMotion && !rememberPlayerReduceMotion()
    var contact by remember(motion, interactionSource) { mutableStateOf(false) }
    var speed by remember(motion, interactionSource) { mutableFloatStateOf(0f) }
    val strength = rememberLensContact(motion, contact)
    // A stationary hold relaxes back to a symmetrical lens even when
    // Android stops dispatching motion events before the finger lifts.
    if (ios && motion && contact) LaunchedEffect(speed) {
        delay(72)
        speed = 0f
    }
    val stretch = animateFloatAsState(speed, if (ios) spring(0.69f, 550f) else spring(0.85f, 700f), label = "sliderLensStretch")
    val focused by interactionSource.collectIsFocusedAsState()
    var width by remember { mutableIntStateOf(0) }
    // Observe at the initial pass without consuming anything. A held thumb opens
    // before touch slop and a cancelled drag never commits an additional value.
    val observe = if (!motion) Modifier else Modifier.pointerInput(interactionSource, ios) {
        awaitEachGesture {
            var last = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            contact = true
            try {
                while (true) {
                    val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == last.id } ?: break
                    if (!change.pressed) break
                    val dt = (change.uptimeMillis - last.uptimeMillis).coerceAtLeast(1)
                    val dx = change.position.x - last.position.x
                    speed = if (ios) (dx / (dt * 0.85.dp.toPx())).coerceIn(-1f, 1f)
                        else (abs(dx) / (dt * 1.6.dp.toPx())).coerceIn(0f, 1f)
                    last = change
                }
            } finally {
                contact = false
                speed = 0f
            }
        }
    }
    Box(
        modifier.then(observe).onSizeChanged { width = it.width }
            .then(if (focused) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, CircleShape) else Modifier),
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(Modifier.matchParentSize().alpha(if (enabled) 1f else 0.38f).drawBehind {
            drawRail(size.width, fraction(), colors.activeTrackColor, colors.inactiveTrackColor, ios)
        }, contentAlignment = Alignment.CenterStart) {
            ControlLens(
                modifier = Modifier.offset {
                    IntOffset(sliderTravel(width.toFloat(), lensWidth.toPx(), fraction()).roundToInt(), 0)
                },
                width = lensWidth, height = lensHeight,
                allowRefraction = motion && LocalLiquidGlass.current && LocalRenderingPolicy.current.liveGlass && isDeviceGlassCapable(),
                amount = { strength.value }, stretch = { stretch.value },
            ) {
                val p = fraction()
                val left = sliderTravel(width.toFloat(), lensWidth.toPx(), if (layoutDirection == LayoutDirection.Rtl) 1f - p else p)
                drawRail(width.toFloat(), p, colors.activeTrackColor, colors.inactiveTrackColor, ios, -left)
            }
        }
        Slider(
            value = value, onValueChange = onValueChange, modifier = Modifier.fillMaxWidth(),
            enabled = enabled, valueRange = valueRange, steps = steps, colors = colors,
            onValueChangeFinished = onValueChangeFinished, interactionSource = interactionSource,
            thumb = { Spacer(Modifier.size(lensWidth, lensHeight)) },
            track = { Spacer(Modifier.fillMaxWidth().height(5.dp)) },
        )
    }
}

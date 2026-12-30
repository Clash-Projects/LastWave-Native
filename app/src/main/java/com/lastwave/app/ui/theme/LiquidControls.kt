package com.lastwave.app.ui.theme

// Adapted from Rapleify's LiquidControls.kt (115cdd8, GPL-3.0-or-later).
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.unit.Dp
import kotlinx.coroutines.delay
import com.lastwave.app.ui.player.rememberPlayerReduceMotion
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.SwitchColors
import androidx.compose.material3.SwitchDefaults

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.backdrops.rememberCanvasBackdrop
import com.kyant.backdrop.drawPlainBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import kotlin.math.roundToInt

internal val GlassRim = BorderStroke(
    0.8.dp,
    Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.54f), Color.White.copy(alpha = 0.08f)))
)

@Composable
internal fun iosPressScale(source: MutableInteractionSource, downScale: Float): androidx.compose.runtime.State<Float> {
    val pressed by source.collectIsPressedAsState()
    return animateFloatAsState(
        targetValue = if (pressed) downScale else 1f,
        animationSpec = spring(dampingRatio = 0.68f, stiffness = if (pressed) 1100f else 380f),
        label = "pressScale"
    )
}

@Composable
internal fun Modifier.pressScale(source: MutableInteractionSource, downScale: Float = 0.95f): Modifier {
    if (!LocalIosTheme.current) return this
    val scale = iosPressScale(source, downScale)
    return graphicsLayer {
        scaleX = scale.value
        scaleY = scale.value
    }
}

@Composable
internal fun <T> IosSegmentedControl(
    options: List<T>,
    selectedOption: T,
    labelProvider: (T) -> String,
    onSelect: (T) -> Unit,
    enabled: Boolean = true,
    modifier: Modifier = Modifier
) {
    if (options.isEmpty()) return
    val haptics = LocalHapticFeedback.current
    val colors = MaterialTheme.colorScheme
    val selectedIndex = options.indexOf(selectedOption)
    val position = animateFloatAsState(
        selectedIndex.coerceAtLeast(0).toFloat(),
        spring(dampingRatio = 0.82f, stiffness = 520f),
        label = "segmentPosition"
    )
    val indicator = when {
        colors.surface.luminance() < 0.5f -> colors.surfaceContainerHighest
        else -> Color.White
    }
    Box(
        modifier.fillMaxWidth().alpha(if (enabled) 1f else 0.62f)
            .background(colors.surfaceContainerHigh, CircleShape).padding(3.dp)
    ) {
        if (selectedIndex >= 0) {
            Box(
                Modifier.matchParentSize()
                    .layout { measurable, constraints ->
                        val width = constraints.maxWidth.toFloat() / options.size
                        val thumb = measurable.measure(Constraints.fixed(width.roundToInt(), constraints.maxHeight))
                        layout(constraints.maxWidth, constraints.maxHeight) {
                            thumb.placeRelative((position.value * width).roundToInt(), 0)
                        }
                    }
                    .shadow(3.dp, CircleShape)
                    .background(indicator, CircleShape)
                    .border(GlassRim, CircleShape)
            )
        }
        Row(Modifier.fillMaxWidth().selectableGroup()) {
            options.forEach { option ->
                val selected = option == selectedOption
                val source = remember { MutableInteractionSource() }
                val focused by source.collectIsFocusedAsState()
                Box(
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                        .pressScale(source, 0.91f)
                        .then(if (focused) Modifier.border(2.dp, colors.primary, CircleShape) else Modifier)
                        .selectable(
                            selected = selected,
                            interactionSource = source,
                            indication = null,
                            enabled = enabled,
                            role = Role.RadioButton
                        ) {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelect(option)
                        }
                        .padding(horizontal = 3.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = labelProvider(option),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        fontSize = 13.sp,
                        color = when {
                            !selected -> colors.onSurfaceVariant
                            else -> colors.onSurface
                        },
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

private val TrackWidth = 64.dp
private val TrackHeight = 28.dp
private val ThumbWidth = 40.dp
private val ThumbInset = 2.dp
private val ThumbTravel = TrackWidth - ThumbWidth - ThumbInset * 2

internal fun liquidAmount(position: Float, contact: Float): Float =
    maxOf(contact, 4f * position * (1f - position)).coerceIn(0f, 1f)

private fun DrawScope.drawSwitchTrack(position: Float, off: Color, on: Color, left: Float = 0f) {
    val height = TrackHeight.toPx()
    val width = TrackWidth.toPx()
    val radius = CornerRadius(height / 2f)
    val top = center.y - height / 2f
    // The entire capsule changes tint under the lens. A sliding fill leaves
    // a second moving edge inside the transparent thumb.
    drawRoundRect(lerp(off, on, position.coerceIn(0f, 1f)), Offset(left, top), Size(width, height), radius)
}

@Composable
internal fun ThemedSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    thumbContent: (@Composable () -> Unit)? = null,
    enabled: Boolean = true,
    colors: SwitchColors = SwitchDefaults.colors(),
    interactionSource: MutableInteractionSource? = null,
    // Rows with their own toggle semantics own taps. Their thumb still accepts drags.
    onDragCommit: ((Boolean) -> Unit)? = onCheckedChange,
) {
    if (!LocalIosTheme.current) {
        Switch(checked, onCheckedChange, modifier, thumbContent, enabled, colors, interactionSource)
        return
    }
    val source = interactionSource ?: remember { MutableInteractionSource() }
    val tap = if (onCheckedChange == null) Modifier else Modifier.toggleable(
        value = checked, enabled = enabled, role = Role.Switch, interactionSource = source,
        indication = null, onValueChange = onCheckedChange,
    )
    GlassSwitch(checked, enabled, source, onDragCommit, modifier.then(tap))
}

@Composable
internal fun GlassSwitch(
    checked: Boolean,
    enabled: Boolean,
    source: MutableInteractionSource,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val direction = LocalLayoutDirection.current
    val onCommit by rememberUpdatedState(onCheckedChange)
    var drag by remember(checked, enabled, direction) { mutableStateOf<Float?>(null) }
    val rest = if (checked) 1f else 0f
    // A clickable inside a scrolling row delays its PressInteraction. Observe
    // physical down immediately, without taking vertical scroll or consuming taps.
    var touching by remember(enabled, direction) { mutableStateOf(false) }
    val gesture = Modifier.pointerInput(enabled, direction) {
        if (!enabled || onCommit == null) return@pointerInput
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            touching = true
            try {
                while (true) {
                    val point = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                    if (!point.pressed || kotlin.math.abs(point.position.y - down.position.y) > size.height / 2f) break
                }
            } finally { touching = false }
        }
    }.pointerInput(checked, enabled, direction) {
        if (!enabled || onCommit == null) return@pointerInput
        val range = ThumbTravel.toPx() * if (direction == LayoutDirection.Rtl) -1f else 1f
        detectHorizontalDragGestures(
            onDragStart = { drag = rest },
            onDragCancel = { drag = null },
            onDragEnd = {
                val target = (drag ?: rest) >= 0.5f
                drag = null
                if (target != checked) onCommit?.invoke(target)
            }
        ) { change, delta ->
            change.consume()
            drag = ((drag ?: rest) + delta / range).coerceIn(0f, 1f)
        }
    }
    val pressed by source.collectIsPressedAsState()
    val focused by source.collectIsFocusedAsState()
    val motion = enabled && LocalRenderingPolicy.current.decorativeMotion && !rememberPlayerReduceMotion()
    // On a quick tap, let the capsule lift before the crossing. A drag
    // follows the pointer directly and continues from its release position.
    var destination by remember(enabled, direction, motion) { mutableStateOf(rest) }
    LaunchedEffect(rest, motion) {
        if (motion && destination != rest && !touching) delay(32)
        destination = rest
    }
    val position by animateFloatAsState(
        targetValue = drag ?: if (motion) destination else rest,
        animationSpec = if (drag != null || !motion) snap() else spring(dampingRatio = 0.69f, stiffness = 460f),
        label = "switchPosition"
    )
    // A row tap can emit press and release in a single frame. Hold the lens through
    // the crossing even when there is no remaining pointer contact.
    var previous by remember(motion) { mutableStateOf(checked) }
    var crossing by remember(motion) { mutableStateOf(false) }
    LaunchedEffect(checked, motion) {
        if (motion && previous != checked) {
            previous = checked
            crossing = true
            delay(128)
            crossing = false
        }
    }
    val contact = rememberLensContact(motion, touching || pressed || drag != null || crossing)
    val liquid by remember(motion) {
        derivedStateOf { if (motion) liquidAmount(position, contact.value) else 0f }
    }
    val colors = MaterialTheme.colorScheme
    val off = colors.onSurface.copy(alpha = 0.2f)
    val on = if (colors.surface.luminance() < 0.5f) Color(0xFF30D158) else Color(0xFF34C759)
    Box(
        modifier = modifier.size(TrackWidth, 48.dp).alpha(if (enabled) 1f else 0.58f).then(gesture),
        contentAlignment = Alignment.CenterStart
    ) {
        Box(
            Modifier.size(TrackWidth, TrackHeight).drawBehind { drawSwitchTrack(position, off, on) }
                .then(if (focused) Modifier.border(2.dp, colors.primary, CircleShape) else Modifier)
        )
        ControlLens(
            modifier = Modifier.offset { IntOffset((ThumbInset.toPx() + ThumbTravel.toPx() * position).roundToInt(), 0) },
            width = ThumbWidth,
            height = TrackHeight - ThumbInset * 2,
            amount = { liquid },
            stretch = {
                val travel = 4f * position * (1f - position)
                if (motion) travel * (if ((drag ?: rest) >= 0.5f) 1f else -0.55f) else 0f
            },
        ) {
            val progress = if (direction == LayoutDirection.Rtl) 1f - position else position
            drawSwitchTrack(position, off, on, -(ThumbInset.toPx() + ThumbTravel.toPx() * progress))
        }
    }
}

@Composable
internal fun rememberLensContact(motion: Boolean, active: Boolean) = animateFloatAsState(
    targetValue = if (motion && active) 1f else 0f,
    animationSpec = when {
        !motion -> snap()
        LocalIosTheme.current && active -> spring(dampingRatio = 0.72f, stiffness = 850f)
        LocalIosTheme.current -> spring(dampingRatio = 0.72f, stiffness = 470f)
        active -> spring(dampingRatio = 0.78f, stiffness = 670f)
        else -> spring(dampingRatio = 0.72f, stiffness = 365f)
    },
    label = "controlLensContact",
)

// A 40 × 24 dp thumb rises to roughly 58 × 36 dp at rest under the
// finger. Forward motion stretches the leading edge, reversal compresses it.
internal fun lensScaleX(contact: Float, velocity: Float) =
    1f + contact * (0.45f + 0.30f * velocity.coerceIn(-1f, 1f))

internal fun lensScaleY(contact: Float, velocity: Float) =
    1f + contact * (0.52f - 0.15f * velocity.coerceIn(-1f, 1f))

/** The lens samples only its own tiny section of the rail, never the whole window. */
@Composable
internal fun ControlLens(
    modifier: Modifier,
    width: Dp,
    height: Dp,
    amount: () -> Float,
    stretch: () -> Float,
    rail: DrawScope.() -> Unit,
) {
    val ios = LocalIosTheme.current
    val currentStretch by rememberUpdatedState(stretch)
    val currentAmount by rememberUpdatedState(amount)
    val currentRail by rememberUpdatedState(rail)
    val moving by remember { derivedStateOf { currentAmount() > 0.01f } }
    val refraction = if (moving && isDeviceGlassCapable()) {
        val track = rememberCanvasBackdrop {
            if (ios) {
                // Undo only the shell's transform. The optical effect bends the
                // actual rail at the rim without scaling the whole rail or seek value.
                val sx = lensScaleX(currentAmount(), currentStretch())
                val sy = lensScaleY(currentAmount(), currentStretch())
                scale(1f / sx, 1f / sy, center) { currentRail(this) }
            } else currentRail(this)
        }
        Modifier.drawPlainBackdrop(
            backdrop = track,
            shape = { CircleShape },
            effects = {
                if (ios) {
                    blur(0.35.dp.toPx())
                    lens(8.dp.toPx(), 12.dp.toPx(), depthEffect = true)
                } else {
                    blur(0.65.dp.toPx())
                    lens(6.dp.toPx(), 8.dp.toPx(), depthEffect = true)
                }
            },
        )
    } else Modifier
    Box(
        modifier.size(width, height)
            .graphicsLayer {
                val strength = amount()
                val speed = stretch().coerceIn(0f, 1f)
                scaleX = if (ios) lensScaleX(strength, stretch()) else 1f + strength * (0.22f + 0.16f * speed)
                scaleY = if (ios) lensScaleY(strength, stretch()) else 1f + strength * (0.42f - 0.12f * speed)
                shape = CircleShape
                shadowElevation = if (ios) (2f - strength).dp.toPx() else (2f + 3f * strength).dp.toPx()
            }
            .clip(CircleShape)
            .then(refraction)
            .drawWithCache {
                val frost = Brush.verticalGradient(listOf(Color.White, Color(0xFFF5F6FA)))
                val reflection = Brush.linearGradient(listOf(
                    Color.White.copy(alpha = 0.32f), Color.Transparent, Color.White.copy(alpha = 0.16f),
                ))
                val rim = Brush.linearGradient(listOf(
                    Color.Black.copy(alpha = 0.30f), Color.White.copy(alpha = 0.08f),
                    Color.White.copy(alpha = 0.32f),
                ))
                val edge = Stroke(1.1.dp.toPx())
                onDrawBehind {
                    val strength = amount().coerceIn(0f, 1f)
                    drawRect(frost, alpha = if (ios) (1f - strength) * (1f - strength) else 1f - strength)
                    drawRect(reflection, alpha = if (ios) strength * 0.25f else strength)
                    if (ios) drawRoundRect(rim, cornerRadius = CornerRadius(size.height / 2f), style = edge, alpha = strength)
                }
            }
            .then(if (ios) Modifier else Modifier.border(GlassRim, CircleShape))
    )
}

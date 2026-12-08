package com.lastwave.app.ui.player

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.lastwave.app.ui.common.LocalAmbientAnimationsActive
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.sin

private fun Color.shiftTonal(lightnessDelta: Float, saturationScale: Float): Color {
    val hsv = FloatArray(3)
    android.graphics.Color.RGBToHSV(
        (red * 255).toInt().coerceIn(0, 255),
        (green * 255).toInt().coerceIn(0, 255),
        (blue * 255).toInt().coerceIn(0, 255),
        hsv,
    )
    val originalSaturation = hsv[1]
    hsv[1] = (hsv[1] * saturationScale).coerceIn(if (originalSaturation > 0.05f) 0.15f else 0f, 1f)
    hsv[2] = (hsv[2] + lightnessDelta).coerceIn(0.25f, 1f)
    return Color(android.graphics.Color.HSVToColor(hsv))
}

/**
 * Four-layer fluid waveform using LastWave's existing artwork palette.
 * Two primary-colour waves, a secondary accent and a pale highlight.
 * The waveform is procedural; playback controls its animation and collapse.
 */
@Composable
fun WaveformSlider(
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: (() -> Unit)?,
    modifier: Modifier = Modifier,
    isPlaying: Boolean = false,
    primaryColor: Color = MaterialTheme.colorScheme.primary,
    secondaryColor: Color = MaterialTheme.colorScheme.secondary,
    tertiaryColor: Color = MaterialTheme.colorScheme.tertiary,
    isTranslucent: Boolean = false,
    activeColor: Color? = null,
    inactiveColor: Color? = null,
    thumbColor: Color? = null,
    trackHeight: Dp = 44.dp,
    enabled: Boolean = true,
) {
    val range = valueRange.endInclusive - valueRange.start
    val fraction = if (range <= 0f) 0f
    else ((value - valueRange.start) / range).coerceIn(0f, 1f)

    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    val currentFraction = if (isDragging) dragFraction else fraction

    // Palette extraction engine aligned with WavySeekBar
    val basePrimary = activeColor ?: primaryColor
    val primary = remember(basePrimary) { basePrimary.ensureLuminousForDarkBackground(0.38f) }
    val secondary = remember(secondaryColor) { secondaryColor.ensureLuminousForDarkBackground(0.32f) }

    val activeColors = remember(primary, isTranslucent) {
        listOf(
            primary.shiftTonal(+0.20f, 0.90f).copy(alpha = if (isTranslucent) 0.98f else 0.95f),
            primary.shiftTonal(-0.05f, 1.15f).copy(alpha = if (isTranslucent) 0.92f else 0.88f),
        )
    }

    val phantomColors = remember(primary) {
        listOf(
            primary.shiftTonal(-0.08f, 1.05f).copy(alpha = 0.88f),
            primary.shiftTonal(+0.10f, 0.95f).copy(alpha = 0.80f),
        )
    }
    val accentColors = remember(secondary) {
        listOf(
            secondary.shiftTonal(+0.14f, 0.95f).copy(alpha = 0.95f),
            secondary.shiftTonal(+0.04f, 1.05f).copy(alpha = 0.86f),
        )
    }
    val highlightColors = remember(tertiaryColor) {
        listOf(
            lerp(Color.White, tertiaryColor, 0.12f).copy(alpha = 0.90f),
            lerp(Color.White, tertiaryColor, 0.20f).copy(alpha = 0.76f),
        )
    }

    val knobCoreColor = remember(thumbColor, primary) {
        thumbColor ?: primary.shiftTonal(+0.06f, 1.05f)
    }

    val effectiveInactive = remember(inactiveColor, isTranslucent) {
        inactiveColor ?: Color.White.copy(alpha = if (isTranslucent) 0.24f else 0.22f)
    }

    // One shared clock. All temporal harmonics use integer cycle counts,
    // so the 60-second clock wrap is continuous for every layer.
    val ambientActive = LocalAmbientAnimationsActive.current
    val windowActive = rememberPlayerWindowActive()
    val animationsActive = isPlaying && !isDragging && ambientActive && windowActive
    var phase by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(animationsActive) {
        if (!animationsActive) return@LaunchedEffect
        val initialPhase = phase
        var startNanos = -1L
        while (true) {
            withFrameNanos { now ->
                if (startNanos < 0L) startNanos = now
                val elapsed = (now - startNanos) % WAVE_PERIOD_NANOS
                phase = (initialPhase + elapsed / WAVE_PERIOD_NANOS.toFloat() * TWO_PI) % TWO_PI
            }
            delay(WAVE_FRAME_MS)
        }
    }

    // Amplitude multiplier: smoothly collapses when paused or scrubbing
    val targetMultiplier = if (isPlaying && !isDragging) 1f else 0f
    val animatedMultiplier by animateFloatAsState(
        targetValue = targetMultiplier,
        animationSpec = tween(durationMillis = 350, easing = LinearEasing),
        label = "amplitudeAnim"
    )

    // Reusable Paths to avoid object allocations in draw phase
    val maskPath = remember { Path() }
    val rectPath = remember { Path() }
    val pillPath = remember { Path() }
    val mainWavePath = remember { Path() }
    val phantomWavePath = remember { Path() }
    val accentWavePath = remember { Path() }
    val highlightWavePath = remember { Path() }

    Box(modifier = modifier.fillMaxWidth().height(trackHeight)) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(trackHeight)
                .pointerInput(valueRange, enabled) {
                    if (!enabled) return@pointerInput
                    detectTapGestures { offset ->
                        val f = if (size.width > 0) (offset.x / size.width).coerceIn(0f, 1f) else 0f
                        onValueChange(valueRange.start + f * range)
                        onValueChangeFinished?.invoke()
                    }
                }
                .pointerInput(valueRange, enabled) {
                    if (!enabled) return@pointerInput
                    detectHorizontalDragGestures(
                        onDragStart = { offset ->
                            isDragging = true
                            dragFraction = if (size.width > 0) (offset.x / size.width).coerceIn(0f, 1f) else 0f
                            onValueChange(valueRange.start + dragFraction * range)
                        },
                        onDragEnd = {
                            isDragging = false
                            onValueChangeFinished?.invoke()
                        },
                        onDragCancel = {
                            isDragging = false
                            onValueChangeFinished?.invoke()
                        },
                        onHorizontalDrag = { _, dragAmount ->
                            if (size.width > 0) {
                                dragFraction = (dragFraction + dragAmount / size.width).coerceIn(0f, 1f)
                                onValueChange(valueRange.start + dragFraction * range)
                            }
                        }
                    )
                }
        ) {
            val w = size.width
            val h = size.height
            if (w <= 0f || h <= 0f) return@Canvas

            val centerY = h / 2f
            val splitX = (currentFraction * w).coerceIn(0f, w)

            val baseH = 9.dp.toPx()
            val baseCornerRadius = CornerRadius(baseH / 2f, baseH / 2f)
            val topOfBase = centerY - baseH / 2f

            val ampPx = 13.dp.toPx() * animatedMultiplier

            // --- 1. Draw Inactive Thick Base Track ---
            drawRoundRect(
                color = effectiveInactive,
                topLeft = Offset(0f, topOfBase),
                size = Size(w, baseH),
                cornerRadius = baseCornerRadius
            )

            // --- 2. Draw Active Base Track & Wave (Merged via Mask) ---
            if (splitX > 0f) {
                rectPath.reset()
                rectPath.addRect(Rect(baseH / 2f, -1000f, w, centerY))

                pillPath.reset()
                pillPath.addRoundRect(
                    RoundRect(
                        left = 0f,
                        top = topOfBase,
                        right = w,
                        bottom = topOfBase + baseH,
                        cornerRadius = baseCornerRadius
                    )
                )

                maskPath.reset()
                maskPath.op(rectPath, pillPath, PathOperation.Union)

                val activeWidth = splitX.coerceAtLeast(1f)
                val primaryBrush = Brush.horizontalGradient(activeColors, 0f, activeWidth)

                if (ampPx > 0.1f) {
                    // Keep the original compact silhouette, but allow the layers
                    // to move at different speeds and morph independently.
                    val sampleStep = 4f
                    val taperWidth = minOf(w * 0.15f, splitX * 0.30f)
                    buildFluidWave(phantomWavePath, w, splitX, topOfBase,
                        ampPx * 0.74f, taperWidth, sampleStep, phase,
                        4.2f * PI.toFloat(), 16, 1.8f, 7)
                    buildFluidWave(mainWavePath, w, splitX, topOfBase,
                        ampPx, taperWidth, sampleStep, phase,
                        4.6f * PI.toFloat(), 20, 0.1f, 9)
                    buildFluidWave(accentWavePath, w, splitX, topOfBase,
                        ampPx * 0.47f, taperWidth, sampleStep, phase,
                        5.0f * PI.toFloat(), 24, 3.1f, 11)
                    buildFluidWave(highlightWavePath, w, splitX, topOfBase,
                        ampPx * 0.35f, taperWidth, sampleStep, phase,
                        4.4f * PI.toFloat(), 29, 4.7f, 13)
                }

                clipPath(maskPath) {
                    clipRect(left = 0f, right = splitX) {
                        // The base remains primary-coloured, even while paused.
                        drawRect(
                            brush = primaryBrush,
                            topLeft = Offset(0f, topOfBase),
                            size = Size(splitX, baseH)
                        )
                        if (ampPx > 0.1f) {
                            // Back-to-front order: two dominant layers, then the
                            // smaller accent and highlight. Wave paths end at
                            // topOfBase, so these colours never repaint the base.
                            drawPath(phantomWavePath, Brush.horizontalGradient(phantomColors, 0f, activeWidth))
                            drawPath(mainWavePath, primaryBrush)
                            drawPath(accentWavePath, Brush.horizontalGradient(accentColors, 0f, activeWidth))
                            drawPath(highlightWavePath, Brush.horizontalGradient(highlightColors, 0f, activeWidth))
                        }
                    }
                }
            }

            // --- 3. Circular Thumb Indicator ---
            val thumbOuterRadius = 10.dp.toPx()
            val thumbInnerRadius = 6.5.dp.toPx()
            val thumbY = centerY

            // Soft ambient glow halo
            drawCircle(
                color = knobCoreColor.copy(alpha = 0.35f),
                radius = thumbOuterRadius + 3.dp.toPx(),
                center = Offset(splitX, thumbY)
            )

            // Outer circle (clean white ring)
            drawCircle(
                color = Color.White.copy(alpha = 0.95f),
                radius = thumbOuterRadius,
                center = Offset(splitX, thumbY)
            )

            // Inner circle (vibrant extracted primary core)
            drawCircle(
                color = knobCoreColor,
                radius = thumbInnerRadius,
                center = Offset(splitX, thumbY)
            )

            // Crisp inner rim
            drawCircle(
                color = Color.White.copy(alpha = 0.50f),
                radius = thumbInnerRadius,
                center = Offset(splitX, thumbY),
                style = Stroke(1.dp.toPx())
            )
        }
    }
}

// Math interpolator to ensure continuous path bridging with base coordinates
private fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
    val denom = edge1 - edge0
    if (denom == 0f) return 0f
    val t = ((x - edge0) / denom).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

/** Builds a filled, tapered contour above the active track. */
private fun buildFluidWave(
    path: Path,
    width: Float,
    playedWidth: Float,
    baseline: Float,
    amplitude: Float,
    taperWidth: Float,
    step: Float,
    phase: Float,
    frequency: Float,
    speed: Int,
    offset: Float,
    breathingSpeed: Int,
) {
    path.reset()
    path.moveTo(0f, baseline)
    val breathing = 0.85f + 0.15f * sin(phase * breathingSpeed + offset)
    val travel = phase * speed + offset
    val morph = phase * (speed + 3) - offset
    var x = 0f
    while (true) {
        val u = x / width
        val envelope = smoothstep(0f, taperWidth, x) *
            (1f - smoothstep(playedWidth - taperWidth, playedWidth, x))
        val fundamental = 0.5f + 0.5f * sin(u * frequency - travel)
        val harmonic = 0.5f + 0.5f * sin(u * frequency * 1.65f - morph)
        val contour = (0.82f * fundamental + 0.18f * harmonic).pow(0.85f)
        val height = amplitude * breathing * contour * envelope
        path.lineTo(x, baseline - height)
        if (x >= playedWidth) break
        x = minOf(x + step, playedWidth)
    }
    path.lineTo(playedWidth, baseline)
    path.close()
}

private const val TWO_PI = 6.2831855f
private const val WAVE_PERIOD_NANOS = 60_000_000_000L

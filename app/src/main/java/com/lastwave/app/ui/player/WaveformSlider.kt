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
import kotlin.math.sin
import kotlin.math.cos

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
    // so the 30-second clock wrap is continuous for every layer.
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

            val ampPx = minOf(17.dp.toPx(), topOfBase.coerceAtLeast(0f)) * animatedMultiplier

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
                rectPath.addRect(Rect(0f, -1000f, w, topOfBase))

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
                    // Wider, rounded crests with independent travel and breathing.
                    val sampleStep = 2.dp.toPx().coerceAtLeast(1f)
                    val taperWidth = minOf(w * 0.21f, splitX * 0.42f)
                    buildFluidWave(phantomWavePath, w, splitX, topOfBase,
                        ampPx * 0.79f, taperWidth, sampleStep, phase,
                        3.4f * PI.toFloat(), 16, 1.8f, 7)
                    buildFluidWave(mainWavePath, w, splitX, topOfBase,
                        ampPx, taperWidth, sampleStep, phase,
                        2.8f * PI.toFloat(), 20, 0.1f, 9)
                    buildFluidWave(accentWavePath, w, splitX, topOfBase,
                        ampPx * 0.57f, taperWidth, sampleStep, phase,
                        3.7f * PI.toFloat(), 24, 3.1f, 11)
                    buildFluidWave(highlightWavePath, w, splitX, topOfBase,
                        ampPx * 0.58f, taperWidth, sampleStep, phase,
                        3.0f * PI.toFloat(), 29, 4.7f, 13)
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
    val breathing = 0.90f + 0.10f * sin(phase * breathingSpeed + offset)
    val travel = phase * speed + offset
    // Raised cosine contours have rounded peaks and no fractional-power cusps.
    // A broad cosine taper also joins the baseline with zero endpoint slope.
    fun heightAt(x: Float): Float {
        val start = (x / taperWidth).coerceIn(0f, 1f)
        val end = ((playedWidth - x) / taperWidth).coerceIn(0f, 1f)
        val envelope = (0.5f - 0.5f * cos(PI.toFloat() * start)) *
            (0.5f - 0.5f * cos(PI.toFloat() * end))
        val angle = x / width * frequency - travel
        val contour = 0.5f + 0.5f * cos(angle)
        // A small positive floor keeps the broad shoulders from pinching.
        return amplitude * breathing * (0.12f + 0.88f * contour) * envelope
    }
    // Cubic Hermite interpolation preserves continuous tangent directions.
    // The two endpoints explicitly have horizontal tangents.
    val derivativeStep = minOf(step * 0.25f, playedWidth * 0.05f)
    fun slopeAt(x: Float): Float {
        if (x <= 0f || x >= playedWidth || derivativeStep <= 0f) return 0f
        val left = (x - derivativeStep).coerceAtLeast(0f)
        val right = (x + derivativeStep).coerceAtMost(playedWidth)
        return -(heightAt(right) - heightAt(left)) / (right - left)
    }
    var x = 0f
    var y = baseline
    var slope = 0f
    while (x < playedWidth) {
        val nextX = minOf(x + step, playedWidth)
        val nextY = baseline - heightAt(nextX)
        val nextSlope = slopeAt(nextX)
        val dx = (nextX - x) / 3f
        path.cubicTo(x + dx, y + slope * dx,
            nextX - dx, nextY - nextSlope * dx, nextX, nextY)
        x = nextX
        y = nextY
        slope = nextSlope
    }
    path.lineTo(playedWidth, baseline)
    path.close()
}

private const val TWO_PI = 6.2831855f
private const val WAVE_PERIOD_NANOS = 30_000_000_000L

package com.lastwave.app.ui.wrapped.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.lastwave.app.ui.wrapped.animation.WrappedMotionSpec
import com.lastwave.app.ui.wrapped.animation.WrappedTimeMath
import com.lastwave.app.ui.wrapped.data.WrappedMockData
import kotlinx.coroutines.delay
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Native mechanical combination-lock numeric counter matching RollingNumber.tsx.
 * Uses a custom Layout viewport so every digit reel glyph measures at full size,
 * and supports shared pausable playback via [elapsedMsProvider].
 */
@Composable
fun RollingNumber(
    value: Int,
    textStyle: TextStyle,
    color: Color,
    animated: Boolean,
    modifier: Modifier = Modifier,
    formattedOverride: String? = null,
    durationMs: Int = 1200,
    delayMs: Int = 0,
    staggerMs: Int = 35,
    turns: Int = 1,
    cellHeightFactor: Float = 1.08f,
    digitSpacing: Dp = 0.dp,
    easing: Easing = WrappedMotionSpec.LockReelEase,
    elapsedMsProvider: (() -> Long)? = null,
) {
    val formatted = formattedOverride ?: WrappedMockData.formatCount(value)
    val density = LocalDensity.current
    val textMeasurer = rememberTextMeasurer()

    val cleanStyle = remember(textStyle, color, cellHeightFactor) {
        textStyle.merge(
            TextStyle(
                color = color,
                lineHeight = textStyle.fontSize * cellHeightFactor,
                fontFeatureSettings = "tnum",
                platformStyle = PlatformTextStyle(includeFontPadding = false),
            ),
        )
    }

    val (cellWidthPx, cellHeightPx) = remember(cleanStyle, density, cellHeightFactor) {
        val fontPx = with(density) { cleanStyle.fontSize.toPx() }
        var maxW = ceil(fontPx * 0.62f).toInt()
        var maxH = ceil(fontPx * cellHeightFactor).toInt()
        for (d in 0..9) {
            val result = textMeasurer.measure(d.toString(), cleanStyle, softWrap = false, maxLines = 1)
            maxW = max(maxW, result.size.width)
            maxH = max(maxH, result.size.height)
        }
        val hPad = with(density) { 2.dp.roundToPx() }
        (maxW + hPad).coerceAtLeast(1) to maxH.coerceAtLeast(1)
    }

    val cellHeightDp = with(density) { cellHeightPx.toDp() }
    val slotWidthDp = with(density) { cellWidthPx.toDp() }

    var numericIndex = 0
    Row(
        modifier = modifier.semantics(mergeDescendants = true) {
            contentDescription = formatted
        },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        formatted.forEachIndexed { idx, ch ->
            if (idx > 0 && digitSpacing > 0.dp) {
                Spacer(Modifier.width(digitSpacing))
            }
            if (ch !in '0'..'9') {
                Box(
                    modifier = Modifier.height(cellHeightDp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = ch.toString(),
                        style = cleanStyle,
                        softWrap = false,
                        maxLines = 1,
                    )
                }
            } else {
                val targetDigit = ch.digitToInt()
                val slotDelayMs = delayMs + (numericIndex++ * staggerMs)
                DigitReel(
                    targetDigit = targetDigit,
                    turns = turns.coerceAtLeast(0),
                    cellWidthPx = cellWidthPx,
                    cellHeightPx = cellHeightPx,
                    slotWidthDp = slotWidthDp,
                    cellHeightDp = cellHeightDp,
                    textStyle = cleanStyle,
                    animated = animated,
                    durationMs = durationMs,
                    delayMs = slotDelayMs,
                    easing = easing,
                    elapsedMsProvider = elapsedMsProvider,
                )
            }
        }
    }
}

@Composable
private fun DigitReel(
    targetDigit: Int,
    turns: Int,
    cellWidthPx: Int,
    cellHeightPx: Int,
    slotWidthDp: Dp,
    cellHeightDp: Dp,
    textStyle: TextStyle,
    animated: Boolean,
    durationMs: Int,
    delayMs: Int,
    easing: Easing,
    elapsedMsProvider: (() -> Long)?,
) {
    val sequence = remember(targetDigit, turns) {
        buildList {
            repeat(turns) {
                for (d in 0..9) add(d.toString())
            }
            for (d in 0..targetDigit) add(d.toString())
        }
    }
    // Space stacked drum digits farther apart than cellHeightPx so adjacent glyphs never collide inside the slot viewport
    val pitchPx = max(cellHeightPx + 1, (cellHeightPx * 1.48f).roundToInt())
    val targetOffsetPx = -(sequence.lastIndex * pitchPx).toFloat()

    // Fallback standalone driver when RollingNumber is rendered outside WrappedScreen
    val standaloneTranslation = remember(targetDigit, turns, animated) {
        Animatable(if (animated) 0f else targetOffsetPx)
    }
    var standaloneSettled by remember(targetDigit, turns, animated) {
        mutableStateOf(!animated)
    }

    if (elapsedMsProvider == null) {
        LaunchedEffect(targetDigit, turns, animated, durationMs, delayMs, cellHeightPx) {
            if (!animated) {
                standaloneTranslation.snapTo(targetOffsetPx)
                standaloneSettled = true
                return@LaunchedEffect
            }
            standaloneSettled = false
            standaloneTranslation.snapTo(0f)
            if (delayMs > 0) delay(delayMs.toLong())
            standaloneTranslation.animateTo(
                targetValue = targetOffsetPx,
                animationSpec = tween(durationMillis = durationMs, easing = easing),
            )
            standaloneSettled = true
        }
    }

    if (!animated || (elapsedMsProvider == null && standaloneSettled)) {
        Box(
            modifier = Modifier
                .width(slotWidthDp)
                .height(cellHeightDp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = targetDigit.toString(),
                style = textStyle,
                textAlign = TextAlign.Center,
                softWrap = false,
                maxLines = 1,
            )
        }
        return
    }

    Layout(
        content = {
            sequence.forEach { glyph ->
                Box(
                    modifier = Modifier
                        .width(slotWidthDp)
                        .height(cellHeightDp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = glyph,
                        style = textStyle,
                        textAlign = TextAlign.Center,
                        softWrap = false,
                        maxLines = 1,
                    )
                }
            }
        },
        modifier = Modifier
            .width(slotWidthDp)
            .height(cellHeightDp)
            .clipToBounds()
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                drawRect(
                    brush = Brush.verticalGradient(
                        0.00f to Color.Transparent,
                        0.05f to Color.Black,
                        0.95f to Color.Black,
                        1.00f to Color.Transparent,
                    ),
                    blendMode = BlendMode.DstIn,
                )
            },
    ) { measurables, _ ->
        val childConstraints = Constraints.fixed(width = cellWidthPx, height = cellHeightPx)
        val placeables = measurables.map { it.measure(childConstraints) }
        val currentY = if (elapsedMsProvider != null) {
            val p = WrappedTimeMath.finiteProgress(
                elapsedMs = elapsedMsProvider(),
                durationMs = durationMs.toLong(),
                easing = easing,
                delayMs = delayMs.toLong(),
                animated = animated,
            )
            (p * targetOffsetPx).roundToInt()
        } else {
            standaloneTranslation.value.roundToInt()
        }
        layout(cellWidthPx, cellHeightPx) {
            placeables.forEachIndexed { index, placeable ->
                val y = currentY + index * pitchPx
                if (y > -cellHeightPx && y < cellHeightPx) {
                    placeable.place(x = 0, y = y)
                }
            }
        }
    }
}

/**
 * Convenience shadow + foreground stacked RollingNumber used in Card 02.
 */
@Composable
fun LayeredShadowRollingNumber(
    value: Int,
    textStyle: TextStyle,
    foregroundColor: Color,
    shadowColor: Color,
    animated: Boolean,
    modifier: Modifier = Modifier,
    durationMs: Int = 1800,
    delayMs: Int = 140,
    staggerMs: Int = 55,
    turns: Int = 2,
    shadowOffsetDp: Dp = 4.dp,
    elapsedMsProvider: (() -> Long)? = null,
) {
    Box(modifier = modifier.padding(end = shadowOffsetDp, bottom = shadowOffsetDp)) {
        RollingNumber(
            value = value,
            textStyle = textStyle,
            color = shadowColor,
            animated = animated,
            durationMs = durationMs,
            delayMs = delayMs,
            staggerMs = staggerMs,
            turns = turns,
            elapsedMsProvider = elapsedMsProvider,
            modifier = Modifier.offset(x = shadowOffsetDp, y = shadowOffsetDp),
        )
        RollingNumber(
            value = value,
            textStyle = textStyle,
            color = foregroundColor,
            animated = animated,
            durationMs = durationMs,
            delayMs = delayMs,
            staggerMs = staggerMs,
            turns = turns,
            elapsedMsProvider = elapsedMsProvider,
        )
    }
}

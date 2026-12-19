package com.lastwave.app.ui.wrapped.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import com.lastwave.app.ui.wrapped.data.WrappedMockData
import kotlinx.coroutines.flow.first
import kotlin.math.PI
import kotlin.math.sin

private const val ROLL_MS = 3_450
private const val LAND_MS = 220

@Composable
fun RollingNumber(
    value: Int,
    textStyle: TextStyle,
    color: Color,
    animated: Boolean,
    modifier: Modifier = Modifier,
    durationMs: Int = ROLL_MS,
    delayMs: Int = 200,
    hapticOnLand: Boolean = true,
    elapsedMsProvider: (() -> Long)? = null,
) = RollingNumber(
    WrappedMockData.formatCount(value), textStyle, color, animated, modifier,
    durationMs, delayMs, hapticOnLand, elapsedMsProvider,
)

/** The formatted decimal point, grouping, and unit stay in fixed slots throughout the reveal. */
@Composable
fun RollingNumber(
    formatted: String,
    textStyle: TextStyle,
    color: Color,
    animated: Boolean,
    modifier: Modifier = Modifier,
    durationMs: Int = ROLL_MS,
    delayMs: Int = 200,
    hapticOnLand: Boolean = true,
    elapsedMsProvider: (() -> Long)? = null,
) {
    val target = remember(formatted) { formatted.filter { it in '0'..'9' }.toLongOrNull() ?: 0L }
    val stages = remember(target) {
        listOf(0L, target / 6, target / 3, target * 2 / 3, target).distinct()
    }
    val places = remember(formatted) {
        val result = LongArray(formatted.length)
        var place = 1L
        for (i in formatted.indices.reversed()) {
            result[i] = place
            if (formatted[i] in '0'..'9') place *= 10
        }
        result
    }
    val unitsPlace = places.getOrNull(formatted.indexOf('.')) ?: 1L
    val duration = durationMs.coerceAtLeast(1)
    val standalone = remember(formatted) { Animatable(0f) }
    val externalClock by rememberUpdatedState(elapsedMsProvider)
    LaunchedEffect(formatted, animated, elapsedMsProvider == null, duration, delayMs) {
        if (animated && externalClock == null) {
            standalone.snapTo(0f)
            standalone.animateTo((duration + LAND_MS).toFloat(), tween(duration + LAND_MS, delayMs, LinearEasing))
        }
    }
    val elapsed = { externalClock?.invoke()?.minus(delayMs) ?: standalone.value.toLong() }
    val haptic = LocalHapticFeedback.current
    LaunchedEffect(formatted, animated, hapticOnLand, duration, delayMs) {
        if (animated && target > 0 && hapticOnLand && elapsed() < duration) {
            snapshotFlow { elapsed() >= duration }.first { it }
            haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
        }
    }

    val measurer = rememberTextMeasurer()
    val glyphs = remember(formatted, textStyle, measurer) {
        val style = textStyle.copy(
            fontFeatureSettings = "tnum, lnum",
            platformStyle = PlatformTextStyle(includeFontPadding = false),
        )
        ("0123456789" + formatted).toSet().associateWith {
            measurer.measure(it.toString(), style, softWrap = false, maxLines = 1)
        }
    }
    val digitWidth = ('0'..'9').maxOf { glyphs.getValue(it).size.width }
    val widths = remember(formatted, glyphs) {
        IntArray(formatted.length) { i -> if (formatted[i] in '0'..'9') digitWidth else glyphs.getValue(formatted[i]).size.width }
    }
    val width = widths.sum().coerceAtLeast(1)
    val height = glyphs.values.maxOf { it.size.height }.coerceAtLeast(1)
    val density = LocalDensity.current
    Canvas(
        modifier
            .semantics { contentDescription = formatted }
            .size(with(density) { width.toDp() }, with(density) { height.toDp() })
            .graphicsLayer {
                if (animated && target > 0) {
                    val landing = ((elapsed() - duration).toFloat() / LAND_MS).coerceIn(0f, 1f)
                    val scale = 1f + 0.045f * sin(PI * landing).toFloat()
                    scaleX = scale
                    scaleY = scale
                }
            },
    ) {
        val progress = if (animated) (elapsed().toFloat() / duration).coerceIn(0f, 1f) else 1f
        val reading = if (stages.size < 2 || progress >= 1f) target.toDouble() else {
            val cursor = progress * stages.lastIndex
            val stage = cursor.toInt().coerceAtMost(stages.lastIndex - 1)
            val travel = if (stage == stages.lastIndex - 1) 1f else 0.76f
            val fraction = FastOutSlowInEasing.transform(((cursor - stage) / travel).coerceIn(0f, 1f))
            stages[stage] + (stages[stage + 1] - stages[stage]) * fraction.toDouble()
        }
        val whole = reading.toLong()
        val fit = minOf(size.width / width, size.height / height)
        withTransform({
            translate((size.width - width * fit) / 2f, (size.height - height * fit) / 2f)
            scale(fit, fit, Offset.Zero)
        }) {
            clipRect(0f, 0f, width.toFloat(), height.toFloat()) {
                var x = 0f
                formatted.forEachIndexed { i, ch ->
                    val place = places[i]
                    if (ch in '0'..'9') {
                        val digit = ((whole / place) % 10).toInt()
                        // A higher wheel only turns as the lower wheels carry from 9 back to 0.
                        val carry = if (whole % place == place - 1) (reading - whole).toFloat() else 0f
                        fun drawDigit(n: Int, offset: Float) {
                            val glyph = glyphs.getValue('0' + n)
                            drawText(glyph, color, Offset(x + (digitWidth - glyph.size.width) / 2f, offset))
                        }
                        if (whole >= place || place <= unitsPlace) drawDigit(digit, -carry * height)
                        if (carry > 0f) drawDigit((digit + 1) % 10, (1f - carry) * height)
                    } else if (ch != ',' || whole >= place) {
                        drawText(glyphs.getValue(ch), color, Offset(x, 0f))
                    }
                    x += widths[i]
                }
            }
        }
    }
}

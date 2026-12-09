@file:OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)

package com.lastwave.app.ui.wrapped.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lastwave.app.R
import com.lastwave.app.ui.wrapped.animation.WrappedMotionSpec
import com.lastwave.app.ui.wrapped.animation.WrappedTimeMath
import com.lastwave.app.ui.wrapped.theme.PlayfairDisplayFont
import com.lastwave.app.ui.wrapped.theme.SplineSansMonoFont
import kotlin.math.PI
import kotlin.math.sin

/** Prism design language for Wrapped: obsidian, liquid chrome, cyan / ultraviolet / silver refraction. */
object Prism {
    val Obsidian = Color(0xFF06070D)
    val ObsidianRaised = Color(0xFF080A12)
    val Ink = Color(0xFFF2F4F8)
    val Silver = Color(0xFFB4BDCB)
    val Dim = Color(0xFF6E7689)
    val Hair = Color(0x24FFFFFF)
    val Cyan = Color(0xFF7DF4FF)
    val Ultraviolet = Color(0xFFA48BFF)
    val Steel = Color(0xFF8C97AB)

    val chrome: Brush = Brush.verticalGradient(
        0.00f to Color(0xFFFFFFFF),
        0.38f to Color(0xFFDCE2EC),
        0.50f to Color(0xFF7F889B),
        0.56f to Color(0xFFF6F8FB),
        0.80f to Color(0xFFB9C1CE),
        1.00f to Color(0xFF8E97A8),
    )

    val prism: Brush = Brush.linearGradient(
        0.00f to Cyan,
        0.45f to Ultraviolet,
        0.75f to Color(0xFFE6EAF2),
        1.00f to Cyan,
    )

    /** Hairline that fades out at both ends instead of a hard rule. */
    val hairFade: Brush = Brush.horizontalGradient(
        0.0f to Color.Transparent,
        0.12f to Color(0x33FFFFFF),
        0.88f to Color(0x33FFFFFF),
        1.0f to Color.Transparent,
    )
}

private val flexCache = HashMap<Long, FontFamily>()

/**
 * One cut of the bundled Google Sans Flex variable font. Optical size follows the set size, so
 * hairline numerals stay crisp at 160sp and labels keep open counters at 10sp.
 */
private fun flex(weight: Int, width: Float, opticalSize: Float): FontFamily {
    val opsz = opticalSize.coerceIn(6f, 144f)
    val key = (weight.toLong() shl 40) or (width.toInt().toLong() shl 20) or opsz.toInt().toLong()
    return flexCache.getOrPut(key) {
        FontFamily(
            Font(
                R.font.google_sans_flex,
                weight = FontWeight(weight.coerceIn(1, 1000)),
                variationSettings = FontVariation.Settings(
                    FontVariation.weight(weight.coerceIn(1, 1000)),
                    FontVariation.width(width),
                    FontVariation.Setting("opsz", opsz),
                    FontVariation.Setting("ROND", 0f),
                ),
            ),
        )
    }
}

/**
 * Optical tracking: big type is drawn tighter, small type looser, so every size reads with the
 * same colour on the page. Returned in em.
 */
private fun opticalTracking(sizeSp: Float): Float = when {
    sizeSp >= 120f -> -0.050f
    sizeSp >= 72f -> -0.040f
    sizeSp >= 44f -> -0.030f
    sizeSp >= 28f -> -0.020f
    sizeSp >= 18f -> -0.010f
    else -> 0f
}

/** Leading sits evenly around the glyphs, with no extra pad above the first line. */
private val TightLeading = LineHeightStyle(
    alignment = LineHeightStyle.Alignment.Center,
    trim = LineHeightStyle.Trim.None,
)

/**
 * Chrome that repeats per line: the dark "horizon" crosses every line of a multi-line headline
 * at the same height, instead of one gradient stretched over the whole block.
 */
@Composable
fun rememberChromeBrush(lineHeight: TextUnit): Brush {
    val px = with(LocalDensity.current) { lineHeight.toPx() }
    return remember(px) {
        Brush.verticalGradient(
            0.00f to Color(0xFFFFFFFF),
            0.30f to Color(0xFFE4E9F1),
            0.47f to Color(0xFF9BA4B5),
            0.53f to Color(0xFF6F788B),
            0.56f to Color(0xFFF7F9FC),
            0.78f to Color(0xFFC3CAD6),
            1.00f to Color(0xFF8E97A8),
            startY = 0f,
            endY = px.coerceAtLeast(1f),
            tileMode = TileMode.Repeated,
        )
    }
}

object PrismType {
    private val textFamily = flex(weight = 560, width = 100f, opticalSize = 15f)
    private val bodyFamily = flex(weight = 420, width = 100f, opticalSize = 13.5f)

    /** Massive condensed display in per-line chrome. Balanced breaks, no hyphens. */
    @Composable
    fun sculpt(size: TextUnit = 52.sp): TextStyle {
        val lh = size * 0.92f
        return TextStyle(
            fontFamily = flex(weight = 820, width = 72f, opticalSize = size.value),
            fontSize = size,
            lineHeight = lh,
            letterSpacing = size * opticalTracking(size.value),
            lineHeightStyle = TightLeading,
            lineBreak = LineBreak.Heading,
            brush = rememberChromeBrush(lh),
        )
    }

    /** Hairline numerals: thin, huge, tabular, lining figures. */
    @Composable
    fun numeral(size: TextUnit = 96.sp): TextStyle {
        val lh = size * 1.0f
        return TextStyle(
            fontFamily = flex(weight = if (size.value >= 60f) 190 else 260, width = 80f, opticalSize = size.value),
            fontSize = size,
            lineHeight = lh,
            letterSpacing = size * opticalTracking(size.value),
            fontFeatureSettings = "tnum, lnum",
            lineHeightStyle = TightLeading,
            brush = rememberChromeBrush(lh),
        )
    }

    fun headline(size: TextUnit = 26.sp) = TextStyle(
        fontFamily = flex(weight = 680, width = 88f, opticalSize = size.value),
        fontSize = size,
        lineHeight = size * 1.10f,
        letterSpacing = size * opticalTracking(size.value),
        lineHeightStyle = TightLeading,
        lineBreak = LineBreak.Heading,
        color = Prism.Ink,
    )

    val title = TextStyle(
        fontFamily = textFamily,
        fontSize = 15.sp,
        lineHeight = 19.sp,
        letterSpacing = (-0.1).sp,
        color = Prism.Ink,
    )

    val body = TextStyle(
        fontFamily = bodyFamily,
        fontSize = 13.5.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.05.sp,
        lineBreak = LineBreak.Paragraph,
        hyphens = Hyphens.Auto,
        color = Prism.Silver,
    )

    fun serif(size: TextUnit = 24.sp) = TextStyle(
        fontFamily = PlayfairDisplayFont,
        fontStyle = FontStyle.Italic,
        fontWeight = FontWeight.Normal,
        fontSize = size,
        lineHeight = size * 1.16f,
        letterSpacing = size * (opticalTracking(size.value) * 0.5f),
        fontFeatureSettings = "liga, kern",
        lineHeightStyle = TightLeading,
        lineBreak = LineBreak.Heading,
        color = Prism.Silver,
    )

    /** Technical caption voice: small caps-height mono, tracked at ~0.2em, slashed zero. */
    val mono = TextStyle(
        fontFamily = SplineSansMonoFont,
        fontWeight = FontWeight.Medium,
        fontSize = 9.5.sp,
        lineHeight = 12.sp,
        letterSpacing = 1.9.sp,
        fontFeatureSettings = "tnum, zero",
        color = Prism.Dim,
    )

    val monoValue = TextStyle(
        fontFamily = SplineSansMonoFont,
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.sp,
        lineHeight = 15.sp,
        letterSpacing = 0.4.sp,
        fontFeatureSettings = "tnum, zero",
        color = Prism.Ink,
    )
}

/** Corner radius used by every Prism module: tight, machined, not bubbly. */
val PrismShape = RoundedCornerShape(6.dp)

/**
 * Volumetric glass: dark absorption, milky top-down diffusion, a specular sheet across the top,
 * a prismatic rim, and registration ticks at the corners.
 */
fun Modifier.prismGlass(
    shape: Shape = PrismShape,
    glow: Color = Prism.Cyan,
    emphasis: Float = 1f,
    cornerTicks: Boolean = true,
): Modifier = drawWithCache {
    val outline = shape.createOutline(size, layoutDirection, this)
    val path = Path().apply { addOutline(outline) }
    val w = size.width
    val h = size.height
    val rim = 1.dp.toPx()
    val tick = 7.dp.toPx()
    val tickOut = 3.dp.toPx()
    val fill = Brush.verticalGradient(
        0.0f to Color(0x1CFFFFFF),
        0.35f to Color(0x0BFFFFFF),
        1.0f to Color(0x12FFFFFF),
    )
    val absorb = Brush.linearGradient(
        listOf(Color(0x66080A12), Color(0x8C06070D)),
        start = Offset.Zero,
        end = Offset(w, h),
    )
    val specular = Brush.verticalGradient(
        0.0f to Color.White.copy(alpha = 0.16f * emphasis),
        0.22f to Color.White.copy(alpha = 0.03f),
        0.23f to Color.Transparent,
        endY = h,
    )
    val scatter = Brush.radialGradient(
        listOf(glow.copy(alpha = 0.16f * emphasis), Color.Transparent),
        center = Offset(w * 0.92f, h * 0.0f),
        radius = maxOf(w, h) * 0.75f,
    )
    val rimBrush = Brush.linearGradient(
        0.00f to Color.White.copy(alpha = 0.55f),
        0.20f to glow.copy(alpha = 0.35f * emphasis),
        0.50f to Color.White.copy(alpha = 0.06f),
        0.78f to Prism.Ultraviolet.copy(alpha = 0.30f * emphasis),
        1.00f to Color.White.copy(alpha = 0.28f),
        start = Offset.Zero,
        end = Offset(w, h),
    )
    onDrawBehind {
        drawPath(path, absorb)
        drawPath(path, fill)
        clipPath(path) {
            drawRect(scatter, blendMode = BlendMode.Screen)
            drawRect(specular)
            drawLine(
                Brush.horizontalGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.7f), Color.Transparent)),
                start = Offset(w * 0.08f, rim),
                end = Offset(w * 0.6f, rim),
                strokeWidth = rim,
            )
        }
        drawPath(path, rimBrush, style = Stroke(width = rim))
        if (cornerTicks) {
            val c = Color.White.copy(alpha = 0.42f)
            val sw = 0.8.dp.toPx()
            // Registration marks just outside each corner.
            drawLine(c, Offset(-tickOut, -tickOut), Offset(-tickOut + tick, -tickOut), sw)
            drawLine(c, Offset(-tickOut, -tickOut), Offset(-tickOut, -tickOut + tick), sw)
            drawLine(c, Offset(w + tickOut, h + tickOut), Offset(w + tickOut - tick, h + tickOut), sw)
            drawLine(c, Offset(w + tickOut, h + tickOut), Offset(w + tickOut, h + tickOut - tick), sw)
        }
    }
}

/** Shared entrance: fade + rise, driven by the story clock so holding the screen freezes it. */
fun Modifier.prismReveal(
    elapsedMsProvider: () -> Long,
    animated: Boolean,
    delayMs: Long,
    durationMs: Long = 720L,
    rise: Dp = 16.dp,
): Modifier = graphicsLayer {
    val p = WrappedTimeMath.finiteProgress(
        elapsedMsProvider(),
        durationMs,
        WrappedMotionSpec.EditorialEaseOut,
        delayMs = delayMs,
        animated = animated,
    )
    alpha = p
    translationY = (1f - p) * rise.toPx()
}

/** `// 03 : MOST_PLAYED ———— 2026` */
@Composable
fun IndexMark(
    index: Int,
    label: String,
    modifier: Modifier = Modifier,
    trailing: String? = null,
    accent: Color = Prism.Cyan,
    clock: (() -> Long)? = null,
    animated: Boolean = false,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = "// ${index.toString().padStart(2, '0')}",
            style = PrismType.mono.copy(color = accent, fontWeight = FontWeight.Bold),
        )
        Text(text = ":", style = PrismType.mono)
        Text(
            text = label.uppercase().replace(' ', '_'),
            style = PrismType.mono.copy(color = Prism.Ink),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        DrawnHairline(
            clock = clock ?: { 0L },
            animated = animated && clock != null,
            delayMs = 150L,
            modifier = Modifier.weight(1f),
        )
        if (trailing != null) {
            Text(text = trailing.uppercase(), style = PrismType.mono, maxLines = 1)
        }
    }
}

@Composable
fun PrismHairline(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(1.dp)
            .drawWithCache { onDrawBehind { drawRect(Prism.hairFade) } },
    )
}

/** Small `LABEL` over `value` pair in the technical metadata voice. */
@Composable
fun MetaPair(label: String, value: String, modifier: Modifier = Modifier, valueColor: Color = Prism.Ink) {
    androidx.compose.foundation.layout.Column(modifier = modifier) {
        Text(text = label.uppercase(), style = PrismType.mono, maxLines = 1)
        Spacer(Modifier.height(4.dp))
        Text(
            text = value,
            style = PrismType.monoValue.copy(color = valueColor),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun hash01(seed: Int, i: Int): Float {
    var x = seed * 374761393 + i * 668265263
    x = (x xor (x ushr 13)) * 1274126177
    x = x xor (x ushr 16)
    return (x and 0xFFFF) / 65535f
}

/**
 * Miniature audio-spectrum glyph. [level] (0..1) scales the whole envelope so it can carry real
 * weight, like a track's plays relative to the top track; the bar pattern is stable per [seed].
 */
@Composable
fun MiniSpectrum(
    seed: Int,
    modifier: Modifier = Modifier,
    level: Float = 1f,
    bars: Int = 16,
    brush: Brush = Prism.prism,
    elapsedMsProvider: () -> Long = { 0L },
    animated: Boolean = false,
) {
    Canvas(modifier = modifier) {
        val t = elapsedMsProvider()
        val phase = WrappedTimeMath.linearLoopPhase(t, 2_400L, animated = animated) * 2f * PI.toFloat()
        val gap = size.width * 0.35f / bars
        val bw = (size.width - gap * (bars - 1)) / bars
        val lv = level.coerceIn(0.08f, 1f)
        for (i in 0 until bars) {
            val x = i * (bw + gap)
            val env = 0.35f + 0.65f * sin(PI.toFloat() * (i + 0.5f) / bars)
            val wob = if (animated) 0.82f + 0.18f * sin(phase + i * 0.9f + seed) else 1f
            val v = (0.22f + 0.78f * hash01(seed, i)) * env * lv * wob
            val bh = (size.height * v).coerceAtLeast(1.dp.toPx())
            drawLine(
                brush = brush,
                start = Offset(x + bw / 2f, size.height),
                end = Offset(x + bw / 2f, size.height - bh),
                strokeWidth = bw,
                cap = StrokeCap.Butt,
                alpha = 0.55f + 0.45f * v,
            )
        }
    }
}

/** Horizontal metered bar: hairline track with a prismatic fill and a bright leading edge. */
@Composable
fun PrismMeter(
    fraction: Float,
    modifier: Modifier = Modifier,
    height: Dp = 2.dp,
    progress: () -> Float = { 1f },
) {
    Canvas(modifier = modifier.height(height)) {
        drawRect(Color.White.copy(alpha = 0.08f))
        val fw = size.width * fraction.coerceIn(0f, 1f) * progress().coerceIn(0f, 1f)
        if (fw > 0f) {
            drawRect(Brush.horizontalGradient(listOf(Prism.Ultraviolet, Prism.Cyan), endX = fw), size = size.copy(width = fw))
            drawRect(Color.White, topLeft = Offset(fw - 1.dp.toPx(), -height.toPx()), size = size.copy(width = 1.dp.toPx(), height = size.height * 3f))
        }
    }
}

/** Machined pill with a prismatic rim; used for the story's primary actions. */
fun Modifier.prismCapsule(primary: Boolean): Modifier = prismGlass(
    shape = RoundedCornerShape(50),
    glow = if (primary) Prism.Cyan else Prism.Silver,
    emphasis = if (primary) 1.2f else 0.5f,
    cornerTicks = false,
)


/**
 * Editorial mask reveal: the content rises out of its own clipped bounds, like a line of type
 * coming up from under a rule. Clock-driven, so holding the story freezes it mid-rise.
 */
@Composable
fun Rise(
    clock: () -> Long,
    animated: Boolean,
    delayMs: Long,
    modifier: Modifier = Modifier,
    durationMs: Long = 950L,
    content: @Composable () -> Unit,
) {
    Box(modifier = modifier.clipToBounds()) {
        // End padding keeps italic overhangs inside the mask.
        Box(
            Modifier
                .padding(end = 6.dp)
                .graphicsLayer {
                val p = WrappedTimeMath.finiteProgress(clock(), durationMs, PrismEase.Rise, delayMs = delayMs, animated = animated)
                translationY = (1f - p) * size.height * 1.08f
                rotationZ = (1f - p) * 2.5f
                transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 1f)
            },
        ) { content() }
    }
}

object PrismEase {
    /** Long, confident deceleration for type rising out of a mask. */
    val Rise = androidx.compose.animation.core.CubicBezierEasing(0.19f, 1f, 0.22f, 1f)
    /** Light travelling across a surface: quick in, lingering out. */
    val Sheen = androidx.compose.animation.core.CubicBezierEasing(0.45f, 0f, 0.15f, 1f)
}

/**
 * A specular band that sweeps across chrome glyphs only (SrcAtop on an offscreen layer). It runs
 * once after [delayMs], then again every [periodMs] on the ambient clock.
 */
fun Modifier.chromeSheen(
    clock: () -> Long,
    animated: Boolean,
    delayMs: Long = 600L,
    periodMs: Long = 6_500L,
): Modifier = graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        if (!animated) return@drawWithContent
        val t = clock() - delayMs
        if (t < 0L) return@drawWithContent
        val sweepMs = 1_400f
        val local = (t % periodMs).toFloat()
        if (local > sweepMs) return@drawWithContent
        val p = PrismEase.Sheen.transform(local / sweepMs)
        val w = size.width
        val band = maxOf(w * 0.22f, 40.dp.toPx())
        val x = -band * 2f + (w + band * 4f) * p
        drawRect(
            Brush.linearGradient(
                0.0f to Color.Transparent,
                0.42f to Color.White.copy(alpha = 0.0f),
                0.5f to Color.White.copy(alpha = 0.95f),
                0.58f to Prism.Cyan.copy(alpha = 0.35f),
                1.0f to Color.Transparent,
                start = Offset(x - band, 0f),
                end = Offset(x + band, size.height),
            ),
            blendMode = BlendMode.SrcAtop,
        )
    }

/** One pass of light across a glass module as it lands. */
fun Modifier.glassSweep(clock: () -> Long, animated: Boolean, delayMs: Long, durationMs: Long = 1_300L): Modifier =
    drawWithContent {
        drawContent()
        if (!animated) return@drawWithContent
        val p = WrappedTimeMath.finiteProgress(clock(), durationMs, PrismEase.Sheen, delayMs = delayMs, animated = true)
        if (p <= 0f || p >= 1f) return@drawWithContent
        val w = size.width
        val band = w * 0.35f
        val x = -band + (w + band * 2f) * p
        clipRect {
            drawRect(
                Brush.linearGradient(
                    listOf(Color.Transparent, Color.White.copy(alpha = 0.10f * (1f - p * 0.5f)), Color.Transparent),
                    start = Offset(x - band, 0f),
                    end = Offset(x + band * 0.4f, size.height),
                ),
            )
        }
    }

/** Hairline that draws itself in from the left. */
@Composable
fun DrawnHairline(clock: () -> Long, animated: Boolean, delayMs: Long, modifier: Modifier = Modifier, durationMs: Long = 1_100L) {
    Box(
        modifier = modifier
            .height(1.dp)
            .graphicsLayer {
                val p = WrappedTimeMath.finiteProgress(clock(), durationMs, PrismEase.Rise, delayMs = delayMs, animated = animated)
                scaleX = p
                transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0.5f)
            }
            .drawWithCache { onDrawBehind { drawRect(Prism.hairFade) } },
    )
}

@file:OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)

package com.lastwave.app.ui.wrapped.components

import androidx.compose.runtime.ReadOnlyComposable
import com.lastwave.app.ui.skin.SkinCornerShape
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.lastwave.app.R
import com.lastwave.app.ui.wrapped.animation.WrappedTimeMath
import com.lastwave.app.ui.wrapped.data.SlidePalette
import com.lastwave.app.ui.wrapped.theme.LocalWrappedPalette
import kotlin.math.pow

/**
 * Wrapped's Material 3 Expressive kit: playful display type (Bricolage Grotesque, soft wonky
 * Fraunces, rounded Google Sans Flex numerals), expressive shapes, and clock-driven entrances that
 * freeze while the story is held.
 */
object Xp {
    private val families = HashMap<String, FontFamily>()

    private fun variable(res: Int, weight: Int, key: String, vararg axes: FontVariation.Setting): FontFamily =
        families.getOrPut("$res:$weight:$key") {
            FontFamily(
                Font(
                    res,
                    weight = FontWeight(weight),
                    variationSettings = FontVariation.Settings(FontVariation.weight(weight), *axes),
                ),
            )
        }

    private val tightLines = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both)
    private val noPadding = PlatformTextStyle(includeFontPadding = false)

    /** Chunky, quirky headline face for every big moment. */
    fun hero(size: TextUnit, weight: Int = 800, width: Float = 84f): TextStyle = TextStyle(
        fontFamily = variable(R.font.bricolage_grotesque, weight, "w$width", FontVariation.width(width), FontVariation.Setting("opsz", 96f)),
        fontSize = size,
        lineHeight = size * 0.94f,
        letterSpacing = if (size.value >= 40f) (-0.035).em else (-0.015).em,
        lineHeightStyle = tightLines,
        lineBreak = LineBreak.Heading,
        platformStyle = noPadding,
    )

    /** Soft, wonky serif for the emotional lines. */
    fun soft(size: TextUnit, weight: Int = 560): TextStyle = TextStyle(
        fontFamily = variable(
            R.font.fraunces_soft,
            weight,
            "o${size.value.coerceIn(9f, 144f)}",
            FontVariation.Setting("SOFT", 100f),
            FontVariation.Setting("WONK", 1f),
            FontVariation.Setting("opsz", size.value.coerceIn(9f, 144f)),
        ),
        fontSize = size,
        lineHeight = size * 1.12f,
        letterSpacing = (-0.01).em,
        lineBreak = LineBreak.Paragraph,
        platformStyle = noPadding,
    )

    /** Rounded, heavy numerals. */
    fun number(size: TextUnit, weight: Int = 760): TextStyle = TextStyle(
        fontFamily = variable(R.font.google_sans_flex, weight, "o${size.value.coerceIn(6f, 144f)}", FontVariation.Setting("ROND", 100f), FontVariation.Setting("opsz", size.value.coerceIn(6f, 144f))),
        fontSize = size,
        lineHeight = size,
        letterSpacing = (-0.03).em,
        fontFeatureSettings = "tnum, lnum",
        lineHeightStyle = tightLines,
        platformStyle = noPadding,
    )

    private fun sans(size: TextUnit, weight: Int, tracking: TextUnit = 0.sp, lineHeight: TextUnit = size * 1.35f) = TextStyle(
        fontFamily = variable(R.font.google_sans_flex, weight, "o${size.value}", FontVariation.Setting("ROND", 100f), FontVariation.Setting("opsz", size.value)),
        fontSize = size,
        lineHeight = lineHeight,
        letterSpacing = tracking,
        platformStyle = noPadding,
    )

    val title = hero(22.sp, weight = 700, width = 92f).copy(letterSpacing = (-0.01).em, lineHeight = 26.sp)
    val body = sans(16.sp, 450, lineHeight = 23.sp)
    val label = sans(14.sp, 560, tracking = 0.01.em, lineHeight = 18.sp)
    val overline = sans(12.sp, 720, tracking = 0.12.em, lineHeight = 16.sp)

    val Card: Shape @Composable @ReadOnlyComposable get() = SkinCornerShape(28.dp)
    val Tile: Shape @Composable @ReadOnlyComposable get() = SkinCornerShape(24.dp)
    val Art: Shape @Composable @ReadOnlyComposable get() = SkinCornerShape(16.dp)

    /** One expressive shape per rank, so lists read as playful rather than tabular. */
    private val rankPolygons = listOf(
        MaterialShapes.Sunny,
        MaterialShapes.Cookie6Sided,
        MaterialShapes.Clover4Leaf,
        MaterialShapes.Pentagon,
        MaterialShapes.Gem,
    )

    @Composable fun rank(index: Int): Shape = rankPolygons[index.mod(rankPolygons.size)].toShape()
    @Composable fun cookie(): Shape = MaterialShapes.Cookie9Sided.toShape()
    @Composable fun cookie12(): Shape = MaterialShapes.Cookie12Sided.toShape()
    @Composable fun burst(): Shape = MaterialShapes.SoftBurst.toShape()
    @Composable fun flower(): Shape = MaterialShapes.Flower.toShape()
    @Composable fun sunny(): Shape = MaterialShapes.VerySunny.toShape()
}

/** Solid tonal container: the accent for emphasis, else one of the three container tones by [tone]. */
@Composable
fun SlidePalette.container(emphasis: Boolean = false, tone: Int = 0): Color = when {
    emphasis -> accent
    tone.mod(3) == 1 -> stops.second
    tone.mod(3) == 2 -> stops.third
    else -> stops.first
}

@Composable
fun SlidePalette.onContainer(emphasis: Boolean = false): Color = if (emphasis) base else fg

/** easeOutBack: a gentle overshoot that feels like an M3 Expressive spring. */
private fun springOut(t: Float): Float {
    val c1 = 1.45f
    val c3 = c1 + 1f
    val x = t - 1f
    return 1f + c3 * x.pow(3) + c1 * x.pow(2)
}

/** Pops content in on the story clock: rises, scales up past 1 and settles. */
fun Modifier.pop(
    clock: () -> Long,
    animated: Boolean,
    delayMs: Long = 0L,
    durationMs: Long = 720L,
    rise: Dp = 28.dp,
    fromScale: Float = 0.86f,
): Modifier = graphicsLayer {
    val p = WrappedTimeMath.finiteProgress(clock(), durationMs, { it }, delayMs = delayMs, animated = animated)
    val s = springOut(p)
    alpha = (p * 2.2f).coerceIn(0f, 1f)
    translationY = (1f - s) * rise.toPx()
    val scale = fromScale + (1f - fromScale) * s
    scaleX = scale
    scaleY = scale
}

/** Slow continuous spin for expressive shapes; frozen when the story is held. */
fun Modifier.spin(clock: () -> Long, animated: Boolean, periodMs: Long = 24_000L, reverse: Boolean = false): Modifier =
    graphicsLayer {
        val phase = WrappedTimeMath.linearLoopPhase(clock(), periodMs, animated = animated)
        rotationZ = (if (reverse) -360f else 360f) * phase
    }

/** Soft breathing scale for focal shapes. */
fun Modifier.breathe(clock: () -> Long, animated: Boolean, amount: Float = 0.035f, halfCycleMs: Long = 2_600L): Modifier =
    graphicsLayer {
        val phase = WrappedTimeMath.pingPongPhase(clock(), halfCycleMs, animated = animated, idlePhase = 0f)
        val s = 1f + amount * (phase * phase * (3f - 2f * phase))
        scaleX = s
        scaleY = s
    }

/** Slide content column clear of the persistent header and footer. */
@Composable
fun SlideColumn(
    modifier: Modifier = Modifier,
    clearFooter: Boolean = true,
    horizontalAlignment: Alignment.Horizontal = Alignment.Start,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .wrappedHeaderClearance()
            .then(if (clearFooter) Modifier.wrappedFooterClearance() else Modifier)
            .padding(horizontal = 24.dp, vertical = 8.dp),
        horizontalAlignment = horizontalAlignment,
        content = content,
    )
}

/** Rounded tonal tile holding a value over a caption. */
@Composable
fun StatTile(
    caption: String,
    modifier: Modifier = Modifier,
    emphasis: Boolean = false,
    tone: Int = 0,
    value: @Composable (Color) -> Unit,
) {
    val palette = LocalWrappedPalette.current
    val fg = palette.onContainer(emphasis)
    Column(
        modifier = modifier
            .clip(Xp.Tile)
            .background(palette.container(emphasis, tone))
            .padding(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        value(fg)
        Text(caption, style = Xp.label, color = fg.copy(alpha = 0.74f), maxLines = 2)
    }
}

/** Expressive shape filled with a colour, with unrotated content centred on top. */
@Composable
fun ShapeBadge(
    shape: Shape,
    color: Color,
    modifier: Modifier = Modifier,
    shapeModifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit = {},
) {
    Box(modifier, contentAlignment = Alignment.Center) {
        Box(Modifier.matchParentSize().then(shapeModifier).clip(shape).background(color))
        content()
    }
}

/** Sentence-cases copy that arrives in all caps from the data layer. */
fun String.sentenceCase(): String = lowercase().replaceFirstChar { it.titlecase() }

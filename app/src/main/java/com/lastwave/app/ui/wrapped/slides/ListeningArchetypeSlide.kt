package com.lastwave.app.ui.wrapped.slides

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lastwave.app.ui.wrapped.animation.WrappedTimeMath
import com.lastwave.app.ui.wrapped.components.wrappedFooterClearance
import com.lastwave.app.ui.wrapped.data.ArchetypeId
import com.lastwave.app.ui.wrapped.data.ArchetypeVariant
import com.lastwave.app.ui.wrapped.data.WrappedColors
import com.lastwave.app.ui.wrapped.data.WrappedStats
import com.lastwave.app.ui.wrapped.theme.PlayfairDisplayFont
import com.lastwave.app.ui.wrapped.theme.WrappedType
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.max

/**
 * Computes square disc size needed so rotating continuously around (50% X, 44% Y)
 * never exposes unfilled screen corners at any angle.
 */
internal fun computeRotationSafeDiscSidePx(widthPx: Float, heightPx: Float): Float {
    val w = max(widthPx, 320f)
    val h = max(heightPx, 568f)
    val diagonal = hypot(w, h)
    val maxCornerRadius = max(
        hypot(w * 0.5f, h * 0.44f),
        hypot(w * 0.5f, h * 0.56f),
    )
    return ceil(max(diagonal, maxCornerRadius * 2f) * 1.1f)
}

private data class CelestialThemeSpec(
    val ruleColor: Color,
    val eyebrowColor: Color,
    val prefixColor: Color,
    val titleColor: Color,
    val quoteColor: Color,
    val quoteRuleColor: Color,
    val topScrimAlpha: Float,
)

private fun celestialThemeFor(archetype: ArchetypeId): CelestialThemeSpec = when (archetype) {
    ArchetypeId.NIGHT_RIDER -> CelestialThemeSpec(
        ruleColor = WrappedColors.LunarSilver.copy(alpha = 0.60f),
        eyebrowColor = WrappedColors.LunarSilver.copy(alpha = 0.80f),
        prefixColor = WrappedColors.LunarSilver,
        titleColor = WrappedColors.IridescentPlatinum,
        quoteColor = WrappedColors.LunarSilver.copy(alpha = 0.90f),
        quoteRuleColor = WrappedColors.LunarSilver.copy(alpha = 0.35f),
        topScrimAlpha = 0.60f,
    )
    ArchetypeId.SUN_BRINGER -> CelestialThemeSpec(
        ruleColor = WrappedColors.SupernovaChampagne.copy(alpha = 0.60f),
        eyebrowColor = WrappedColors.SupernovaChampagne.copy(alpha = 0.85f),
        prefixColor = WrappedColors.SupernovaChampagne,
        titleColor = WrappedColors.GoldenChampagne,
        quoteColor = WrappedColors.GoldenChampagne.copy(alpha = 0.90f),
        quoteRuleColor = WrappedColors.SupernovaChampagne.copy(alpha = 0.40f),
        topScrimAlpha = 0.55f,
    )
}

@Composable
fun ListeningArchetypeSlide(
    stats: WrappedStats,
    archetype: ArchetypeId,
    ambientAnimated: Boolean = true,
    ambientElapsedMsProvider: () -> Long = { 0L },
    modifier: Modifier = Modifier,
) {
    val variant: ArchetypeVariant = stats.archetypes[archetype] ?: stats.archetypes.getValue(ArchetypeId.NIGHT_RIDER)
    val theme = celestialThemeFor(archetype)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .clipToBounds(),
    ) {
        val density = LocalDensity.current
        val widthPx = with(density) { maxWidth.toPx() }
        val heightPx = with(density) { maxHeight.toPx() }
        val requiredSidePx = computeRotationSafeDiscSidePx(widthPx, heightPx)
        val requiredSideDp = with(density) { requiredSidePx.toDp() }

        // Layer 01: Oversized Rotating Cosmic Disc centered at (50% X, 44% Y) synchronized with pausable clock
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen },
        ) {
            Image(
                painter = painterResource(variant.bgRes),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .requiredSize(requiredSideDp)
                    .graphicsLayer {
                        translationY = -heightPx * 0.06f
                        rotationZ = WrappedTimeMath.linearLoopPhase(
                            ambientElapsedMsProvider(),
                            45_000L,
                            animated = ambientAnimated,
                        ) * 360f
                        alpha = 0.88f
                        blendMode = BlendMode.Screen
                    }
                    .align(Alignment.Center),
            )
        }

        // Layer 02: Stationary Liquid Horizon & Water Reflection
        Image(
            painter = painterResource(variant.horizonRes),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )

        // Layer 03: Stationary Extracted Celestial Sculpture & Orbital Rings
        Image(
            painter = painterResource(variant.foregroundRes),
            contentDescription = "${variant.prefix} ${variant.title} celestial sculpture",
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )

        // Layer 04: Static Readability Scrim
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.00f to WrappedColors.LunarObsidian.copy(alpha = theme.topScrimAlpha),
                        0.45f to Color.Transparent,
                        1.00f to WrappedColors.LunarObsidian.copy(alpha = 0.92f),
                    ),
                ),
        )

        // Layer 05: Stationary Editorial Typography
        Column(
            modifier = Modifier
                .fillMaxSize()
                .wrappedFooterClearance()
                .padding(horizontal = 24.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.Bottom,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .width(24.dp)
                            .height(1.dp)
                            .background(theme.ruleColor),
                    )
                    Text(
                        text = if (stats.isRealData) {
                            "${variant.archetypeNumber.uppercase()} · PREVIEW SAMPLE"
                        } else {
                            variant.archetypeNumber.uppercase()
                        },
                        style = WrappedType.monoSm.copy(letterSpacing = 1.8.sp),
                        color = theme.eyebrowColor,
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = variant.prefix,
                        style = androidx.compose.ui.text.TextStyle(
                            fontFamily = PlayfairDisplayFont,
                            fontStyle = FontStyle.Italic,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 30.sp,
                            lineHeight = 34.sp,
                        ),
                        color = theme.prefixColor,
                    )
                    Text(
                        text = variant.title,
                        style = androidx.compose.ui.text.TextStyle(
                            fontFamily = PlayfairDisplayFont,
                            fontWeight = FontWeight.Bold,
                            fontSize = 48.sp,
                            lineHeight = 52.sp,
                            letterSpacing = (-1.4).sp,
                        ),
                        color = theme.titleColor,
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .width(2.dp)
                            .height(44.dp)
                            .background(theme.quoteRuleColor),
                    )
                    Text(
                        text = variant.quote,
                        style = WrappedType.bodyLg,
                        color = theme.quoteColor,
                    )
                }
            }
        }
    }
}

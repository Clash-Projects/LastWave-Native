package com.lastwave.app.ui.player

import android.os.Build
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

@Composable
internal fun KaraokeVocal(
    vocal: StagedVocal,
    lit: Boolean,
    currentPositionMs: () -> Long,
    style: TextStyle,
    textAlign: TextAlign,
    emphasis: Float,
    glow: Boolean,
    modifier: Modifier = Modifier,
    textColorOverride: Color? = null,
    themeSpec: LyricsThemeSpec? = null,
    activation: () -> Float = { if (lit) 1f else 0f },
    completionMs: Long? = null,
    motionScale: Float = 1f,
) {
    val playerForeground = LocalPlayerForeground.current
    // The bundled Latin font's fallback does not honour bold in Hindi/CJK/Arabic.
    val resolvedStyle = remember(style, vocal.text, themeSpec) {
        if (themeSpec?.fontFamily == null && vocal.text.hasNonLatinScript()) style.copy(fontFamily = FontFamily.Default) else style
    }
    val direction = if (vocal.isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr
    CompositionLocalProvider(LocalLayoutDirection provides direction) {
        if (vocal.isWordSynced) {
            // Keep the same shaped text before, during and after focus changes.
            KaraokeFillText(vocal, currentPositionMs, resolvedStyle, textAlign, emphasis, glow, modifier, themeSpec, activation, completionMs, motionScale)
        } else {
            val drawStyle = remember(resolvedStyle, themeSpec) {
                resolvedStyle.copy(
                    fontFamily = themeSpec?.fontFamily ?: resolvedStyle.fontFamily,
                    fontWeight = themeSpec?.activeFontWeight ?: resolvedStyle.fontWeight,
                    shadow = null,
                )
            }
            val color = textColorOverride ?: playerForeground.copy(alpha = emphasis)
            val dimColor = remember(color) { color.copy(alpha = color.alpha * 0.45f) }
            val wipeColors = remember(color, dimColor) { listOf(color, dimColor) }
            val drawCache = remember(wipeColors) {
                object {
                    var lastEdge = Float.NaN
                    var lastHeight = Float.NaN
                    var lastBrush: Brush? = null
                    var lastBloomStep = -1
                    var lastShadow: Shadow = Shadow.None
                }
            }
            val endMs = completionMs ?: vocal.endMs ?: (vocal.startMs + 4_000L)
            var lineLayout by remember(vocal, drawStyle) { mutableStateOf<TextLayoutResult?>(null) }
            Text(
                text = vocal.text,
                style = drawStyle,
                color = dimColor,
                textAlign = textAlign,
                onTextLayout = { if (lineLayout != it) lineLayout = it },
                modifier = modifier.fillMaxWidth().graphicsLayer {
                    alpha = LYRIC_IDLE_TEXT_ALPHA + (1f - LYRIC_IDLE_TEXT_ALPHA) * activation()
                }.drawWithContent {
                    val measured = lineLayout
                    val position = currentPositionMs()
                    // Future rows start at the wipe's dim baseline; focus must not pre-light them.
                    if (measured == null || position < vocal.startMs) {
                        drawContent()
                    } else {
                        val duration = endMs - vocal.startMs
                        val progress = if (duration <= 0L) 1f else
                            ((position - vocal.startMs).toDouble() / duration).toFloat().coerceIn(0f, 1f)
                        val height = measured.size.height.toFloat()
                        val edge = (progress * 1.2f - 0.2f) * height
                        val brush = drawCache.lastBrush.takeIf {
                            it != null && drawCache.lastEdge == edge && drawCache.lastHeight == height
                        } ?: Brush.verticalGradient(
                            colors = wipeColors,
                            startY = edge,
                            endY = edge + (height * 0.2f).coerceAtLeast(1f),
                        ).also {
                            drawCache.lastEdge = edge
                            drawCache.lastHeight = height
                            drawCache.lastBrush = it
                        }
                        val bloom = if (glow) lineSyncedGlow(progress) else 0f
                        val bloomStep = (bloom * 50f).toInt()
                        val shadow = if (bloom <= 0.01f) {
                            Shadow.None
                        } else if (bloomStep == drawCache.lastBloomStep) {
                            drawCache.lastShadow
                        } else {
                            Shadow(
                                color = color.copy(alpha = color.alpha * 0.35f * bloom),
                                offset = Offset.Zero,
                                blurRadius = (4f + 2f * bloom).dp.toPx(),
                            ).also {
                                drawCache.lastBloomStep = bloomStep
                                drawCache.lastShadow = it
                            }
                        }
                        // Repaint the same shaped layout: a second bright layer would hide the descending fill.
                        drawText(
                            textLayoutResult = measured,
                            alpha = 1f,
                            brush = brush,
                            shadow = shadow,
                        )
                    }
                },
            )
        }
    }
}

private fun lineSyncedGlow(progress: Float): Float = when {
    progress < 0.15f -> progress / 0.15f
    progress < 0.6f -> 1f
    else -> ((1f - progress) / 0.4f).coerceAtLeast(0f)
}

@Composable
internal fun KaraokeFillText(
    vocal: StagedVocal,
    currentPositionMs: () -> Long,
    style: TextStyle,
    textAlign: TextAlign,
    emphasis: Float,
    glow: Boolean,
    modifier: Modifier = Modifier,
    themeSpec: LyricsThemeSpec? = null,
    activation: () -> Float = { 1f },
    completionMs: Long? = null,
    motionScale: Float = 1f,
) {
    val foreground = LocalPlayerForeground.current
    val fillStyle = remember(style, themeSpec) {
        style.copy(
            fontWeight = themeSpec?.activeFontWeight ?: style.fontWeight ?: FontWeight.Bold,
            fontFamily = themeSpec?.fontFamily ?: style.fontFamily,
            shadow = null,
        )
    }
    val baseStyle = remember(fillStyle, themeSpec) {
        if (themeSpec?.inactiveTextDropShadow == true) {
            fillStyle.copy(shadow = Shadow(Color.Black.copy(alpha = 0.15f), Offset(0f, 3f), 5f))
        } else fillStyle
    }
    var layout by remember(vocal, fillStyle) { mutableStateOf<TextLayoutResult?>(null) }
    val wave = remember(vocal, layout, themeSpec, completionMs, motionScale) {
        layout?.let { LyricsLetterWave(vocal, it, smoothMotion = themeSpec == null, endMs = completionMs, motionScale = motionScale) }
    }
    val drawActivation = remember(wave, themeSpec, activation, currentPositionMs) {
        if (themeSpec == null) {
            { wave?.activation(currentPositionMs(), activation()) ?: activation() }
        } else activation
    }
    val persistentGlow = themeSpec == null
    val baseAlpha = themeSpec?.futureWordAlpha ?: LYRIC_LIT_BASE_ALPHA
    val baseColor = if (themeSpec?.activeLineProgressFill == true) themeSpec.themeAccentColor ?: foreground else foreground
    val outerGlow = glow && (themeSpec == null || themeSpec.activeLineGlowRadiusPx > 0f)
    val innerGlow = glow && (themeSpec == null || themeSpec.glowActiveWord || themeSpec.selectiveLongWordGlow)
    val density = LocalDensity.current
    val outerRadius = with(density) { themeSpec?.activeLineGlowRadiusPx?.toDp() ?: LYRIC_GLOW_RADIUS }
    val glowColor = if (themeSpec?.useAccentForWordGlow == true) themeSpec.themeAccentColor ?: foreground else foreground

    Box(modifier) {
        if (outerGlow || innerGlow) {
            // Wave halos share the highlight fill so every sung letter stays lit until the line fades.
            if (outerGlow) {
                LyricLetterGlow(vocal, wave, currentPositionMs, fillStyle, textAlign, glowColor,
                    outerRadius, (if (persistentGlow) 0.58f else LYRIC_GLOW_ALPHA) * emphasis, drawActivation, persistentGlow)
            }
            if (innerGlow) {
                val radius = with(density) { ((themeSpec?.wordGlowRadiusPx ?: (12f * 1.1f)) * 0.28f).toDp() }
                LyricLetterGlow(vocal, wave, currentPositionMs, fillStyle, textAlign, glowColor,
                    radius, (themeSpec?.activeWordGlowAlpha ?: 0.74f) * emphasis, drawActivation, persistentGlow)
            }
        }
        Text(
            text = vocal.text,
            style = baseStyle,
            color = baseColor.copy(alpha = emphasis),
            textAlign = textAlign,
            onTextLayout = { if (layout != it) layout = it },
            modifier = Modifier.fillMaxWidth().graphicsLayer {
                alpha = LYRIC_IDLE_TEXT_ALPHA + (baseAlpha - LYRIC_IDLE_TEXT_ALPHA) * drawActivation()
            }.drawWithContent {
                val strength = drawActivation()
                if (strength <= 0f) drawContent()
                else wave?.draw(this, currentPositionMs(), LYRIC_LIFT.toPx(), strength = strength) ?: drawContent()
            },
        )
        Text(
            text = vocal.text,
            style = fillStyle,
            color = foreground.copy(alpha = emphasis),
            textAlign = textAlign,
            modifier = Modifier.fillMaxWidth().clearAndSetSemantics { }.graphicsLayer {
                alpha = drawActivation()
            }.drawWithContent {
                val strength = drawActivation()
                if (strength > 0f) wave?.draw(this, currentPositionMs(), LYRIC_LIFT.toPx(), highlightOnly = true, strength = strength)
            },
        )
    }
}

@Composable
private fun LyricLetterGlow(
    vocal: StagedVocal,
    wave: LyricsLetterWave?,
    currentPositionMs: () -> Long,
    style: TextStyle,
    textAlign: TextAlign,
    color: Color,
    radius: androidx.compose.ui.unit.Dp,
    alpha: Float,
    activation: () -> Float,
    persistentGlow: Boolean = false,
) {
    val supportsBlur = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val shadowRadius = with(LocalDensity.current) { radius.toPx() }
    val glowStyle = remember(style, supportsBlur, color, shadowRadius, alpha) {
        if (supportsBlur) style else style.copy(shadow = Shadow(color.copy(alpha = alpha), Offset.Zero, shadowRadius))
    }
    // Same blur Modifier.blur(radius, Unbounded) applied, but only while the glow draws: idle rows
    // draw nothing here, yet an always-on effect still cost every visible row its blur passes.
    val blurEffect = remember(shadowRadius) {
        if (shadowRadius > 0f) BlurEffect(shadowRadius, shadowRadius, TileMode.Decal) else null
    }
    Text(
        text = vocal.text,
        style = glowStyle,
        color = if (supportsBlur) color.copy(alpha = alpha) else Color.Transparent,
        textAlign = textAlign,
        modifier = Modifier.fillMaxWidth().clearAndSetSemantics { }
            .graphicsLayer {
                val strength = activation()
                renderEffect = if (strength > 0f) blurEffect else null
                if (persistentGlow) this.alpha = strength
            }
            .drawWithContent {
                val strength = activation()
                if (strength > 0f) {
                    if (persistentGlow && !vocal.isWordSynced) drawContent()
                    else wave?.draw(this, currentPositionMs(), LYRIC_LIFT.toPx(),
                        glowOnly = !persistentGlow, highlightOnly = persistentGlow, strength = strength)
                }
            },
    )
}

private fun String.hasNonLatinScript(): Boolean = any {
    when (Character.UnicodeScript.of(it.code)) {
        Character.UnicodeScript.LATIN, Character.UnicodeScript.COMMON, Character.UnicodeScript.INHERITED,
        Character.UnicodeScript.CYRILLIC, Character.UnicodeScript.GREEK -> false
        else -> true
    }
}

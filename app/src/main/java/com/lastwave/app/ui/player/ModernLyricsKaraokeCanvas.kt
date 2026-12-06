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
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection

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
            KaraokeFillText(vocal, currentPositionMs, resolvedStyle, textAlign, emphasis, glow, modifier, themeSpec, activation, completionMs)
        } else {
            val drawStyle = remember(resolvedStyle, themeSpec) {
                resolvedStyle.copy(
                    fontFamily = themeSpec?.fontFamily ?: resolvedStyle.fontFamily,
                    fontWeight = themeSpec?.activeFontWeight ?: resolvedStyle.fontWeight,
                )
            }
            val color = textColorOverride ?: playerForeground.copy(alpha = emphasis)
            val endMs = completionMs ?: vocal.endMs ?: (vocal.startMs + 1_200L)
            Box(modifier) {
                Text(
                    text = vocal.text,
                    style = drawStyle,
                    color = color,
                    textAlign = textAlign,
                    modifier = Modifier.fillMaxWidth().graphicsLayer { alpha = LYRIC_IDLE_TEXT_ALPHA },
                )
                Box(Modifier.fillMaxWidth().lineSyncedReveal(vocal.startMs, endMs, currentPositionMs)) {
                    if (themeSpec == null && glow) {
                        val glowColor = textColorOverride ?: playerForeground
                        val innerRadius = with(LocalDensity.current) { (12f * 0.28f * 1.1f).toDp() }
                        LyricLetterGlow(vocal, null, currentPositionMs, drawStyle, textAlign, glowColor,
                            LYRIC_GLOW_RADIUS, 0.58f * emphasis, activation, persistentGlow = true)
                        LyricLetterGlow(vocal, null, currentPositionMs, drawStyle, textAlign, glowColor,
                            innerRadius, 0.74f * emphasis, activation, persistentGlow = true)
                    }
                    Text(
                        text = vocal.text,
                        style = drawStyle,
                        color = color,
                        textAlign = textAlign,
                        modifier = Modifier.fillMaxWidth().clearAndSetSemantics { }.graphicsLayer { alpha = activation() },
                    )
                }
            }
        }
    }
}

// Mask the shaped run instead of slicing glyphs, preserving joins in Indic and Arabic text.
private fun Modifier.lineSyncedReveal(startMs: Long, endMs: Long, positionMs: () -> Long): Modifier =
    drawWithContent {
        val progress = lyricSmoothStep(((positionMs() - startMs).toDouble() / (endMs - startMs).coerceAtLeast(1L)).toFloat())
        if (progress >= 1f) drawContent()
        else if (progress > 0f) {
            val feather = (size.height * 0.3f).coerceAtLeast(1f)
            val edge = (size.height + feather) * progress - feather
            val pad = LYRIC_GLOW_RADIUS.toPx() * 2f
            val canvas = drawContext.canvas.nativeCanvas
            val checkpoint = canvas.saveLayer(-pad, -pad, size.width + pad, size.height + pad, null)
            drawContent()
            drawRect(
                brush = Brush.verticalGradient(listOf(Color.White, Color.Transparent), edge, edge + feather),
                topLeft = Offset(-pad, -pad),
                size = Size(size.width + pad * 2f, size.height + pad * 2f),
                blendMode = BlendMode.DstIn,
            )
            canvas.restoreToCount(checkpoint)
        }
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
    val wave = remember(vocal, layout, themeSpec, completionMs) {
        layout?.let { LyricsLetterWave(vocal, it, smoothMotion = themeSpec == null, endMs = completionMs) }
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
    Text(
        text = vocal.text,
        style = glowStyle,
        color = if (supportsBlur) color.copy(alpha = alpha) else Color.Transparent,
        textAlign = textAlign,
        modifier = Modifier.fillMaxWidth().clearAndSetSemantics { }
            .blur(radius, BlurredEdgeTreatment.Unbounded)
            .then(if (persistentGlow) Modifier.graphicsLayer { this.alpha = activation() } else Modifier)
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

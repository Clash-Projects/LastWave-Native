@file:OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)

package com.lastwave.app.ui.theme

import com.lastwave.app.ui.skin.withFontFamily
import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.lastwave.app.R
import com.lastwave.app.data.local.AppFont

/**
 * Google Sans Flex, bundled as a real variable font (res/font/google_sans_flex.ttf)
 * rather than looked up by device font name — every device gets the same
 * look now, not just ones that happen to ship it as a system font.
 *
 * The file exposes 6 axes (checked via fonttools): wght 1-1000 (default
 * 400), wdth 25-151 (default 100), opsz 6-144 (default 18), ROND 0-100,
 * GRAD 0-100, slnt -10-0. Each text style below dials in its own
 * wght/wdth/ROND/opsz combination instead of reusing one instance for the
 * whole type scale - headlines lean heavier, a touch wider, and rounder
 * (a confident, friendly "premium app" mark), body text stays close to the
 * font's own default (readable, unobtrusive), and labels/buttons pick up
 * extra roundness so pill-shaped chips and the text inside them read as
 * one continuous shape language instead of a sharp glyph inside a soft
 * container. Optical size is set per style to that style's own
 * approximate font size, exactly what opsz exists for.
 */
internal fun gsFlex(
    weight: Float,
    width: Float = 100f,
    round: Float = 0f,
    opticalSize: Float,
    grade: Float = 0f,
): FontFamily = FontFamily(
    Font(
        R.font.google_sans_flex,
        weight = when {
            weight >= 700f -> FontWeight.Bold
            weight >= 600f -> FontWeight.SemiBold
            weight >= 500f -> FontWeight.Medium
            else -> FontWeight.Normal
        },
        variationSettings = FontVariation.Settings(
            FontVariation.weight(weight.toInt().coerceIn(1, 1000)),
            FontVariation.width(width),
            FontVariation.Setting("ROND", round),
            FontVariation.Setting("opsz", opticalSize),
            FontVariation.Setting("GRAD", grade),
        ),
    ),
)

/**
 * Lyrics type. Asking a single-weight family for Bold only made Android fake
 * the weight from the 440 body cut, which rendered thin and soft. These are
 * real instances of the variable font: a heavy display cut with square
 * terminals (ROND 0) and a large optical size for the lead lines, close to
 * the bold lyric type Apple Music uses, plus matching backing / sub-line cuts.
 */
/**
 * Settings "Use Bold Font": how much heavier (on the 1-1000 wght axis) every
 * app-font cut is drawn. The axis value, not the requested FontWeight, is what
 * sets the stroke here, so this is the knob that actually thickens the text.
 */
const val BOLD_FONT_BOOST = 120f

private fun lyricsFamilyWithWeights(
    boldWeight: Float,
    extraBoldWeight: Float,
    width: Float = 100f,
    opticalSize: Float,
): FontFamily = FontFamily(
    Font(
        R.font.google_sans_flex,
        weight = FontWeight.Normal,
        variationSettings = FontVariation.Settings(
            FontVariation.weight((boldWeight - 200f).toInt().coerceIn(1, 1000)),
            FontVariation.width(width),
            FontVariation.Setting("ROND", 0f),
            FontVariation.Setting("opsz", opticalSize),
        ),
    ),
    Font(
        R.font.google_sans_flex,
        weight = FontWeight.SemiBold,
        variationSettings = FontVariation.Settings(
            FontVariation.weight((boldWeight - 80f).toInt().coerceIn(1, 1000)),
            FontVariation.width(width),
            FontVariation.Setting("ROND", 0f),
            FontVariation.Setting("opsz", opticalSize),
        ),
    ),
    Font(
        R.font.google_sans_flex,
        weight = FontWeight.Bold,
        variationSettings = FontVariation.Settings(
            FontVariation.weight(boldWeight.toInt().coerceIn(1, 1000)),
            FontVariation.width(width),
            FontVariation.Setting("ROND", 0f),
            FontVariation.Setting("opsz", opticalSize),
        ),
    ),
    Font(
        R.font.google_sans_flex,
        weight = FontWeight.ExtraBold,
        variationSettings = FontVariation.Settings(
            FontVariation.weight(extraBoldWeight.toInt().coerceIn(1, 1000)),
            FontVariation.width(width),
            FontVariation.Setting("ROND", 0f),
            FontVariation.Setting("opsz", opticalSize),
        ),
    ),
    Font(
        R.font.google_sans_flex,
        weight = FontWeight.Black,
        variationSettings = FontVariation.Settings(
            FontVariation.weight((extraBoldWeight + 50f).toInt().coerceIn(1, 1000)),
            FontVariation.width(width),
            FontVariation.Setting("ROND", 0f),
            FontVariation.Setting("opsz", opticalSize),
        ),
    ),
)

private val LyricsLeadFontFamily: FontFamily = lyricsFamilyWithWeights(boldWeight = 760f, extraBoldWeight = 850f, width = 100f, opticalSize = 40f)
private val LyricsBackingFontFamily: FontFamily = lyricsFamilyWithWeights(boldWeight = 700f, extraBoldWeight = 780f, width = 100f, opticalSize = 24f)
private val LyricsSubLineFontFamily: FontFamily = gsFlex(weight = 560f, width = 100f, round = 0f, opticalSize = 16f)
private val LyricsLeadBoldFontFamily: FontFamily = lyricsFamilyWithWeights(
    boldWeight = (760f + BOLD_FONT_BOOST).coerceAtMost(1000f),
    extraBoldWeight = (850f + BOLD_FONT_BOOST).coerceAtMost(1000f),
    width = 100f,
    opticalSize = 40f,
)
private val LyricsBackingBoldFontFamily: FontFamily = lyricsFamilyWithWeights(
    boldWeight = (700f + BOLD_FONT_BOOST).coerceAtMost(1000f),
    extraBoldWeight = (780f + BOLD_FONT_BOOST).coerceAtMost(1000f),
    width = 100f,
    opticalSize = 24f,
)
private val LyricsSubLineBoldFontFamily: FontFamily = gsFlex(weight = (560f + BOLD_FONT_BOOST).coerceAtMost(1000f), width = 100f, round = 0f, opticalSize = 16f)

fun lyricsLeadFontFamily(bold: Boolean, appFont: AppFont = AppFont.GOOGLE_SANS_FLEX): FontFamily =
    when (appFont) {
        AppFont.IOS_STYLE -> iosBodyFamily(bold)
        AppFont.GOOGLE_SANS_FLEX -> if (bold) LyricsLeadBoldFontFamily else LyricsLeadFontFamily
        AppFont.SYSTEM -> FontFamily.Default
        else -> customFontFamily(appFont, if (bold) BOLD_FONT_BOOST else 0f)
    }

fun lyricsBackingFontFamily(bold: Boolean, appFont: AppFont = AppFont.GOOGLE_SANS_FLEX): FontFamily =
    when (appFont) {
        AppFont.IOS_STYLE -> iosBodyFamily(bold)
        AppFont.GOOGLE_SANS_FLEX -> if (bold) LyricsBackingBoldFontFamily else LyricsBackingFontFamily
        AppFont.SYSTEM -> FontFamily.Default
        else -> customFontFamily(appFont, if (bold) BOLD_FONT_BOOST else 0f)
    }

fun lyricsSubLineFontFamily(bold: Boolean, appFont: AppFont = AppFont.GOOGLE_SANS_FLEX): FontFamily =
    when (appFont) {
        AppFont.IOS_STYLE -> iosBodyFamily(bold)
        AppFont.GOOGLE_SANS_FLEX -> if (bold) LyricsSubLineBoldFontFamily else LyricsSubLineFontFamily
        AppFont.SYSTEM -> FontFamily.Default
        else -> customFontFamily(appFont, if (bold) BOLD_FONT_BOOST else 0f)
    }

// Google Sans Flex tuned with expressive roundness (ROND=100 for display/headline/title,
// ROND=55 for body/label) and clean M3 Expressive sizing, plus optional bold-font boost.
private val BaseM3Typography = Typography()

private fun lastWaveTypography(boost: Float) = Typography(
    displayLarge = BaseM3Typography.displayLarge.copy(
        fontFamily = gsFlex(weight = (700f + boost).coerceAtMost(1000f), width = 100f, round = 100f, opticalSize = 57f),
        fontWeight = if (boost > 0f) FontWeight.ExtraBold else FontWeight.Bold,
        letterSpacing = (-1.0).sp,
    ),
    displayMedium = BaseM3Typography.displayMedium.copy(
        fontFamily = gsFlex(weight = (700f + boost).coerceAtMost(1000f), width = 100f, round = 100f, opticalSize = 45f),
        fontWeight = if (boost > 0f) FontWeight.ExtraBold else FontWeight.Bold,
        letterSpacing = (-0.75).sp,
    ),
    displaySmall = BaseM3Typography.displaySmall.copy(
        fontFamily = gsFlex(weight = (700f + boost).coerceAtMost(1000f), width = 100f, round = 100f, opticalSize = 36f),
        fontWeight = if (boost > 0f) FontWeight.ExtraBold else FontWeight.Bold,
        letterSpacing = (-0.5).sp,
    ),
    headlineLarge = BaseM3Typography.headlineLarge.copy(
        fontFamily = gsFlex(weight = (700f + boost).coerceAtMost(1000f), width = 100f, round = 100f, opticalSize = 32f),
        fontWeight = if (boost > 0f) FontWeight.ExtraBold else FontWeight.Bold,
        letterSpacing = (-0.5).sp,
        lineHeight = 38.sp,
    ),
    headlineMedium = BaseM3Typography.headlineMedium.copy(
        fontFamily = gsFlex(weight = (600f + boost).coerceAtMost(1000f), width = 100f, round = 100f, opticalSize = 28f),
        fontWeight = if (boost > 0f) FontWeight.Bold else FontWeight.SemiBold,
        letterSpacing = (-0.25).sp,
    ),
    headlineSmall = BaseM3Typography.headlineSmall.copy(
        fontFamily = gsFlex(weight = (600f + boost).coerceAtMost(1000f), width = 100f, round = 100f, opticalSize = 24f),
        fontWeight = if (boost > 0f) FontWeight.Bold else FontWeight.SemiBold,
    ),
    titleLarge = BaseM3Typography.titleLarge.copy(
        fontFamily = gsFlex(weight = (700f + boost).coerceAtMost(1000f), width = 100f, round = 100f, opticalSize = 22f),
        fontWeight = if (boost > 0f) FontWeight.ExtraBold else FontWeight.Bold,
        letterSpacing = (-0.2).sp,
    ),
    titleMedium = BaseM3Typography.titleMedium.copy(
        fontFamily = gsFlex(weight = (600f + boost).coerceAtMost(1000f), width = 100f, round = 100f, opticalSize = 16f),
        fontWeight = if (boost > 0f) FontWeight.Bold else FontWeight.SemiBold,
    ),
    titleSmall = BaseM3Typography.titleSmall.copy(
        fontFamily = gsFlex(weight = (600f + boost).coerceAtMost(1000f), width = 100f, round = 55f, opticalSize = 14f),
        fontWeight = if (boost > 0f) FontWeight.Bold else FontWeight.SemiBold,
    ),
    bodyLarge = BaseM3Typography.bodyLarge.copy(
        fontFamily = gsFlex(weight = (400f + boost).coerceAtMost(1000f), width = 100f, round = 55f, opticalSize = 16f),
        fontWeight = if (boost > 0f) FontWeight.Medium else FontWeight.Normal,
    ),
    bodyMedium = BaseM3Typography.bodyMedium.copy(
        fontFamily = gsFlex(weight = (400f + boost).coerceAtMost(1000f), width = 100f, round = 55f, opticalSize = 15f),
        fontWeight = if (boost > 0f) FontWeight.Medium else FontWeight.Normal,
    ),
    bodySmall = BaseM3Typography.bodySmall.copy(
        fontFamily = gsFlex(weight = (400f + boost).coerceAtMost(1000f), width = 100f, round = 55f, opticalSize = 13f),
        fontWeight = if (boost > 0f) FontWeight.Medium else FontWeight.Normal,
    ),
    labelLarge = BaseM3Typography.labelLarge.copy(
        fontFamily = gsFlex(weight = (600f + boost).coerceAtMost(1000f), width = 100f, round = 55f, opticalSize = 14f),
        fontWeight = if (boost > 0f) FontWeight.Bold else FontWeight.SemiBold,
    ),
    labelMedium = BaseM3Typography.labelMedium.copy(
        fontFamily = gsFlex(weight = (600f + boost).coerceAtMost(1000f), width = 100f, round = 55f, opticalSize = 12f),
        fontWeight = if (boost > 0f) FontWeight.Bold else FontWeight.SemiBold,
    ),
    labelSmall = BaseM3Typography.labelSmall.copy(
        fontFamily = gsFlex(weight = (500f + boost).coerceAtMost(1000f), width = 100f, round = 55f, opticalSize = 11f),
        fontWeight = if (boost > 0f) FontWeight.Bold else FontWeight.Medium,
    ),
)

const val REGULAR_FONT_TRIM = 0f
val LastWaveTypography = lastWaveTypography(REGULAR_FONT_TRIM)
val LastWaveBoldTypography = lastWaveTypography(BOLD_FONT_BOOST)

/**
 * Aliased typography maintaining backward compatibility so both bold and regular states
 * accurately preserve the authentic typography architecture from the initial release (tag 2.0).
 */
val LastWaveThinTypography = LastWaveTypography

/**
 * The "Use Application Font" toggle's off-state: plain platform default
 * (FontFamily.Default), same sizes/weights as [LastWaveTypography] so
 * turning the toggle off changes ONLY the typeface, not the whole scale.
 */
val SystemTypography = Typography(
    displayLarge = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Normal, fontSize = 57.sp, lineHeight = 64.sp),
    displayMedium = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Normal, fontSize = 45.sp, lineHeight = 52.sp),
    displaySmall = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Normal, fontSize = 36.sp, lineHeight = 44.sp),
    headlineLarge = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Bold, fontSize = 32.sp, lineHeight = 40.sp),
    headlineMedium = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Bold, fontSize = 28.sp, lineHeight = 36.sp),
    headlineSmall = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.SemiBold, fontSize = 24.sp, lineHeight = 32.sp),
    titleLarge = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Medium, fontSize = 22.sp, lineHeight = 28.sp),
    titleMedium = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Medium, fontSize = 16.sp, lineHeight = 24.sp),
    titleSmall = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 20.sp),
    bodyLarge = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Normal, fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Normal, fontSize = 15.sp, lineHeight = 22.sp),
    bodySmall = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Normal, fontSize = 13.sp, lineHeight = 18.sp),
    labelLarge = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp),
    labelMedium = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp),
    labelSmall = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Medium, fontSize = 11.sp, lineHeight = 16.sp),
)

/**
 * The "Use Application Font" off-state when "Use Bold Font" is enabled:
 * thickens the platform default font family across all Material 3 tiers.
 */
val SystemBoldTypography = Typography(
    displayLarge = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Bold, fontSize = 57.sp, lineHeight = 64.sp),
    displayMedium = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Bold, fontSize = 45.sp, lineHeight = 52.sp),
    displaySmall = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Bold, fontSize = 36.sp, lineHeight = 44.sp),
    headlineLarge = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.ExtraBold, fontSize = 32.sp, lineHeight = 40.sp),
    headlineMedium = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.ExtraBold, fontSize = 28.sp, lineHeight = 36.sp),
    headlineSmall = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Bold, fontSize = 24.sp, lineHeight = 32.sp),
    titleLarge = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Bold, fontSize = 22.sp, lineHeight = 28.sp),
    titleMedium = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Bold, fontSize = 16.sp, lineHeight = 24.sp),
    titleSmall = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp),
    bodyLarge = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Medium, fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Medium, fontSize = 15.sp, lineHeight = 22.sp),
    bodySmall = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Medium, fontSize = 13.sp, lineHeight = 18.sp),
    labelLarge = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Bold, fontSize = 14.sp, lineHeight = 20.sp),
    labelMedium = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Bold, fontSize = 12.sp, lineHeight = 16.sp),
    labelSmall = TextStyle(fontFamily = FontFamily.Default, fontWeight = FontWeight.Bold, fontSize = 11.sp, lineHeight = 16.sp),
)

// ── Curated custom app fonts (Settings → Appearance → App Font) ──────────────

private data class VariableFontSpec(
    val resId: Int,
    val minWeight: Int,
    val maxWeight: Int,
    val minOpsz: Float = 0f,
    val maxOpsz: Float = 0f,
) {
    val hasOpsz: Boolean get() = maxOpsz > 0f
}

private val VariableSpecs: Map<AppFont, VariableFontSpec> = mapOf(
    AppFont.INTER to VariableFontSpec(R.font.inter, 100, 900, 14f, 32f),
    AppFont.PLUS_JAKARTA_SANS to VariableFontSpec(R.font.plus_jakarta_sans, 200, 800),
    AppFont.DM_SANS to VariableFontSpec(R.font.dm_sans, 100, 1000, 9f, 40f),
    AppFont.MANROPE to VariableFontSpec(R.font.manrope, 200, 800),
    AppFont.OUTFIT to VariableFontSpec(R.font.outfit, 100, 900),
    AppFont.SPACE_GROTESK to VariableFontSpec(R.font.space_grotesk, 300, 700),
    AppFont.RED_HAT_DISPLAY to VariableFontSpec(R.font.red_hat_display, 300, 900),
    AppFont.RUBIK to VariableFontSpec(R.font.rubik, 300, 900),
    AppFont.WORK_SANS to VariableFontSpec(R.font.work_sans, 100, 900),
    AppFont.IBM_PLEX_SANS to VariableFontSpec(R.font.ibm_plex_sans, 100, 700),
    AppFont.MONTSERRAT to VariableFontSpec(R.font.montserrat, 100, 900),
    AppFont.NUNITO to VariableFontSpec(R.font.nunito, 200, 1000),
    AppFont.QUICKSAND to VariableFontSpec(R.font.quicksand, 300, 700),
    AppFont.BRICOLAGE_GROTESQUE to VariableFontSpec(R.font.bricolage_grotesque, 200, 800, 12f, 96f),
    AppFont.FRAUNCES to VariableFontSpec(R.font.fraunces_soft, 100, 900, 9f, 144f),
)

private val RalewayAppFamily: FontFamily by lazy {
    FontFamily(
        Font(R.font.raleway_400_normal, FontWeight.Normal),
        Font(R.font.raleway_500_normal, FontWeight.Medium),
        Font(R.font.raleway_600_normal, FontWeight.SemiBold),
        Font(R.font.raleway_700_normal, FontWeight.Bold),
    )
}

private val PlayfairDisplayAppFamily: FontFamily by lazy {
    FontFamily(
        Font(R.font.playfair_display_400_normal, FontWeight.Normal, FontStyle.Normal),
        Font(R.font.playfair_display_400_italic, FontWeight.Normal, FontStyle.Italic),
        Font(R.font.playfair_display_600_normal, FontWeight.SemiBold, FontStyle.Normal),
        Font(R.font.playfair_display_600_italic, FontWeight.SemiBold, FontStyle.Italic),
        Font(R.font.playfair_display_700_normal, FontWeight.Bold, FontStyle.Normal),
        Font(R.font.playfair_display_700_italic, FontWeight.Bold, FontStyle.Italic),
    )
}

private val SpaceMonoAppFamily: FontFamily by lazy {
    FontFamily(
        Font(R.font.space_mono_400_normal, FontWeight.Normal),
        Font(R.font.space_mono_700_normal, FontWeight.Bold),
    )
}

private fun buildVariableFamily(spec: VariableFontSpec, boost: Float, opticalSize: Float? = null): FontFamily {
    val boostInt = boost.toInt()
    val weights = listOf(
        FontWeight.Normal to 400,
        FontWeight.Medium to 500,
        FontWeight.SemiBold to 600,
        FontWeight.Bold to 700,
        FontWeight.ExtraBold to 800,
        FontWeight.Black to 900,
    )
    return FontFamily(
        weights.map { (fw, raw) ->
            val w = (raw + boostInt).coerceIn(spec.minWeight, spec.maxWeight)
            val settings = if (spec.hasOpsz && opticalSize != null) {
                FontVariation.Settings(
                    FontVariation.weight(w),
                    FontVariation.Setting("opsz", opticalSize.coerceIn(spec.minOpsz, spec.maxOpsz)),
                )
            } else {
                FontVariation.Settings(FontVariation.weight(w))
            }
            Font(spec.resId, weight = fw, variationSettings = settings)
        },
    )
}

private val customFamilyCache = HashMap<Pair<AppFont, Boolean>, FontFamily>()
private val previewFamilyCache = HashMap<AppFont, FontFamily>()
private val typographyCache = HashMap<Pair<AppFont, Boolean>, Typography>()

private fun customFontFamily(font: AppFont, boost: Float): FontFamily {
    val isBold = boost > 0f
    return synchronized(customFamilyCache) {
        customFamilyCache.getOrPut(font to isBold) {
            when (font) {
                AppFont.RALEWAY -> RalewayAppFamily
                AppFont.PLAYFAIR_DISPLAY -> PlayfairDisplayAppFamily
                AppFont.SPACE_MONO -> SpaceMonoAppFamily
                AppFont.SYSTEM -> FontFamily.Default
                AppFont.GOOGLE_SANS_FLEX -> gsFlex(
                    weight = (450f + boost).coerceAtMost(1000f),
                    round = 55f,
                    opticalSize = 16f,
                )
                else -> VariableSpecs[font]?.let { buildVariableFamily(it, boost) } ?: FontFamily.Default
            }
        }
    }
}

/** FontFamily tuned for rendering [font]'s own name in the Appearance font menu. */
fun appFontPreviewFamily(font: AppFont): FontFamily = synchronized(previewFamilyCache) {
    previewFamilyCache.getOrPut(font) {
        when (font) {
            AppFont.IOS_STYLE -> customFontFamily(AppFont.DM_SANS, 0f)
            AppFont.GOOGLE_SANS_FLEX -> gsFlex(weight = 500f, round = 55f, opticalSize = 16f)
            AppFont.SYSTEM -> FontFamily.Default
            AppFont.RALEWAY -> RalewayAppFamily
            AppFont.PLAYFAIR_DISPLAY -> PlayfairDisplayAppFamily
            AppFont.SPACE_MONO -> SpaceMonoAppFamily
            else -> VariableSpecs[font]?.let { buildVariableFamily(it, 0f, opticalSize = 16f) } ?: FontFamily.Default
        }
    }
}

private fun customTypography(font: AppFont, bold: Boolean): Typography {
    val boost = if (bold) BOLD_FONT_BOOST else 0f
    val spec = VariableSpecs[font]
    fun familyFor(opticalSize: Float): FontFamily =
        if (spec != null && spec.hasOpsz) buildVariableFamily(spec, boost, opticalSize) else customFontFamily(font, boost)

    val displayFamily = familyFor(45f)
    val headlineFamily = familyFor(28f)
    val titleFamily = familyFor(18f)
    val bodyFamily = familyFor(15f)
    val labelFamily = familyFor(13f)

    // For static fonts lacking heavier cuts, bump the requested FontWeight when Bold Font is on.
    val isStatic = spec == null
    fun w(normal: FontWeight, bumped: FontWeight): FontWeight = if (bold && isStatic) bumped else normal

    return Typography(
        displayLarge = BaseM3Typography.displayLarge.copy(fontFamily = displayFamily, fontWeight = w(FontWeight.Bold, FontWeight.ExtraBold), letterSpacing = (-0.5).sp),
        displayMedium = BaseM3Typography.displayMedium.copy(fontFamily = displayFamily, fontWeight = w(FontWeight.Bold, FontWeight.ExtraBold), letterSpacing = (-0.25).sp),
        displaySmall = BaseM3Typography.displaySmall.copy(fontFamily = displayFamily, fontWeight = w(FontWeight.Bold, FontWeight.ExtraBold)),
        headlineLarge = BaseM3Typography.headlineLarge.copy(fontFamily = headlineFamily, fontWeight = w(FontWeight.Bold, FontWeight.ExtraBold), lineHeight = 38.sp),
        headlineMedium = BaseM3Typography.headlineMedium.copy(fontFamily = headlineFamily, fontWeight = w(FontWeight.SemiBold, FontWeight.Bold)),
        headlineSmall = BaseM3Typography.headlineSmall.copy(fontFamily = headlineFamily, fontWeight = w(FontWeight.SemiBold, FontWeight.Bold)),
        titleLarge = BaseM3Typography.titleLarge.copy(fontFamily = titleFamily, fontWeight = w(FontWeight.Bold, FontWeight.ExtraBold)),
        titleMedium = BaseM3Typography.titleMedium.copy(fontFamily = titleFamily, fontWeight = w(FontWeight.SemiBold, FontWeight.Bold)),
        titleSmall = BaseM3Typography.titleSmall.copy(fontFamily = titleFamily, fontWeight = w(FontWeight.SemiBold, FontWeight.Bold)),
        bodyLarge = BaseM3Typography.bodyLarge.copy(fontFamily = bodyFamily, fontWeight = w(FontWeight.Normal, FontWeight.Medium)),
        bodyMedium = BaseM3Typography.bodyMedium.copy(fontFamily = bodyFamily, fontWeight = w(FontWeight.Normal, FontWeight.Medium)),
        bodySmall = BaseM3Typography.bodySmall.copy(fontFamily = bodyFamily, fontWeight = w(FontWeight.Normal, FontWeight.Medium)),
        labelLarge = BaseM3Typography.labelLarge.copy(fontFamily = labelFamily, fontWeight = w(FontWeight.SemiBold, FontWeight.Bold)),
        labelMedium = BaseM3Typography.labelMedium.copy(fontFamily = labelFamily, fontWeight = w(FontWeight.SemiBold, FontWeight.Bold)),
        labelSmall = BaseM3Typography.labelSmall.copy(fontFamily = labelFamily, fontWeight = w(FontWeight.Medium, FontWeight.Bold)),
    )
}

private fun iosBodyFamily(bold: Boolean) = LocalFontFile.iosBody.current
    ?: customFontFamily(AppFont.DM_SANS, if (bold) BOLD_FONT_BOOST else 0f)

/** Cached Material 3 [Typography] for the selected [AppFont] and bold-font toggle. */
fun appTypography(font: AppFont, bold: Boolean, iosTheme: Boolean = false): Typography = when (font) {
    AppFont.IOS_STYLE -> iosTypography(bold).withFontFamily(iosBodyFamily(bold))
    AppFont.GOOGLE_SANS_FLEX -> when {
        iosTheme -> iosTypography(bold)
        bold -> LastWaveBoldTypography
        else -> LastWaveTypography
    }
    AppFont.SYSTEM -> if (bold) SystemBoldTypography else SystemTypography
    else -> synchronized(typographyCache) {
        typographyCache.getOrPut(font to bold) { customTypography(font, bold) }
    }
}

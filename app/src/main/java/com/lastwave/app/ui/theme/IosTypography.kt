package com.lastwave.app.ui.theme

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.material3.Typography
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.lastwave.app.R

// Adapted from Rapleify 115cdd8 Type.kt and LastWave-iOS WaveType.swift.
// The subset fixes ROND at 100 even on Android versions without variable axes.
private val regularIosType by lazy { buildIosTypography(0) }
private val boldIosType by lazy { buildIosTypography(BOLD_FONT_BOOST.toInt()) }

internal fun iosTypography(bold: Boolean) = if (bold) boldIosType else regularIosType

@OptIn(ExperimentalTextApi::class)
private fun interFont(weight: FontWeight, boost: Int) = Font(
    resId = R.font.inter,
    weight = weight,
    variationSettings = FontVariation.Settings(FontVariation.weight((weight.weight + boost).coerceAtMost(900)))
)

private fun interFamily(boost: Int) = FontFamily(
    interFont(FontWeight.Normal, boost),
    interFont(FontWeight.Medium, boost),
    interFont(FontWeight.SemiBold, boost),
    interFont(FontWeight.Bold, boost),
    interFont(FontWeight.ExtraBold, boost)
)

// LastWave-iOS WaveType.swift. The bundled OFL subset has ROND fixed at 100.
@OptIn(ExperimentalTextApi::class)
private fun roundedFont(weight: Int, width: Float, opticalSize: Float, role: FontWeight = FontWeight(weight)) = Font(
    resId = R.font.lastwave_rounded,
    weight = role,
    variationSettings = FontVariation.Settings(
        FontVariation.weight(weight),
        FontVariation.width(width),
        FontVariation.Setting("opsz", opticalSize)
    )
)

// Keep Rapleify's sizes and line heights. Lists and running text use a plain text face.
private fun buildIosTypography(boost: Int): Typography = with(readingTypography(interFamily(boost))) {
    fun TextStyle.rounded(weight: Int, width: Float, opticalSize: Float) = copy(
        fontFamily = FontFamily(roundedFont(weight + boost, width, opticalSize)),
        fontWeight = FontWeight(weight + boost),
        letterSpacing = 0.sp
    )

    copy(
        displayLarge = displayLarge.rounded(800, 112f, 54f),
        displayMedium = displayMedium.rounded(760, 108f, 32f),
        displaySmall = displaySmall.rounded(760, 108f, 32f),
        headlineLarge = headlineLarge.rounded(760, 108f, 32f),
        headlineMedium = headlineMedium.rounded(720, 104f, 24f),
        headlineSmall = headlineSmall.rounded(700, 102f, 20f),
        titleLarge = titleLarge.rounded(700, 102f, 20f),
        titleMedium = titleMedium.copy(fontWeight = FontWeight.Medium),
        labelLarge = labelLarge.copy(letterSpacing = 0.sp),
        labelMedium = labelMedium.copy(letterSpacing = 0.sp),
        labelSmall = labelSmall.copy(letterSpacing = 0.sp)
    )
}

private fun readingTypography(family: FontFamily) = Typography(
    displayLarge = TextStyle(
        fontFamily = family,
        fontWeight = FontWeight.SemiBold,
        fontSize = 44.sp,
        lineHeight = 50.sp,
        letterSpacing = 0.sp
    ),
    displayMedium = TextStyle(
        fontFamily = family,
        fontWeight = FontWeight.SemiBold,
        fontSize = 36.sp,
        lineHeight = 42.sp,
        letterSpacing = 0.sp
    ),
    displaySmall = TextStyle(
        fontFamily = family,
        fontWeight = FontWeight.SemiBold,
        fontSize = 32.sp,
        lineHeight = 38.sp
    ),
    headlineLarge = TextStyle(
        fontFamily = family,
        fontWeight = FontWeight.Bold,
        fontSize = 32.sp,
        lineHeight = 38.sp,
        letterSpacing = 0.sp
    ),
    headlineMedium = TextStyle(
        fontFamily = family,
        fontWeight = FontWeight.SemiBold,
        fontSize = 24.sp,
        lineHeight = 30.sp,
        letterSpacing = 0.sp
    ),
    headlineSmall = TextStyle(
        fontFamily = family,
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 26.sp,
        letterSpacing = 0.sp
    ),
    titleLarge = TextStyle(
        fontFamily = family,
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 26.sp,
        letterSpacing = 0.sp
    ),
    titleMedium = TextStyle(
        fontFamily = family,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        letterSpacing = 0.sp
    ),
    titleSmall = TextStyle(
        fontFamily = family,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = family,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp,
        letterSpacing = 0.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = family,
        fontWeight = FontWeight.Normal,
        fontSize = 13.5.sp,
        lineHeight = 19.sp,
        letterSpacing = 0.sp
    ),
    bodySmall = TextStyle(
        fontFamily = family,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        letterSpacing = 0.sp
    ),
    labelLarge = TextStyle(
        fontFamily = family,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 18.sp,
        letterSpacing = 0.sp
    ),
    labelMedium = TextStyle(
        fontFamily = family,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.sp
    ),
    labelSmall = TextStyle(
        fontFamily = family,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.sp
    )
)

// Full variable face, with the same axes as the rounded display subset. Keep
// this scoped to page headers: track names also use headlineMedium.
internal val LocalPageHeaders = staticCompositionLocalOf<Typography?> { null }

internal fun iosPageHeaders(bold: Boolean): Typography = with(iosTypography(bold)) {
    fun TextStyle.header(width: Float, optical: Float) = copy(
        fontFamily = gsFlex(requireNotNull(fontWeight).weight.toFloat(), width, 100f, optical)
    )
    copy(headlineLarge = headlineLarge.header(108f, 32f),
        headlineMedium = headlineMedium.header(104f, 24f),
        titleLarge = titleLarge.header(102f, 20f))
}

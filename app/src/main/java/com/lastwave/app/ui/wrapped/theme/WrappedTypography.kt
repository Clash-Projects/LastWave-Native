package com.lastwave.app.ui.wrapped.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.lastwave.app.R

val PlayfairDisplayFont = FontFamily(
    Font(R.font.playfair_display_400_normal, FontWeight.Normal, FontStyle.Normal),
    Font(R.font.playfair_display_400_italic, FontWeight.Normal, FontStyle.Italic),
    Font(R.font.playfair_display_600_normal, FontWeight.SemiBold, FontStyle.Normal),
    Font(R.font.playfair_display_600_italic, FontWeight.SemiBold, FontStyle.Italic),
    Font(R.font.playfair_display_700_normal, FontWeight.Bold, FontStyle.Normal),
    Font(R.font.playfair_display_700_italic, FontWeight.Bold, FontStyle.Italic),
)

val FrauncesFont = FontFamily(
    Font(R.font.fraunces_400_italic, FontWeight.Normal, FontStyle.Italic),
    Font(R.font.fraunces_700_normal, FontWeight.Bold, FontStyle.Normal),
    Font(R.font.fraunces_800_normal, FontWeight.ExtraBold, FontStyle.Normal),
)

val RalewayFont = FontFamily(
    Font(R.font.raleway_400_normal, FontWeight.Normal, FontStyle.Normal),
    Font(R.font.raleway_500_normal, FontWeight.Medium, FontStyle.Normal),
    Font(R.font.raleway_600_normal, FontWeight.SemiBold, FontStyle.Normal),
    Font(R.font.raleway_700_normal, FontWeight.Bold, FontStyle.Normal),
)

val SpaceMonoFont = FontFamily(
    Font(R.font.space_mono_400_normal, FontWeight.Normal, FontStyle.Normal),
    Font(R.font.space_mono_700_normal, FontWeight.Bold, FontStyle.Normal),
)

val SplineSansMonoFont = FontFamily(
    Font(R.font.spline_sans_mono_400_normal, FontWeight.Normal, FontStyle.Normal),
    Font(R.font.spline_sans_mono_500_normal, FontWeight.Medium, FontStyle.Normal),
    Font(R.font.spline_sans_mono_600_normal, FontWeight.SemiBold, FontStyle.Normal),
    Font(R.font.spline_sans_mono_700_normal, FontWeight.Bold, FontStyle.Normal),
)

@Immutable
object WrappedType {
    val displayXlMobile = TextStyle(
        fontFamily = PlayfairDisplayFont,
        fontWeight = FontWeight.Bold,
        fontSize = 32.sp,
        lineHeight = 36.sp,
        letterSpacing = (-0.75).sp,
    )

    val displayLgMobile = TextStyle(
        fontFamily = PlayfairDisplayFont,
        fontWeight = FontWeight.SemiBold,
        fontSize = 30.sp,
        lineHeight = 34.sp,
        letterSpacing = (-0.5).sp,
    )

    val displayMdMobile = TextStyle(
        fontFamily = PlayfairDisplayFont,
        fontWeight = FontWeight.SemiBold,
        fontSize = 26.sp,
        lineHeight = 30.sp,
        letterSpacing = (-0.25).sp,
    )

    val headlineLg = TextStyle(
        fontFamily = PlayfairDisplayFont,
        fontWeight = FontWeight.SemiBold,
        fontSize = 28.sp,
        lineHeight = 34.sp,
        letterSpacing = (-0.25).sp,
    )

    val headlineMd = TextStyle(
        fontFamily = PlayfairDisplayFont,
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.2).sp,
    )

    val titleLg = TextStyle(
        fontFamily = RalewayFont,
        fontWeight = FontWeight.SemiBold,
        fontSize = 18.sp,
        lineHeight = 24.sp,
        letterSpacing = 0.sp,
    )

    val titleMd = TextStyle(
        fontFamily = RalewayFont,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.1.sp,
    )

    val bodyLg = TextStyle(
        fontFamily = RalewayFont,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 24.sp,
        letterSpacing = 0.1.sp,
    )

    val bodyMd = TextStyle(
        fontFamily = RalewayFont,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.15.sp,
    )

    val labelLg = TextStyle(
        fontFamily = RalewayFont,
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.4.sp,
    )

    val monoSm = TextStyle(
        fontFamily = SplineSansMonoFont,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.8.sp,
    )
}

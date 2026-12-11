package com.lastwave.app.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.google.android.material.color.utilities.Hct
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.roundToInt

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], manifest = Config.NONE)
class ArtworkSchemeTest {
    private fun hue(c: Color) = Hct.fromInt(c.toArgb()).hue.roundToInt()
    private fun hue(hex: String) = Hct.fromInt(android.graphics.Color.parseColor(hex)).hue.roundToInt()
    private fun chroma(c: Color) = Hct.fromInt(c.toArgb()).chroma
    private fun spread(c: Color) = maxOf(c.red, c.green, c.blue) - minOf(c.red, c.green, c.blue)

    @Test
    fun accentsFollowTheCoverHueAndStayReadable() {
        val (dark, light) = Md3SchemeBuilder.buildArtworkSchemes("#1E3A8A", null, amoled = false)
        for (scheme in listOf(dark, light)) {
            assertThat(hueDelta(hue(scheme.primary), hue("#1E3A8A"))).isAtMost(16)
            assertThat(Md3SchemeBuilder.contrast(scheme.primary, scheme.onPrimary)).isAtLeast(4.5)
            assertThat(Md3SchemeBuilder.contrast(scheme.primaryContainer, scheme.onPrimaryContainer)).isAtLeast(4.5)
        }
    }

    @Test
    fun vividCoverGivesMoreVividAccentsThanMutedCover() {
        val vivid = Md3SchemeBuilder.buildArtworkSchemes("#E02040", null, amoled = false).second
        val muted = Md3SchemeBuilder.buildArtworkSchemes("#8A6A70", null, amoled = false).second
        assertThat(chroma(vivid.primary)).isGreaterThan(chroma(muted.primary))
    }

    @Test
    fun singleMajorCoverColourDrivesWholePaletteWithoutSecondCoverHue() {
        val dark = Md3SchemeBuilder.buildArtworkSchemes("#1E3A8A", "#D08020", amoled = false).first
        assertThat(hueDelta(hue(dark.primary), hue("#1E3A8A"))).isAtMost(16)
        assertThat(Md3SchemeBuilder.contrast(dark.primary, dark.onPrimary)).isAtLeast(4.5)
    }

    @Test
    fun greyCoverIsMonochromeAndAmoledStaysBlack() {
        val grey = Md3SchemeBuilder.buildArtworkSchemes("#777777", null, amoled = false).first
        assertThat(spread(grey.primary)).isEqualTo(0f)
        val amoled = Md3SchemeBuilder.buildArtworkSchemes("#1E3A8A", null, amoled = true).first
        assertThat(amoled.background).isEqualTo(Color.Black)
    }
}

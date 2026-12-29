package com.lastwave.app.ui.player

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class SelectedUtilityTest {
    @Test fun followsTheRenderedBottomToneIncludingFullBleedArtwork() {
        for ((surface, accent) in listOf(
            Color(0xFF213F2A) to Color(0xFFA7DA97),
            Color(0xFF481A41) to Color(0xFFE3A4CE),
            Color(0xFF18274D) to Color(0xFF91C2FC),
        )) {
            val monet = selectedUtility(surface, accent, ios = false, solid = false, monetDark = true)!!
            assertThat(monet.fill).isEqualTo(surface)
            val solid = selectedUtility(surface, accent, ios = true, solid = true, monetDark = false)!!
            assertThat(solid.fill).isEqualTo(androidx.compose.ui.graphics.lerp(surface, accent, 0.32f))
            assertThat(contrast(solid.fill, surface)).isGreaterThan(1.5f)
            for (tone in listOf(monet, solid)) assertThat(contrast(tone.fill, tone.ink)).isAtLeast(4.5f)
            assertThat(selectedUtility(surface, accent, false, true, false)).isNull()
            assertThat(selectedUtility(surface, accent, true, false, true)).isNull()
            assertThat(selectedUtility(surface, accent, true, false, false)).isNull()
        }
    }

    private fun contrast(a: Color, b: Color): Float {
        val x = a.luminance()
        val y = b.luminance()
        return (maxOf(x, y) + .05f) / (minOf(x, y) + .05f)
    }
}

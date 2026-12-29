package com.lastwave.app.ui.player

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class SelectedUtilityTest {
    @Test fun monetTracksTheCurrentArtworkWithoutChangingHue() {
        for (surface in listOf(Color(0xFF42213B), Color(0xFF123F40), Color(0xFF262B40))) {
            val selected = selectedUtility(surface, ios = false, solid = false)!!
            assertThat(selected.fill.red).isWithin(0.005f).of(surface.red * 0.8f)
            assertThat(selected.fill.green).isWithin(0.005f).of(surface.green * 0.8f)
            assertThat(selected.fill.blue).isWithin(0.005f).of(surface.blue * 0.8f)
            assertThat(contrast(selected.fill, selected.ink)).isAtLeast(4.5f)
            assertThat(selectedUtility(surface, ios = true, solid = false)).isNull()
            assertThat(selectedUtility(surface, ios = false, solid = true)).isNull()
        }
    }

    @Test fun iosSelectionStandsOutFromTheSurfaceAndItsSymbol() {
        for (surface in listOf(Color.Black, Color(0xFF4D3244), Color(0xFF14425A), Color.White)) {
            val selected = selectedUtility(surface, ios = true, solid = true)!!
            assertThat(contrast(selected.fill, surface)).isAtLeast(3f)
            assertThat(contrast(selected.fill, selected.ink)).isAtLeast(4.5f)
        }
    }

    private fun contrast(a: Color, b: Color): Float {
        val x = a.luminance()
        val y = b.luminance()
        return (maxOf(x, y) + .05f) / (minOf(x, y) + .05f)
    }
}

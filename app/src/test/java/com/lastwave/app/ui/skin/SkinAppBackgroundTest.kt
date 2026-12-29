package com.lastwave.app.ui.skin

import androidx.compose.ui.graphics.Color
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class SkinAppBackgroundTest {
    @Test fun dimsOnlyAsMuchAsTextNeeds() {
        // White text on a dark colour reads as it is.
        assertThat(readableDim(listOf(Color(0xFF202040)), page = Color.Black, ink = Color.White)).isEqualTo(0f)
        // A picture may be white under white text, or black under black text.
        val picture = listOf(Color.Black, Color.White)
        assertThat(readableDim(picture, page = Color.Black, ink = Color.White)).isIn(com.google.common.collect.Range.closed(0.5f, 0.6f))
        assertThat(readableDim(picture, page = Color.White, ink = Color.Black)).isIn(com.google.common.collect.Range.closed(0.4f, 0.5f))
        // Nothing helps text that cannot be read on the page itself.
        assertThat(readableDim(picture, page = Color.Black, ink = Color.Black)).isEqualTo(0.95f)
    }
}

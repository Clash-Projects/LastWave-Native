package com.lastwave.app.ui.skin

import androidx.compose.ui.unit.Constraints
import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.skin.SkinLimits
import org.junit.Test

class SkinSizeTest {
    private val room = Constraints(maxWidth = 800, maxHeight = 1600)

    @Test fun withoutLimitsASizeIsWhatTheSkinAsked() {
        assertThat(skinSize(900, null, SkinLimits(), 2f, room)).isEqualTo(Constraints(minWidth = 900, maxWidth = 900, maxHeight = 1600))
        assertThat(skinSize(null, null, SkinLimits(), 2f, room)).isEqualTo(room)
    }

    @Test fun limitsAreInDpAndTheLargestWins() {
        val limits = SkinLimits(minWidth = 100f, maxWidth = 150f, minHeight = 500f, maxHeight = 50f)
        assertThat(skinSize(40, 40, limits, 2f, room)).isEqualTo(Constraints.fixed(200, 100))
        assertThat(skinSize(700, null, limits, 2f, room)).isEqualTo(Constraints(300, 300, 100, 100))
    }
}

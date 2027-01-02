package com.lastwave.app.ui.skin

import androidx.compose.animation.EnterTransition
import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.skin.SkinMotion
import com.lastwave.app.data.skin.SkinTheme
import org.junit.Test

class SkinMotionTest {
    @Test fun defaultMotionKeepsLastWaveTransitions() {
        assertThat(SkinTransitions.enter(null)).isNull()
        assertThat(SkinTransitions.enter(SkinTheme())).isNull()
        assertThat(SkinTransitions.exit(SkinTheme())).isNull()
        assertThat(SkinTransitions.enter(SkinTheme(motion = SkinMotion.CUT))).isEqualTo(EnterTransition.None)
    }

    @Test fun steppedCurvesAlwaysLand() {
        for (easing in listOf(FlickerEasing(4), JitterEasing(4))) {
            assertThat(easing.transform(0f)).isWithin(0.25f).of(0f)
            assertThat(easing.transform(1f)).isEqualTo(1f)
        }
        assertThat(stepped(0.6f, 4)).isEqualTo(0.5f)
        assertThat(stepped(0.99f, 4)).isEqualTo(0.75f)
    }
}

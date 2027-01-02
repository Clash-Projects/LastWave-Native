package com.lastwave.app.ui.skin

import androidx.compose.material3.lightColorScheme
import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.skin.SkinColor
import com.lastwave.app.data.skin.SkinColors
import org.junit.Test

class SkinThemingTest {
    private val base = lightColorScheme()
    private val red = SkinColor(0xFFCC0000)

    @Test fun anAccentLeavesNoneOfTheAppsOwn() {
        val scheme = base.withSkin(SkinColors(accent = red))
        assertThat(listOf(scheme.primary, scheme.secondary, scheme.tertiary)).containsExactly(red.toColor(), red.toColor(), red.toColor())
        assertThat(scheme.secondaryContainer).isNotEqualTo(base.secondaryContainer)
        assertThat(scheme.tertiaryContainer).isNotEqualTo(base.tertiaryContainer)
    }

    @Test fun aRoleTheSkinLeavesOutKeepsItsPair() {
        val scheme = base.withSkin(SkinColors(ink = red))
        assertThat(scheme.secondary).isEqualTo(base.secondary)
        assertThat(scheme.onSecondaryContainer).isEqualTo(base.onSecondaryContainer)
        assertThat(scheme.errorContainer).isEqualTo(base.errorContainer)
    }

    @Test fun theBackgroundSaysWhetherTheSkinIsDark() {
        assertThat(SkinColors(background = SkinColor(0xFFF4EDDC)).isDark()).isFalse()
        assertThat(SkinColors(background = SkinColor(0xFF101010)).isDark()).isTrue()
        assertThat(SkinColors(accent = red).isDark()).isNull()
    }
}

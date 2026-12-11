package com.lastwave.app.ui.theme

import androidx.compose.ui.graphics.Color
import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.themeplugin.ThemePluginParser
import org.junit.Test

class LiquidGlassOpticalTest {

    @Test
    fun liquidGlassStyle_parsesCaseInsensitivelyWithSafeDefault() {
        assertThat(LiquidGlassStyle.fromStorage("clear")).isEqualTo(LiquidGlassStyle.CLEAR)
        assertThat(LiquidGlassStyle.fromStorage("OBSIDIAN")).isEqualTo(LiquidGlassStyle.OBSIDIAN)
        assertThat(LiquidGlassStyle.fromStorage("unknown")).isEqualTo(LiquidGlassStyle.REGULAR)
        assertThat(LiquidGlassStyle.fromStorage(null)).isEqualTo(LiquidGlassStyle.REGULAR)
    }

    @Test
    fun opticalConfig_keepsScrimTranslucentAndSaturationVibrant() {
        LiquidGlassStyle.entries.forEach { style ->
            val cfg = LiquidGlassOpticalConfig.forStyle(style)
            assertThat(cfg.blurDp).isAtLeast(8f)
            assertThat(cfg.saturation).isAtLeast(1.30f)
            assertThat(cfg.darkTintAlpha).isAtMost(0.40f)
            assertThat(cfg.lightTintAlpha).isAtMost(0.32f)
        }
    }

    @Test
    fun buildPluginSchemes_appliesPluginSurfacesAndRespectsAmoled() {
        val plugin = ThemePluginParser.builtInAppleLiquidGlassPlugin()

        val (regularDark, _) = Md3SchemeBuilder.buildPluginSchemes(
            plugin = plugin,
            variantId = "clear",
            amoled = false,
        )
        val (amoledDark, _) = Md3SchemeBuilder.buildPluginSchemes(
            plugin = plugin,
            variantId = "clear",
            amoled = true,
        )

        assertThat(regularDark.background).isEqualTo(Color(0xFF090A0F))
        assertThat(amoledDark.background).isEqualTo(Color.Black)
        assertThat(amoledDark.surface).isEqualTo(Color.Black)
    }
}

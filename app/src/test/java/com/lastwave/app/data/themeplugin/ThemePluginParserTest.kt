package com.lastwave.app.data.themeplugin

import com.google.common.truth.Truth.assertThat
import com.lastwave.app.ui.settings.SettingsSearchIndex
import com.lastwave.app.ui.settings.SettingsTab
import com.lastwave.app.ui.settings.getTargetSectionIndex
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ThemePluginParserTest {

    @Test
    fun builtInAppleLiquidGlass_shipsFourOpticalVariants() {
        val plugin = ThemePluginParser.builtInAppleLiquidGlassPlugin()

        assertThat(plugin.id).isEqualTo(ThemePluginParser.APPLE_LIQUID_GLASS_ID)
        assertThat(plugin.tokens.prefersLiquidGlass).isTrue()
        assertThat(plugin.variants.map { it.id })
            .containsExactly("regular", "clear", "obsidian", "frost")
            .inOrder()
    }

    @Test
    fun parseManifestAndCssEntry_extractsColorsBlurAndSaturation() {
        val manifest = """
            {
              "id": "apple-liquid-glass",
              "name": "Apple Liquid Glass",
              "type": "theme",
              "version": "1.2.1",
              "author": { "name": "anburaven13", "github": "anburaven13" },
              "description": "True smoked Apple Liquid Glass",
              "tags": ["liquid-glass", "apple"],
              "swatch": ["#0c0c10", "#18181f", "#fa2d48", "#ffffff"],
              "entry": "theme.css"
            }
        """.trimIndent()
        val css = """
            :root {
              --lg-accent: #fa2d48;
              --bg: #0c0c10;
              --surface: rgba(24, 24, 31, 0.72);
              --lg-blur: 16px;
              --lg-sat: 160%;
            }
            .player { backdrop-filter: blur(var(--lg-blur)); }
        """.trimIndent()

        val parsed = ThemePluginParser.parseManifestAndEntry(manifest, css)!!

        assertThat(parsed.id).isEqualTo("apple-liquid-glass")
        assertThat(parsed.tokens.accentHex).isEqualTo("#FA2D48")
        assertThat(parsed.tokens.darkBackgroundHex).isEqualTo("#0C0C10")
        assertThat(parsed.tokens.darkSurfaceHex).isEqualTo("#18181F")
        assertThat(parsed.tokens.blurDp).isEqualTo(16f)
        assertThat(parsed.tokens.saturation).isWithin(0.01f).of(1.60f)
        assertThat(parsed.tokens.prefersLiquidGlass).isTrue()
    }

    @Test
    fun parseZipBundle_extractsNestedThemeAndIgnoresZipSlip() {
        val bos = ByteArrayOutputStream()
        ZipOutputStream(bos).use { zos ->
            zos.putNextEntry(ZipEntry("../../etc/passwd.json"))
            zos.write("""{"accent":"#00FF00"}""".toByteArray())
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("ocean-glass/manifest.json"))
            zos.write(
                """
                {
                  "id": "ocean-glass",
                  "name": "Ocean Glass",
                  "type": "theme",
                  "version": "1.0.0",
                  "entry": "theme.json"
                }
                """.trimIndent().toByteArray(),
            )
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("ocean-glass/theme.json"))
            zos.write("""{"accent":"#38BDF8","background":"#07131E","blur":14,"glassStyle":"clear"}""".toByteArray())
            zos.closeEntry()
        }

        val parsed = ThemePluginParser.parseZipBundle(bos.toByteArray())!!

        assertThat(parsed.id).isEqualTo("ocean-glass")
        assertThat(parsed.tokens.accentHex).isEqualTo("#38BDF8")
        assertThat(parsed.tokens.darkBackgroundHex).isEqualTo("#07131E")
        assertThat(parsed.tokens.blurDp).isEqualTo(14f)
        assertThat(parsed.tokens.glassStyle).isEqualTo("clear")
    }

    @Test
    fun parseRegistry_filtersVisualThemesAndPalettesOnly() {
        val registryJson = """
            {
              "version": 1,
              "plugins": [
                { "id": "apple-liquid-glass", "name": "Apple Liquid Glass", "type": "theme" },
                { "id": "mini-eq-widget", "name": "EQ Widget", "type": "widget" },
                { "id": "nord-palette", "name": "Nord", "type": "palette" }
              ]
            }
        """.trimIndent()

        val items = ThemePluginParser.parseRegistryOrThrow(registryJson)

        assertThat(items.map { it.id }).containsExactly("apple-liquid-glass", "nord-palette").inOrder()
    }

    @Test
    fun resolvedStyle_keepsSharedGlassStyleForCustomVariantIds() {
        val plugin = InstalledThemePlugin(
            id = "custom-glass",
            name = "Custom Glass",
            variants = listOf(ThemePluginVariantSpec(id = "ocean", name = "Ocean")),
            tokens = ThemePluginTokens(glassStyle = "clear"),
        )

        assertThat(plugin.resolvedStyle("ocean", com.lastwave.app.ui.theme.LiquidGlassStyle.REGULAR))
            .isEqualTo(com.lastwave.app.ui.theme.LiquidGlassStyle.CLEAR)
    }

    @Test
    fun extractManifestEntryPath_readsEntryFieldSafely() {
        val manifest = """{"id":"t","name":"T","entry":"/styles/theme.css"}"""
        assertThat(ThemePluginParser.extractManifestEntryPath(manifest)).isEqualTo("styles/theme.css")
    }

    @Test
    fun settingsSearchIndex_exposesThemePluginsAndGlassStyleUnderAppearance() {
        val pluginEntry = SettingsSearchIndex.allEntries.single { it.id == "appearance.theme_plugins" }
        val styleEntry = SettingsSearchIndex.allEntries.single { it.id == "appearance.liquid_glass_style" }

        assertThat(pluginEntry.parentTab).isEqualTo(SettingsTab.APPEARANCE)
        assertThat(getTargetSectionIndex(pluginEntry.id)).isEqualTo(1)
        assertThat(styleEntry.parentTab).isEqualTo(SettingsTab.APPEARANCE)
        assertThat(getTargetSectionIndex(styleEntry.id)).isEqualTo(0)
    }

    @Test
    fun parseCssTokens_handlesLongHyphenRunsInLinearTimeWithoutStalling() {
        val paddingHyphens = "-".repeat(200_000)
        val css = ":root { $paddingHyphens; --accent: #38BDF8; --surface: #111827 }"

        val tokens = ThemePluginParser.parseCssTokens(css)

        assertThat(tokens.accentHex).isEqualTo("#38BDF8")
        assertThat(tokens.darkSurfaceHex).isEqualTo("#111827")
    }
}

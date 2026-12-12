package com.lastwave.app.data.themeplugin

import com.lastwave.app.ui.theme.LiquidGlassStyle
import kotlinx.serialization.Serializable

@Serializable
data class ThemePluginAuthor(
    val name: String = "",
    val github: String = "",
)

@Serializable
data class ThemePluginVariantSpec(
    val id: String,
    val name: String,
    val swatch: List<String> = emptyList(),
    val style: String? = null,
    val accentHex: String? = null,
    val surfaceHex: String? = null,
    val backgroundHex: String? = null,
    val tintHex: String? = null,
    val tintAlpha: Float? = null,
    val blurDp: Float? = null,
    val saturation: Float? = null,
)

@Serializable
data class ThemePluginTokens(
    val accentHex: String? = null,
    val lightAccentHex: String? = null,
    val darkBackgroundHex: String? = null,
    val darkSurfaceHex: String? = null,
    val lightBackgroundHex: String? = null,
    val lightSurfaceHex: String? = null,
    val glassStyle: String? = null,
    val blurDp: Float? = null,
    val saturation: Float? = null,
    val tintAlpha: Float? = null,
    val tintHex: String? = null,
    val prefersLiquidGlass: Boolean = false,
)

@Serializable
data class InstalledThemePlugin(
    val id: String,
    val name: String,
    val version: String = "1.0.0",
    val type: String = "theme",
    val author: String = "",
    val description: String = "",
    val tags: List<String> = emptyList(),
    val swatch: List<String> = emptyList(),
    val variants: List<ThemePluginVariantSpec> = emptyList(),
    val tokens: ThemePluginTokens = ThemePluginTokens(),
    val sourceKind: String = SOURCE_BUILTIN,
    val updatedAt: String = "",
) {
    fun resolveVariant(variantId: String?): ThemePluginVariantSpec? =
        if (variantId.isNullOrBlank()) variants.firstOrNull()
        else variants.firstOrNull { it.id.equals(variantId, ignoreCase = true) } ?: variants.firstOrNull()

    fun resolvedStyle(variantId: String?, fallback: LiquidGlassStyle): LiquidGlassStyle {
        val variant = resolveVariant(variantId)
        val knownStyles = setOf("regular", "clear", "obsidian", "dark", "smoked", "frost", "light", "well")
        val variantStyle = variant?.style?.takeIf { it.isNotBlank() }
            ?: variant?.id?.takeIf { it.lowercase() in knownStyles }
        val raw = variantStyle ?: tokens.glassStyle
        return when (raw?.lowercase()) {
            "regular" -> LiquidGlassStyle.REGULAR
            "clear" -> LiquidGlassStyle.CLEAR
            "obsidian", "dark", "smoked" -> LiquidGlassStyle.OBSIDIAN
            "frost", "light", "well" -> LiquidGlassStyle.FROST
            else -> fallback
        }
    }

    companion object {
        const val SOURCE_BUILTIN = "builtin"
        const val SOURCE_STORE = "store"
        const val SOURCE_LOCAL = "local"
    }
}

@Serializable
data class StoreRegistryResponse(
    val version: Int = 1,
    val plugins: List<StoreRegistryPluginItem> = emptyList(),
)

@Serializable
data class StoreRegistryPluginItem(
    val id: String,
    val name: String,
    val type: String = "theme",
    val source: String = "official",
    val version: String = "1.0.0",
    val apiVersion: Int = 1,
    val minAppVersion: String? = null,
    val author: ThemePluginAuthor = ThemePluginAuthor(),
    val description: String = "",
    val tags: List<String> = emptyList(),
    val previews: List<String> = emptyList(),
    val swatch: List<String> = emptyList(),
    val updatedAt: String = "",
    val featured: Boolean = false,
    val staffPick: Boolean = false,
    val path: String? = null,
    val entry: String? = null,
    val repo: String? = null,
    val commit: String? = null,
    val subpath: String? = null,
    val variants: List<ThemePluginVariantSpec> = emptyList(),
)

@Serializable
internal data class RawPluginManifest(
    val id: String = "",
    val name: String = "",
    val type: String = "theme",
    val version: String = "1.0.0",
    val apiVersion: Int = 1,
    val author: ThemePluginAuthor = ThemePluginAuthor(),
    val description: String = "",
    val tags: List<String> = emptyList(),
    val swatch: List<String> = emptyList(),
    val variants: List<ThemePluginVariantSpec> = emptyList(),
    val updatedAt: String = "",
    val entry: String? = null,
    val tokens: ThemePluginTokens? = null,
    val colors: Map<String, String>? = null,
    val accent: String? = null,
    val primary: String? = null,
    val background: String? = null,
    val surface: String? = null,
    val glassStyle: String? = null,
)

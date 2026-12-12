package com.lastwave.app.data.local

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.lastwave.app.data.themeplugin.InstalledThemePlugin
import com.lastwave.app.ui.theme.LiquidGlassStyle
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
data class SavedAccentPreset(val name: String, val hex: String)

enum class AccentMode(val storageValue: String) {
    MANUAL("manual"),
    DYNAMIC("dynamic"),
    MONOCHROME("monochrome");

    companion object {
        fun fromStorage(value: String?): AccentMode =
            entries.firstOrNull { it.storageValue == value } ?: DYNAMIC
    }
}

enum class ThemeMode(val storageValue: String) {
    SYSTEM("system"),
    LIGHT("light"),
    DARK("dark");

    companion object {
        fun fromStorage(value: String?): ThemeMode =
            entries.firstOrNull { it.storageValue == value } ?: SYSTEM
    }
}

data class ThemePrefs(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val accentColor: String = "#006B58",
    val accentLight: String = "#5ADBBC",
    val accentMode: AccentMode = AccentMode.DYNAMIC,
    val amoled: Boolean = false,
    /** Optional translucent glass chrome. Off by default for clean Material You Expressive surfaces. */
    val liquidGlass: Boolean = false,
    /** Optional compact Material 3 floating dock instead of the standard bottom tabs. */
    val md3NavBar: Boolean = false,
    /** Whether bottom navigation tabs are completely hidden. */
    val hideNavTabs: Boolean = false,
    /** Haptic feedback on taps, buttons, toggles and gestures across the app. */
    val uiHaptics: Boolean = true,
    /** Dedicated LastWave Signature Theme inspired by the app logo icon (#C9FB00 & #012226). */
    val lastWaveTheme: Boolean = false,
    val useLegacyColors: Boolean = true,
    val appIcon: AppIcon = AppIcon.DEFAULT,
    val savedAccentPresets: List<SavedAccentPreset> = emptyList(),
    val liquidGlassStyle: LiquidGlassStyle = LiquidGlassStyle.REGULAR,
    val liquidGlassStyleExplicit: Boolean = false,
    val installedThemePlugins: List<InstalledThemePlugin> = emptyList(),
    val activeThemePluginId: String? = null,
    val activeThemeVariantId: String? = null,
)

@Singleton
class ThemePreferences @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) {
    private object Keys {
        val THEME_MODE = stringPreferencesKey("lw_themeMode")
        val ACCENT_COLOR = stringPreferencesKey("lw_accent")
        val ACCENT_LIGHT = stringPreferencesKey("lw_accentLight")
        val ACCENT_MODE = stringPreferencesKey("lw_accentMode")
        val AMOLED = booleanPreferencesKey("lw_amoled")
        val LIQUID_GLASS = booleanPreferencesKey("lw_liquidGlass")
        val MD3_NAV_BAR = booleanPreferencesKey("lw_md3NavBar")
        val HIDE_NAV_TABS = booleanPreferencesKey("lw_hideNavTabs")
        val UI_HAPTICS = booleanPreferencesKey("lw_ui_haptics")
        val LASTWAVE_THEME = booleanPreferencesKey("lw_lastwave_theme")
        val USE_LEGACY_COLORS = booleanPreferencesKey("lw_useLegacyColors")
        val APP_ICON = stringPreferencesKey("lw_app_icon")
        val SAVED_ACCENT_PRESETS = stringPreferencesKey("lw_saved_accent_presets")
        val LIQUID_GLASS_STYLE = stringPreferencesKey("lw_liquid_glass_style")
        val LIQUID_GLASS_STYLE_EXPLICIT = booleanPreferencesKey("lw_liquid_glass_style_explicit")
        val INSTALLED_THEME_PLUGINS = stringPreferencesKey("lw_installed_theme_plugins")
        val ACTIVE_THEME_PLUGIN_ID = stringPreferencesKey("lw_active_theme_plugin_id")
        val ACTIVE_THEME_VARIANT_ID = stringPreferencesKey("lw_active_theme_variant_id")
    }

    val prefs: Flow<ThemePrefs> = dataStore.data
        .recoverPreferences("ThemePreferences")
        .map { p ->
            ThemePrefs(
                themeMode = ThemeMode.fromStorage(p.readSafely(Keys.THEME_MODE)),
                accentColor = p.readSafely(Keys.ACCENT_COLOR) ?: "#006B58",
                accentLight = p.readSafely(Keys.ACCENT_LIGHT) ?: "#5ADBBC",
                accentMode = AccentMode.fromStorage(p.readSafely(Keys.ACCENT_MODE)),
                amoled = p.readSafely(Keys.AMOLED) ?: false,
                liquidGlass = p.readSafely(Keys.LIQUID_GLASS) ?: false,
                md3NavBar = p.readSafely(Keys.MD3_NAV_BAR) ?: false,
                hideNavTabs = p.readSafely(Keys.HIDE_NAV_TABS) ?: false,
                uiHaptics = p.readSafely(Keys.UI_HAPTICS) ?: true,
                lastWaveTheme = p.readSafely(Keys.LASTWAVE_THEME) ?: false,
                useLegacyColors = true,
                appIcon = AppIcon.fromId(p.readSafely(Keys.APP_ICON)),
                savedAccentPresets = runCatching {
                    Json.decodeFromString<List<SavedAccentPreset>>(
                        p.readSafely(Keys.SAVED_ACCENT_PRESETS).orEmpty(),
                    )
                }.getOrDefault(emptyList()),
                liquidGlassStyle = LiquidGlassStyle.fromStorage(p.readSafely(Keys.LIQUID_GLASS_STYLE)),
                liquidGlassStyleExplicit = p.readSafely(Keys.LIQUID_GLASS_STYLE_EXPLICIT) ?: false,
                installedThemePlugins = runCatching {
                    Json.decodeFromString<List<InstalledThemePlugin>>(
                        p.readSafely(Keys.INSTALLED_THEME_PLUGINS).orEmpty(),
                    )
                }.getOrDefault(emptyList()),
                activeThemePluginId = p.readSafely(Keys.ACTIVE_THEME_PLUGIN_ID)?.takeIf { it.isNotBlank() },
                activeThemeVariantId = p.readSafely(Keys.ACTIVE_THEME_VARIANT_ID)?.takeIf { it.isNotBlank() },
            )
        }

    suspend fun setThemeMode(mode: ThemeMode) {
        dataStore.edit { it[Keys.THEME_MODE] = mode.storageValue }
    }

    suspend fun setManualAccent(color: String, light: String) {
        dataStore.edit {
            it[Keys.ACCENT_COLOR] = color
            it[Keys.ACCENT_LIGHT] = light
            it[Keys.ACCENT_MODE] = AccentMode.MANUAL.storageValue
            it[Keys.LASTWAVE_THEME] = false
            it.remove(Keys.ACTIVE_THEME_PLUGIN_ID)
            it.remove(Keys.ACTIVE_THEME_VARIANT_ID)
        }
    }

    suspend fun saveAccentPreset(preset: SavedAccentPreset) {
        dataStore.edit { preferences ->
            val current = runCatching {
                Json.decodeFromString<List<SavedAccentPreset>>(
                    preferences[Keys.SAVED_ACCENT_PRESETS].orEmpty(),
                )
            }.getOrDefault(emptyList())
            preferences[Keys.SAVED_ACCENT_PRESETS] = Json.encodeToString(
                current.filterNot { it.name.equals(preset.name, ignoreCase = true) } + preset,
            )
        }
    }

    suspend fun deleteAccentPreset(name: String) {
        dataStore.edit { preferences ->
            val current = runCatching {
                Json.decodeFromString<List<SavedAccentPreset>>(
                    preferences[Keys.SAVED_ACCENT_PRESETS].orEmpty(),
                )
            }.getOrDefault(emptyList())
            preferences[Keys.SAVED_ACCENT_PRESETS] = Json.encodeToString(
                current.filterNot { it.name.equals(name, ignoreCase = true) },
            )
        }
    }

    suspend fun setMode(mode: AccentMode) {
        dataStore.edit {
            it[Keys.ACCENT_MODE] = mode.storageValue
            if (mode == AccentMode.DYNAMIC || mode == AccentMode.MONOCHROME) {
                it[Keys.LASTWAVE_THEME] = false
                it.remove(Keys.ACTIVE_THEME_PLUGIN_ID)
                it.remove(Keys.ACTIVE_THEME_VARIANT_ID)
            }
        }
    }

    suspend fun setAmoled(enabled: Boolean) {
        dataStore.edit { it[Keys.AMOLED] = enabled }
    }

    suspend fun setLiquidGlass(enabled: Boolean) {
        dataStore.edit { it[Keys.LIQUID_GLASS] = enabled }
    }

    suspend fun setMd3NavBar(enabled: Boolean) {
        dataStore.edit { it[Keys.MD3_NAV_BAR] = enabled }
    }

    suspend fun setHideNavTabs(enabled: Boolean) {
        dataStore.edit { it[Keys.HIDE_NAV_TABS] = enabled }
    }

    suspend fun setUiHaptics(enabled: Boolean) {
        dataStore.edit { it[Keys.UI_HAPTICS] = enabled }
    }

    suspend fun setLegacyColors(enabled: Boolean) {
        dataStore.edit { it[Keys.USE_LEGACY_COLORS] = enabled }
    }

    suspend fun setLastWaveTheme(enabled: Boolean) {
        dataStore.edit {
            it[Keys.LASTWAVE_THEME] = enabled
            if (enabled) {
                it[Keys.ACCENT_COLOR] = "#C9FB00"
                it[Keys.ACCENT_LIGHT] = "#C9FB00"
                it[Keys.ACCENT_MODE] = AccentMode.MANUAL.storageValue
                it.remove(Keys.ACTIVE_THEME_PLUGIN_ID)
                it.remove(Keys.ACTIVE_THEME_VARIANT_ID)
            }
        }
    }

    suspend fun setAppIcon(icon: AppIcon) {
        dataStore.edit { it[Keys.APP_ICON] = icon.id }
    }

    suspend fun setLiquidGlassStyle(style: LiquidGlassStyle) {
        dataStore.edit { prefs ->
            prefs[Keys.LIQUID_GLASS_STYLE] = style.storageValue
            prefs[Keys.LIQUID_GLASS_STYLE_EXPLICIT] = true
            if (prefs[Keys.ACTIVE_THEME_PLUGIN_ID] == com.lastwave.app.data.themeplugin.ThemePluginParser.APPLE_LIQUID_GLASS_ID) {
                prefs[Keys.ACTIVE_THEME_VARIANT_ID] = style.storageValue
            }
        }
    }

    internal suspend fun syncGlassStyleFromPlugin(style: LiquidGlassStyle) {
        dataStore.edit { prefs ->
            prefs[Keys.LIQUID_GLASS_STYLE] = style.storageValue
            prefs[Keys.LIQUID_GLASS_STYLE_EXPLICIT] = false
        }
    }

    suspend fun upsertInstalledThemePlugin(plugin: InstalledThemePlugin) {
        dataStore.edit { prefs ->
            val current = runCatching {
                Json.decodeFromString<List<InstalledThemePlugin>>(
                    prefs[Keys.INSTALLED_THEME_PLUGINS].orEmpty(),
                )
            }.getOrDefault(emptyList())
            prefs[Keys.INSTALLED_THEME_PLUGINS] = Json.encodeToString(
                current.filterNot { it.id == plugin.id } + plugin,
            )
        }
    }

    suspend fun removeInstalledThemePlugin(pluginId: String) {
        dataStore.edit { prefs ->
            val current = runCatching {
                Json.decodeFromString<List<InstalledThemePlugin>>(
                    prefs[Keys.INSTALLED_THEME_PLUGINS].orEmpty(),
                )
            }.getOrDefault(emptyList())
            prefs[Keys.INSTALLED_THEME_PLUGINS] = Json.encodeToString(
                current.filterNot { it.id == pluginId },
            )
            if (prefs[Keys.ACTIVE_THEME_PLUGIN_ID] == pluginId) {
                prefs.remove(Keys.ACTIVE_THEME_PLUGIN_ID)
                prefs.remove(Keys.ACTIVE_THEME_VARIANT_ID)
            }
        }
    }

    suspend fun setActiveThemePlugin(pluginId: String?, variantId: String?) {
        dataStore.edit { prefs ->
            if (pluginId.isNullOrBlank()) {
                prefs.remove(Keys.ACTIVE_THEME_PLUGIN_ID)
                prefs.remove(Keys.ACTIVE_THEME_VARIANT_ID)
                prefs[Keys.LIQUID_GLASS_STYLE_EXPLICIT] = false
            } else {
                prefs[Keys.ACTIVE_THEME_PLUGIN_ID] = pluginId
                if (variantId.isNullOrBlank()) {
                    prefs.remove(Keys.ACTIVE_THEME_VARIANT_ID)
                } else {
                    prefs[Keys.ACTIVE_THEME_VARIANT_ID] = variantId
                }
                prefs[Keys.LASTWAVE_THEME] = false
                prefs[Keys.LIQUID_GLASS_STYLE_EXPLICIT] = false
            }
        }
    }
}

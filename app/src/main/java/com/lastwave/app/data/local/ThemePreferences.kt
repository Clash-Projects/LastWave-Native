package com.lastwave.app.data.local

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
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
    /** Optional Kyant0 refractive liquid glass floating bottom tabs navigation bar. */
    val liquidTabsNavBar: Boolean = false,
    /** Whether bottom navigation tabs are completely hidden. */
    val hideNavTabs: Boolean = false,
    /** Haptic feedback on taps, buttons, toggles and gestures across the app. */
    val uiHaptics: Boolean = true,
    /** Interactive predictive back swipe previews vs classic slide transitions. */
    val predictiveBackGestures: Boolean = true,
    val predictiveBackBlur: Boolean = false,
    /** Dedicated LastWave Signature Theme inspired by the app logo icon (#C9FB00 & #012226). */
    val lastWaveTheme: Boolean = false,
    val useLegacyColors: Boolean = true,
    val appIcon: AppIcon = AppIcon.DEFAULT,
    val iosTheme: Boolean = false,
    val performanceMode: Boolean = false,
    val savedAccentPresets: List<SavedAccentPreset> = emptyList(),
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
        val PERFORMANCE_MODE = booleanPreferencesKey("lw_performance_mode")
        val IOS_THEME = booleanPreferencesKey("lw_ios_theme")
        val LIQUID_GLASS = booleanPreferencesKey("lw_liquidGlass")
        val MD3_NAV_BAR = booleanPreferencesKey("lw_md3NavBar")
        val LIQUID_TABS_NAV_BAR = booleanPreferencesKey("lw_liquidTabsNavBar")
        val HIDE_NAV_TABS = booleanPreferencesKey("lw_hideNavTabs")
        val UI_HAPTICS = booleanPreferencesKey("lw_ui_haptics")
        val PREDICTIVE_BACK_GESTURES = booleanPreferencesKey("lw_predictiveBackGestures")
        val PREDICTIVE_BACK_BLUR = booleanPreferencesKey("lw_predictiveBackBlur")
        val LASTWAVE_THEME = booleanPreferencesKey("lw_lastwave_theme")
        val USE_LEGACY_COLORS = booleanPreferencesKey("lw_useLegacyColors")
        val APP_ICON = stringPreferencesKey("lw_app_icon")
        val SAVED_ACCENT_PRESETS = stringPreferencesKey("lw_saved_accent_presets")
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
                performanceMode = p.readSafely(Keys.PERFORMANCE_MODE) ?: false,
                iosTheme = p.readSafely(Keys.IOS_THEME) ?: false,
                liquidGlass = p.readSafely(Keys.LIQUID_GLASS) ?: false,
                md3NavBar = p.readSafely(Keys.MD3_NAV_BAR) ?: false,
                liquidTabsNavBar = p.readSafely(Keys.LIQUID_TABS_NAV_BAR) ?: false,
                hideNavTabs = p.readSafely(Keys.HIDE_NAV_TABS) ?: false,
                uiHaptics = p.readSafely(Keys.UI_HAPTICS) ?: true,
                predictiveBackGestures = p.readSafely(Keys.PREDICTIVE_BACK_GESTURES) ?: true,
                predictiveBackBlur = p.readSafely(Keys.PREDICTIVE_BACK_BLUR) ?: false,
                lastWaveTheme = p.readSafely(Keys.LASTWAVE_THEME) ?: false,
                useLegacyColors = true,
                appIcon = AppIcon.fromId(p.readSafely(Keys.APP_ICON)),
                savedAccentPresets = runCatching {
                    Json.decodeFromString<List<SavedAccentPreset>>(
                        p.readSafely(Keys.SAVED_ACCENT_PRESETS).orEmpty(),
                    )
                }.getOrDefault(emptyList()),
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
            }
        }
    }

    suspend fun setAmoled(enabled: Boolean) {
        dataStore.edit { it[Keys.AMOLED] = enabled }
    }

    suspend fun setPerformanceMode(enabled: Boolean) {
        dataStore.edit { it[Keys.PERFORMANCE_MODE] = enabled }
    }

    suspend fun setIosTheme(enabled: Boolean) {
        dataStore.edit { it[Keys.IOS_THEME] = enabled }
    }

    suspend fun setLiquidGlass(enabled: Boolean) {
        dataStore.edit { it[Keys.LIQUID_GLASS] = enabled }
    }

    suspend fun setMd3NavBar(enabled: Boolean) {
        dataStore.edit { it[Keys.MD3_NAV_BAR] = enabled }
    }

    suspend fun setLiquidTabsNavBar(enabled: Boolean) {
        dataStore.edit { it[Keys.LIQUID_TABS_NAV_BAR] = enabled }
    }

    suspend fun setHideNavTabs(enabled: Boolean) {
        dataStore.edit { it[Keys.HIDE_NAV_TABS] = enabled }
    }

    suspend fun setUiHaptics(enabled: Boolean) {
        dataStore.edit { it[Keys.UI_HAPTICS] = enabled }
    }

    suspend fun setPredictiveBackGestures(enabled: Boolean) {
        dataStore.edit { it[Keys.PREDICTIVE_BACK_GESTURES] = enabled }
    }
    suspend fun setPredictiveBackBlur(enabled: Boolean) {
        dataStore.edit { it[Keys.PREDICTIVE_BACK_BLUR] = enabled }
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
            }
        }
    }

    suspend fun setAppIcon(icon: AppIcon) {
        dataStore.edit { it[Keys.APP_ICON] = icon.id }
    }
}

package com.lastwave.app.data.local

import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey

/**
 * In-app typeface selection (Settings -> Appearance -> App Font).
 *
 * [id] is persisted in DataStore (`lw_app_font`). [GOOGLE_SANS_FLEX] keeps the
 * app's signature variable font as the default; [SYSTEM] restores the device's
 * platform font (matching the old "Use Application Font" off-state).
 */
enum class AppFont(
    val id: String,
    val displayName: String,
) {
    GOOGLE_SANS_FLEX("google_sans_flex", "Google Sans Flex"),
    LOCAL("local_file", "Local font"),
    SYSTEM("system", "System Default"),
    INTER("inter", "Inter"),
    PLUS_JAKARTA_SANS("plus_jakarta_sans", "Plus Jakarta Sans"),
    DM_SANS("dm_sans", "DM Sans"),
    MANROPE("manrope", "Manrope"),
    OUTFIT("outfit", "Outfit"),
    SPACE_GROTESK("space_grotesk", "Space Grotesk"),
    RED_HAT_DISPLAY("red_hat_display", "Red Hat Display"),
    RUBIK("rubik", "Rubik"),
    WORK_SANS("work_sans", "Work Sans"),
    IBM_PLEX_SANS("ibm_plex_sans", "IBM Plex Sans"),
    MONTSERRAT("montserrat", "Montserrat"),
    NUNITO("nunito", "Nunito"),
    QUICKSAND("quicksand", "Quicksand"),
    RALEWAY("raleway", "Raleway"),
    BRICOLAGE_GROTESQUE("bricolage_grotesque", "Bricolage Grotesque"),
    FRAUNCES("fraunces", "Fraunces"),
    PLAYFAIR_DISPLAY("playfair_display", "Playfair Display"),
    SPACE_MONO("space_mono", "Space Mono");

    companion object {
        fun fromId(raw: String?, legacyUseCustomFont: Boolean = true): AppFont {
            if (raw == RETIRED_FONT) return GOOGLE_SANS_FLEX
            if (!raw.isNullOrBlank()) {
                entries.firstOrNull { it.id == raw }?.let { return it }
            }
            return if (legacyUseCustomFont) GOOGLE_SANS_FLEX else SYSTEM
        }
    }
}

private const val RETIRED_FONT = "ios_style"

// Also run after restoring an older backup. The personal file stays in noBackupFilesDir.
internal fun MutablePreferences.migrateRetiredFont() {
    val key = stringPreferencesKey("lw_app_font")
    if (asMap()[key] == RETIRED_FONT) {
        this[key] = AppFont.GOOGLE_SANS_FLEX.id
        this[booleanPreferencesKey("lw_use_custom_font")] = true
    }
}

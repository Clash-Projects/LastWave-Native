package com.lastwave.app.data.local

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
    IOS_STYLE("ios_style", "iOS style (Rounded + Inter)"),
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
            if (!raw.isNullOrBlank()) {
                entries.firstOrNull { it.id == raw }?.let { return it }
            }
            return if (legacyUseCustomFont) GOOGLE_SANS_FLEX else SYSTEM
        }
    }
}

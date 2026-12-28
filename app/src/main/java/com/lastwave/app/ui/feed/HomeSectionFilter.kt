package com.lastwave.app.ui.feed

import com.lastwave.app.ui.settings.ALL_DEFAULT_UNIVERSAL_SECTIONS

/**
 * Sections the user can configure in Home sections. Saved positions and old pins are
 * deliberately not part of it, so they cannot make an unlisted shelf look listed.
 */
internal fun homeSectionAllowlist(): Set<String> =
    ALL_DEFAULT_UNIVERSAL_SECTIONS.map { it.id }.toSet()

/**
 * True when [key] matches a section the user can configure in Home sections.
 * YouTube Music sends many shelves that are not in that list ("Pop", "Long listens"...);
 * those only render when the user opts into other shelves.
 */
internal fun isListedHomeSection(key: String, listedIds: Set<String>): Boolean {
    val target = key.trim().lowercase()
    if (target.isEmpty()) return false
    val targetTitle = target.removePrefix("yt:")
    return listedIds.any { rawId ->
        val id = rawId.trim().lowercase()
        if (id == target) return@any true
        if (!id.startsWith("yt:") || !target.startsWith("yt:")) return@any false
        val listedTitle = id.removePrefix("yt:")
        targetTitle.isNotEmpty() && listedTitle.isNotEmpty() &&
            (targetTitle.contains(listedTitle) || listedTitle.contains(targetTitle))
    }
}

internal fun isHomeSectionAllowed(
    key: String,
    listedIds: Set<String>,
    showUnlistedShelves: Boolean,
): Boolean = key.isNotBlank() && (showUnlistedShelves || isListedHomeSection(key, listedIds))

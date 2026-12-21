package com.lastwave.app.data.skin

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** The app around the player. Anything left null keeps LastWave's. */
data class SkinChrome(
    val navBar: SkinNav? = null,
    val sheet: SkinPanel? = null,
    val menu: SkinPanel? = null,
    val dialog: SkinPanel? = null,
    val background: SkinAppBackground? = null,
    val topBar: SkinTopBar = SkinTopBar.DEFAULT,
)

enum class SkinTab { FEED, STATS, PLAYLISTS }

enum class SkinNavLabels { NEVER, SELECTED, ALWAYS }

enum class SkinNavIndicator { PILL, DOT, LINE, GLOW, NONE }

/** [HIDDEN] drops the bar of pushed screens but keeps their buttons; the main tabs go compact instead. */
enum class SkinTopBar { DEFAULT, COMPACT, HIDDEN }

data class SkinNav(
    /** Tabs in order; those left out are hidden. Feed is always there: it leads to Settings. */
    val tabs: List<SkinTab> = SkinTab.entries,
    val icons: Map<SkinTab, String> = emptyMap(),
    /** Shown while the tab is open, instead of its picture in [icons]. */
    val activeIcons: Map<SkinTab, String> = emptyMap(),
    val labels: SkinNavLabels = SkinNavLabels.ALWAYS,
    val height: Float = 64f,
    /** Space at the sides; 0 runs the bar edge to edge behind the gesture area. */
    val margin: Float = 16f,
    val corner: Float = 24f,
    val background: SkinColor? = null,
    val colors: List<SkinColor> = emptyList(),
    val angle: Float = 0f,
    val glass: Boolean = false,
    val borderWidth: Float = 0f,
    val borderColor: SkinColor? = null,
    val ink: SkinColor? = null,
    val active: SkinColor? = null,
    val indicator: SkinNavIndicator = SkinNavIndicator.PILL,
    val indicatorColor: SkinColor? = null,
    val iconSize: Float = 24f,
) {
    /** Space above and below the bar. */
    val gap: Float get() = margin.coerceAtMost(12f)

    /** What lists and the mini player keep free above the system's own inset. */
    val clearance: Float get() = height + gap * 2 + 8f
}

/** A bottom sheet, dropdown menu or dialog. */
data class SkinPanel(
    val surface: SkinColor? = null,
    val ink: SkinColor? = null,
    val accent: SkinColor? = null,
    val corner: Float? = null,
    val borderWidth: Float = 0f,
    val borderColor: SkinColor? = null,
    /** How dark the app behind a sheet gets; like [handle], only sheets have it. */
    val dim: Float? = null,
    val handle: Boolean = true,
    val handleColor: SkinColor? = null,
)

data class SkinAppBackground(
    val background: SkinBackground,
    /** Tabs and routes it shows on; null for every screen that can take one. */
    val screens: Set<String>? = null,
) {
    fun covers(screen: String): Boolean = screen !in OwnBackdrop && (screens == null || screen in screens)

    private companion object {
        // Album, artist and playlist pages fade their cover into a solid page. The skin pages stay
        // plain so a skin can always be seen and switched off.
        val OwnBackdrop = setOf("album_detail", "artist_detail", "playlist_detail", "wrapped", "skins", "skin_edit")
    }
}

internal object SkinChromeParser {

    fun parse(root: JsonObject) = SkinChrome(
        navBar = root.part("navBar")?.let(::nav),
        sheet = root.part("sheet")?.let(::panel),
        menu = root.part("menu")?.let(::panel),
        dialog = root.part("dialog")?.let(::panel),
        background = root.part("appBackground")?.let(::appBackground),
        topBar = named<SkinTopBar>(root.string("topBar")) ?: SkinTopBar.DEFAULT,
    )

    private fun JsonObject.part(key: String) = obj(key)?.takeIf { it.bool("enabled") != false }

    private inline fun <reified T : Enum<T>> named(name: String?): T? =
        enumValues<T>().firstOrNull { it.name.equals(name?.trim(), ignoreCase = true) }

    private fun JsonObject.names(key: String): List<String>? =
        (this[key] as? JsonArray)?.take(32)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.trim()?.lowercase()?.take(32) }

    private fun JsonObject.color(key: String) = SkinParser.color(string(key))

    private fun JsonObject.border() = float("borderWidth")?.coerceIn(0f, 8f) ?: 0f

    private fun nav(o: JsonObject): SkinNav {
        val defaults = SkinNav()
        fun icons(key: String): Map<SkinTab, String> {
            val icons = o.obj(key) ?: return emptyMap()
            return SkinTab.entries.mapNotNull { tab -> icons.path(tab.name.lowercase())?.let { tab to it } }.toMap()
        }
        val fill = SkinParser.background(o)
        return SkinNav(
            tabs = o.names("tabs")?.mapNotNull { named<SkinTab>(it) }?.distinct()?.takeIf { it.isNotEmpty() }
                ?.let { if (SkinTab.FEED in it) it else listOf(SkinTab.FEED) + it } ?: defaults.tabs,
            icons = icons("icons"),
            activeIcons = icons("activeIcons"),
            labels = named<SkinNavLabels>(o.string("labels")) ?: defaults.labels,
            height = o.float("height")?.coerceIn(48f, 88f) ?: defaults.height,
            margin = o.float("margin")?.coerceIn(0f, 64f) ?: defaults.margin,
            corner = o.float("corner")?.coerceIn(0f, 44f) ?: defaults.corner,
            background = o.color("background"),
            colors = fill.colors,
            angle = fill.angle,
            glass = o.bool("glass") ?: defaults.glass,
            borderWidth = o.border(),
            borderColor = o.color("borderColor"),
            ink = o.color("ink"),
            active = o.color("active"),
            indicator = named<SkinNavIndicator>(o.string("indicator")) ?: defaults.indicator,
            indicatorColor = o.color("indicatorColor"),
            iconSize = o.float("iconSize")?.coerceIn(16f, 48f) ?: defaults.iconSize,
        )
    }

    private fun panel(o: JsonObject) = SkinPanel(
        surface = o.color("surface"),
        ink = o.color("ink"),
        accent = o.color("accent"),
        corner = o.float("corner")?.coerceIn(0f, 48f),
        borderWidth = o.border(),
        borderColor = o.color("borderColor"),
        dim = o.float("dim")?.coerceIn(0f, 1f),
        handle = o.bool("handle") ?: true,
        handleColor = o.color("handleColor"),
    )

    private fun appBackground(o: JsonObject): SkinAppBackground? {
        val background = SkinParser.background(o)
        if (background.type == SkinBackgroundType.DEFAULT) return null
        // A sharp cover behind lists is noise, so it is blurred unless the skin says how much.
        val blurCover = background.type == SkinBackgroundType.ARTWORK && o.float("blur") == null
        return SkinAppBackground(if (blurCover) background.copy(blur = 60f) else background, o.names("screens")?.toSet())
    }
}

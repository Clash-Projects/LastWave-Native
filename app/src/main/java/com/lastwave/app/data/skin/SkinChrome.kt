package com.lastwave.app.data.skin

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.floatOrNull

/** The app around the player. Anything left null keeps LastWave's. */
data class SkinChrome(
    val navBar: SkinNav? = null,
    val sheet: SkinPanel? = null,
    val menu: SkinPanel? = null,
    val dialog: SkinPanel? = null,
    val background: SkinAppBackground? = null,
    val topBar: SkinTopBar = SkinTopBar.DEFAULT,
    /** The rest below is read from `theme` and `miniPlayer`. */
    val detailLayout: SkinDetailLayout = SkinDetailLayout.DEFAULT,
    val dropdown: SkinDropdown = SkinDropdown.DEFAULT,
    /** Pictures for the arrow of a dropdown trigger, closed and open. */
    val chevron: String? = null,
    val chevronOpen: String? = null,
    val coverShaders: List<SkinShaderRule> = emptyList(),
    val screenShaders: List<SkinShaderRule> = emptyList(),
    val miniGlass: SkinGlass? = null,
)

/** How album and playlist pages lay out their header and songs. */
enum class SkinDetailLayout { DEFAULT, TERMINAL, COMPACT }

enum class SkinDropdown { DEFAULT, OUTLINED }

/** One of several shaders for a place; the first whose [condition] holds is drawn. */
data class SkinShaderRule(val shader: SkinShaderRef, val condition: SkinCondition? = null)

/** The first rule that holds, else [fallback], the place's single shader. */
fun List<SkinShaderRule>.pick(fallback: SkinShaderRef?, state: (String) -> String?): SkinShaderRef? =
    firstOrNull { it.condition?.holds(state) != false }?.shader ?: fallback

/** Blurred backdrop behind a bar; [shader] reads it as `content`. [bindings] are uniforms fed from settings by id. */
data class SkinGlass(
    val shader: SkinShaderRef? = null,
    val blur: Float = 16f,
    /** How far past its edges the backdrop is read, so the blur does not fade at them. */
    val margin: Float = 0f,
    /** Laid over the blur, and the whole fill where there is no blur. */
    val tint: SkinColor? = null,
    val bindings: Map<String, String> = emptyMap(),
)

/** Buttons on [SkinNav] that open a page instead of a tab. */
enum class SkinNavPage { SEARCH, DISCOVER, SETTINGS }

data class SkinNavButton(val page: SkinNavPage, val icon: String? = null)

enum class SkinBubbleLayout { STACK, PILL, CARD, GRID }

/** A free-form element's menu, drawn by the skin instead of as a dropdown. */
data class SkinBubble(
    val layout: SkinBubbleLayout = SkinBubbleLayout.STACK,
    val columns: Int = 3,
    val dim: Float = 0.3f,
    /** Blur behind it, Android 12 and newer. */
    val blur: Float = 0f,
    val fill: SkinColor? = null,
    val ink: SkinColor? = null,
    val corner: Float = 20f,
    val borderWidth: Float = 0f,
    val borderColor: SkinColor? = null,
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
    /** Drawn over the fill and under the tabs. */
    val shader: SkinShaderRef? = null,
    /** Tab animations by moment: `press`, `select`, and `idle` looping while selected. */
    val animations: Map<String, SkinAnimation> = emptyMap(),
    /** The collapsed bar takes the mini player into it instead of a separate pill. */
    val mergeMini: Boolean = false,
    val standalone: SkinNavButton? = null,
    /** Set when `glass` is an object: the skin's own glass instead of LastWave's. */
    val glassLook: SkinGlass? = null,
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
        detailLayout = named<SkinDetailLayout>(root.obj("theme")?.string("detailLayout")) ?: SkinDetailLayout.DEFAULT,
        dropdown = named<SkinDropdown>(root.obj("theme")?.string("dropdown")) ?: SkinDropdown.DEFAULT,
        chevron = root.obj("theme")?.obj("chevron")?.path("closed"),
        chevronOpen = root.obj("theme")?.obj("chevron")?.path("open"),
        coverShaders = shaderRules(root.obj("theme")?.get("coverShaders")),
        screenShaders = shaderRules(root.obj("theme")?.get("screenShaders")),
        miniGlass = root.part("miniPlayer")?.obj("glass")?.let(::glass),
    )

    /** Up to 8 of `{ "shader", "when" }`; one without a `when` always holds. */
    fun shaderRules(element: JsonElement?): List<SkinShaderRule> =
        (element as? JsonArray)?.take(8)?.mapNotNull { rule ->
            val o = rule as? JsonObject ?: return@mapNotNull null
            val shader = SkinParser.shader(o["shader"]) ?: return@mapNotNull null
            val condition = o.string("when")?.let { SkinCondition.parse(it) ?: return@mapNotNull null }
            SkinShaderRule(shader, condition)
        } ?: emptyList()

    fun glass(o: JsonObject): SkinGlass {
        val uniforms = o.obj("uniforms")?.entries?.take(16)?.mapNotNull { (name, value) ->
            (value as? JsonPrimitive)?.floatOrNull?.takeIf { it.isFinite() }?.let { name.take(32) to it }
        }?.toMap().orEmpty()
        return SkinGlass(
            shader = SkinParser.shader(o["shader"])?.let { it.copy(uniforms = it.uniforms + uniforms) },
            blur = o.float("blur")?.coerceIn(0f, 64f) ?: 16f,
            margin = o.float("margin")?.coerceIn(0f, 32f) ?: 0f,
            tint = o.color("tint"),
            // `"glow"` or `"$glow"`; a `$` one the settings already filled in is a plain number and goes nowhere.
            bindings = o.obj("bindings")?.entries?.take(16)?.mapNotNull { (uniform, value) ->
                (value as? JsonPrimitive)?.takeIf { it.isString }?.content?.removePrefix("$")?.lowercase()?.take(32)
                    ?.takeIf { it.isNotEmpty() }?.let { uniform.take(32) to it }
            }?.toMap() ?: emptyMap(),
        )
    }

    fun bubble(o: JsonObject?): SkinBubble? {
        if (o == null) return null
        return SkinBubble(
            layout = named<SkinBubbleLayout>(o.string("layout")) ?: SkinBubbleLayout.STACK,
            columns = o.float("columns")?.toInt()?.coerceIn(1, 6) ?: 3,
            dim = o.float("dim")?.coerceIn(0f, 1f) ?: 0.3f,
            blur = o.float("blur")?.coerceIn(0f, 64f) ?: 0f,
            fill = o.color("fill"),
            ink = o.color("ink"),
            corner = o.float("corner")?.coerceIn(0f, 48f) ?: 20f,
            borderWidth = o.border(),
            borderColor = o.color("borderColor"),
        )
    }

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
            glass = o.bool("glass") ?: (o["glass"] is JsonObject),
            borderWidth = o.border(),
            borderColor = o.color("borderColor"),
            ink = o.color("ink"),
            active = o.color("active"),
            indicator = named<SkinNavIndicator>(o.string("indicator")) ?: defaults.indicator,
            indicatorColor = o.color("indicatorColor"),
            iconSize = o.float("iconSize")?.coerceIn(16f, 48f) ?: defaults.iconSize,
            shader = SkinParser.shader(o["shader"]),
            animations = SkinMotionParser.animations(o.obj("animations")).filterKeys { it in TabMoments },
            mergeMini = o.bool("mergeMini") ?: false,
            standalone = standalone(o["standalone"]),
            glassLook = o.obj("glass")?.let(::glass),
        )
    }

    /** `"search"` or `{ "page": "search", "icon": "icons/search.png" }`. */
    private fun standalone(element: JsonElement?): SkinNavButton? {
        val o = element as? JsonObject
        val page = named<SkinNavPage>(o?.string("page") ?: (element as? JsonPrimitive)?.takeIf { it.isString }?.content) ?: return null
        return SkinNavButton(page, o?.path("icon"))
    }

    private val TabMoments = setOf("press", "select", "idle")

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

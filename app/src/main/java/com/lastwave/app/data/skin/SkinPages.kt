package com.lastwave.app.data.skin

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** The app pages a skin may stand in for. Settings, sign-in and Skins are not here, so none can lock the user in. */
enum class SkinReplace(val hasSubject: Boolean = false) { HOME, LIBRARY, ALBUM(true), ARTIST(true), PLAYLIST(true), SEARCH }

/** A page described as blocks in a scrolling list. */
data class SkinAppPage(
    val id: String,
    val title: String,
    val blocks: List<SkinPageBlock>,
    val background: SkinBackground = SkinBackground(),
    val header: Boolean = true,
    /** The app page this one stands in for; null is a page of its own, opened with `page:<id>`. */
    val replace: SkinReplace? = null,
)

enum class SkinPageBlockType {
    HEADING, TEXT, PICTURE, BUTTON, DIVIDER, SPACE, CARD, ROW, COLUMN, TABS,
    SEARCH, PLAYING, LINKS, STATS,
    SONGS, ALBUMS, ARTISTS, PLAYLISTS,
    /** These three show the open album, artist or playlist. */
    COVER, HEADER, BIO;

    val isList get() = this == SONGS || this == ALBUMS || this == ARTISTS || this == PLAYLISTS
    val holdsBlocks get() = this == CARD || this == ROW || this == COLUMN
    /** Says nothing by itself: a page of only these has nothing to show. */
    val isFiller get() = this == DIVIDER || this == SPACE
}

/** Where a list gets its items. [THIS] is the open album, artist or playlist; [RESULTS] the running search. */
enum class SkinSource { LIKED, DOWNLOADS, LOCAL, RECENT, TOP, QUEUE, FEED, LIBRARY, SINGLES, THIS, RESULTS }

enum class SkinListLayout { LIST, GRID, ROW }

/** Everything a block may open or do. Only names in this list work, so a skin can never reach another screen. */
enum class SkinRoute {
    SEARCH, DISCOVER, GENRES, MOODS, STATS, DOWNLOADS, PODCASTS, RELEASES, LIKED, LOCAL, SETTINGS, SKINS, PLAYER,
    PAGE, PLAY, SHUFFLE, BACK,
}

/** [page] is set for [SkinRoute.PAGE] only. */
data class SkinPageGo(val route: SkinRoute, val page: String? = null)

data class SkinPageBlock(
    val type: SkinPageBlockType,
    val condition: SkinCondition? = null,
    /** A heading's, text's or button's words, or the title over a list. */
    val text: String = "",
    val size: Float? = null,
    val bold: Boolean? = null,
    val align: SkinAlign = SkinAlign.START,
    val color: SkinColor? = null,
    val fill: SkinColor? = null,
    val image: String? = null,
    val height: Float? = null,
    /** Null keeps the app's own corner for this kind of block. */
    val corner: Float? = null,
    val padding: Float = 16f,
    val gap: Float = 8f,
    /** Share of a row's width; 0 fits the content. */
    val weight: Float = 1f,
    val go: SkinPageGo? = null,
    val children: List<SkinPageBlock> = emptyList(),
    val source: SkinSource? = null,
    val layout: SkinListLayout = SkinListLayout.LIST,
    val columns: Int = 2,
    /** Null shows everything the source has. */
    val limit: Int? = null,
    val covers: Boolean = true,
    val links: List<SkinPageGo> = emptyList(),
    /** The skin's choice setting the tabs switch, without its `$`. */
    val setting: String? = null,
)

/** A short intro on a cold start: a picture, lines typed out, or both. */
data class SkinStartup(
    val image: String? = null,
    val lines: List<String> = emptyList(),
    val seconds: Float = 1.5f,
    val background: SkinColor? = null,
    val color: SkinColor? = null,
    val font: String? = null,
    val size: Float = 16f,
    /** Plays before the lines, for [shaderSeconds] of the intro. */
    val shader: SkinShaderRef? = null,
    val shaderSeconds: Float = 0f,
    val cursor: Boolean = false,
    /** Time per typed letter; null spreads the typing over most of the intro. */
    val letterMs: Int? = null,
)

/** The blocks that apply right now and have something to show, with the rest taken out at every level. */
fun SkinAppPage.visibleBlocks(skin: Skin): List<SkinPageBlock> {
    fun visible(block: SkinPageBlock): SkinPageBlock? {
        if (block.condition?.holds { name -> skin.values[name.removePrefix("$")].takeIf { name.startsWith("$") } } == false) return null
        return when {
            block.type.holdsBlocks ->
                block.copy(children = block.children.mapNotNull(::visible)).takeIf { it.children.any { child -> !child.type.isFiller } }
            block.go?.page != null && skin.pages.none { it.id == block.go.page && it.replace == null } -> null
            block.type == SkinPageBlockType.TABS -> block.takeIf { skin.settings.any { it.id == block.setting && it.choices.isNotEmpty() } }
            block.type == SkinPageBlockType.PICTURE -> block.takeIf { skin.file(it.image) != null }
            else -> block
        }
    }
    return blocks.mapNotNull(::visible).takeIf { list -> list.any { !it.type.isFiller } } ?: emptyList()
}

internal object SkinPagesParser {
    private const val MAX_PAGES = 12
    private const val MAX_BLOCKS = 60
    private const val MAX_CHILDREN = 12
    private const val MAX_DEPTH = 4

    fun pages(element: JsonElement?): List<SkinAppPage> =
        (element as? JsonArray)?.take(MAX_PAGES)?.mapNotNull { (it as? JsonObject)?.let(::page) }?.distinctBy { it.id } ?: emptyList()

    private fun page(o: JsonObject): SkinAppPage? {
        val id = SkinParser.safeId(o.string("id")) ?: return null
        val replace = when (o.string("replace")?.lowercase()) {
            null -> null
            "home", "feed" -> SkinReplace.HOME
            "library", "playlists" -> SkinReplace.LIBRARY
            "album" -> SkinReplace.ALBUM
            "artist" -> SkinReplace.ARTIST
            "playlist" -> SkinReplace.PLAYLIST
            "search" -> SkinReplace.SEARCH
            // A page meant for somewhere we don't allow has no way in, so it is not kept.
            else -> return null
        }
        return SkinAppPage(
            id = id,
            title = o.string("title")?.take(48).orEmpty(),
            blocks = blocks(o["blocks"], replace, MAX_BLOCKS, 1),
            background = SkinParser.background(o.obj("background")),
            header = o.bool("header") ?: true,
            replace = replace,
        ).takeIf { it.blocks.isNotEmpty() }
    }

    private fun blocks(element: JsonElement?, page: SkinReplace?, max: Int, depth: Int): List<SkinPageBlock> =
        (element as? JsonArray)?.take(max)?.mapNotNull { (it as? JsonObject)?.let { o -> block(o, page, depth) } } ?: emptyList()

    private fun block(o: JsonObject, page: SkinReplace?, depth: Int): SkinPageBlock? {
        val type = when (val name = o.string("type")?.lowercase()) {
            "nowplaying", "now_playing" -> SkinPageBlockType.PLAYING
            "searchbar", "search_bar" -> SkinPageBlockType.SEARCH
            "library" -> SkinPageBlockType.LINKS
            else -> SkinPageBlockType.entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: return null
        }
        // An unreadable `when` hides the block: showing it would be a guess.
        val condition = if ("when" in o) SkinCondition.parse(o.string("when")) ?: return null else null
        val text = o.string("text")?.take(400).orEmpty()
        val image = o.path("image")
        val go = go(o.string("go"), page)
        val setting = o.string("setting")?.removePrefix("$")?.lowercase()?.take(32)?.takeIf { it.isNotEmpty() }
        val children = if (type.holdsBlocks && depth < MAX_DEPTH) blocks(o["blocks"], page, MAX_CHILDREN, depth + 1) else emptyList()
        val source = if (type.isList) source(type, o.string("source"), page) ?: return null else null
        val usable = when (type) {
            SkinPageBlockType.HEADING, SkinPageBlockType.TEXT -> text.isNotBlank()
            SkinPageBlockType.PICTURE -> image != null
            SkinPageBlockType.BUTTON -> text.isNotBlank() && go != null
            SkinPageBlockType.CARD, SkinPageBlockType.ROW, SkinPageBlockType.COLUMN -> children.isNotEmpty()
            SkinPageBlockType.TABS -> setting != null
            SkinPageBlockType.COVER, SkinPageBlockType.HEADER, SkinPageBlockType.BIO -> page?.hasSubject == true
            else -> true
        }
        if (!usable) return null
        return SkinPageBlock(
            type = type,
            condition = condition,
            text = text,
            size = o.float("size")?.coerceIn(8f, 96f),
            bold = o.bool("bold"),
            align = if (o.string("align")?.lowercase() == "center") SkinAlign.CENTER else SkinAlign.START,
            color = SkinParser.color(o.string("color")),
            fill = SkinParser.color(o.string("background")),
            image = image,
            height = o.float("height")?.coerceIn(1f, 800f),
            corner = o.float("corner")?.coerceIn(0f, 200f),
            padding = o.float("padding")?.coerceIn(0f, 64f) ?: 16f,
            gap = o.float("gap")?.coerceIn(0f, 64f) ?: 8f,
            weight = o.float("weight")?.coerceIn(0f, 10f) ?: 1f,
            go = go,
            children = children,
            source = source,
            layout = when (o.string("layout")?.lowercase()) {
                "grid" -> SkinListLayout.GRID
                "row" -> SkinListLayout.ROW
                else -> SkinListLayout.LIST
            },
            columns = o.float("columns")?.toInt()?.coerceIn(2, 6) ?: 2,
            limit = o.float("limit")?.toInt()?.coerceIn(1, 500)
                ?: 20.takeIf { source != SkinSource.THIS && source != SkinSource.SINGLES && source != SkinSource.RESULTS },
            covers = o.bool("covers") ?: true,
            links = if (type != SkinPageBlockType.LINKS) emptyList() else {
                (o["links"] as? JsonArray)?.take(12)?.mapNotNull { go((it as? JsonPrimitive)?.contentOrNull, page = null) }
                    ?.filter { it.route != SkinRoute.PAGE && it.route != SkinRoute.BACK }?.takeIf { it.isNotEmpty() }
                    ?: DefaultLinks
            },
            setting = setting,
        )
    }

    /** The named source when this kind of list has it on this page, else the natural one; null when there is none. */
    private fun source(type: SkinPageBlockType, name: String?, page: SkinReplace?): SkinSource? {
        val available = when (type) {
            SkinPageBlockType.SONGS -> listOf(
                SkinSource.RECENT, SkinSource.LIKED, SkinSource.DOWNLOADS, SkinSource.LOCAL, SkinSource.TOP, SkinSource.QUEUE, SkinSource.FEED,
            )
            SkinPageBlockType.PLAYLISTS -> listOf(SkinSource.LIBRARY, SkinSource.FEED)
            else -> listOf(SkinSource.TOP, SkinSource.FEED)
        }
        val own = when {
            page == SkinReplace.SEARCH -> listOf(SkinSource.RESULTS)
            page?.hasSubject != true -> emptyList()
            type == SkinPageBlockType.SONGS -> listOf(SkinSource.THIS)
            type == SkinPageBlockType.ALBUMS && page == SkinReplace.ARTIST -> listOf(SkinSource.THIS, SkinSource.SINGLES)
            type == SkinPageBlockType.ALBUMS && page == SkinReplace.ALBUM -> listOf(SkinSource.THIS)
            type == SkinPageBlockType.ARTISTS && page == SkinReplace.ARTIST -> listOf(SkinSource.THIS)
            else -> emptyList()
        }
        val all = own + available
        if (name == null) return all.first()
        return all.firstOrNull { it.name.equals(name, ignoreCase = true) }
    }

    /** A name from [SkinRoute], or `page:<id>`; `play` and `shuffle` need an open album, artist or playlist. */
    fun go(name: String?, page: SkinReplace?): SkinPageGo? {
        if (name == null) return null
        if (name.startsWith("page:")) return SkinParser.safeId(name.removePrefix("page:"))?.let { SkinPageGo(SkinRoute.PAGE, it) }
        val route = SkinRoute.entries.firstOrNull { it != SkinRoute.PAGE && it.name.equals(name, ignoreCase = true) } ?: return null
        val needsSubject = route == SkinRoute.PLAY || route == SkinRoute.SHUFFLE
        return SkinPageGo(route).takeIf { !needsSubject || page?.hasSubject == true }
    }

    fun startup(o: JsonObject?): SkinStartup? {
        if (o == null) return null
        return SkinStartup(
            image = o.path("image"),
            lines = (o["lines"] as? JsonArray)?.take(12)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.take(80) } ?: emptyList(),
            seconds = o.float("seconds")?.coerceIn(0.5f, 3f) ?: 1.5f,
            background = SkinParser.color(o.string("background")),
            color = SkinParser.color(o.string("color")),
            font = o.path("font"),
            size = o.float("size")?.coerceIn(8f, 64f) ?: 16f,
            shader = SkinParser.shader(o["shader"]),
            shaderSeconds = o.float("shaderSeconds")?.coerceIn(0f, 2f) ?: if (o["shader"] != null) 0.8f else 0f,
            cursor = o.bool("cursor") ?: false,
            letterMs = o.float("letterMs")?.toInt()?.coerceIn(5, 200),
        ).let { if (it.shader == null) it.copy(shaderSeconds = 0f) else it }
            .takeIf { it.image != null || it.lines.isNotEmpty() || it.shader != null }
    }

    private val DefaultLinks = listOf(SkinRoute.LIKED, SkinRoute.DOWNLOADS, SkinRoute.LOCAL, SkinRoute.STATS).map { SkinPageGo(it) }
}

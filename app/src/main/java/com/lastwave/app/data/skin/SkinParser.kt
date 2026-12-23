package com.lastwave.app.data.skin

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.floatOrNull
import java.io.File

/**
 * Reads `skin.json`. A skin comes from anywhere, so every number is clamped,
 * every string is capped, and unknown keys or bad values fall back to LastWave's
 * own look instead of failing the whole skin.
 */
object SkinParser {

    const val MANIFEST = "skin.json"
    const val FORMAT = 1

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    class InvalidSkin(message: String) : Exception(message)

    /** [saved] and [choice] are what the user picked for a setting and an option, null for the skin's own default. */
    fun parse(
        text: String,
        dir: File,
        fallbackId: String,
        saved: (String) -> String? = { null },
        pick: SkinPlayerPick = SkinPlayerPick(),
        choice: (String) -> Boolean? = { null },
    ): Skin {
        val manifest = readManifest(text)
            ?: throw InvalidSkin("skin.json is not a JSON object")
        val (options, settings, values, root) = resolve(manifest, saved, choice, pick)
        val players = SkinPlayers.resolve(root, pick)
        val format = root.float("format")?.toInt() ?: FORMAT
        if (format > FORMAT) throw InvalidSkin("skin needs a newer LastWave (format $format)")
        val name = root.string("name")?.take(48)?.takeIf { it.isNotBlank() }
            ?: throw InvalidSkin("skin.json has no name")
        return Skin(
            id = safeId(root.string("id")) ?: safeId(fallbackId) ?: "skin",
            name = name,
            author = root.string("author")?.take(48),
            version = root.string("version")?.take(16),
            dir = dir,
            theme = theme(root["theme"] as? JsonObject),
            player = players.spec?.takeIf { it.bool("enabled") != false }?.let(::player),
            mini = (root["miniPlayer"] as? JsonObject)?.takeIf { it.bool("enabled") != false }?.let(::mini),
            preview = root.path("preview"),
            description = root.string("description")?.trim()?.take(600)?.ifEmpty { null },
            options = options,
            pages = SkinPagesParser.pages(root["pages"]),
            startup = SkinPagesParser.startup(root.obj("startup")),
            chrome = SkinChromeParser.parse(root),
            values = values,
            settings = settings,
            code = SkinCodeRef.parse(root.obj("code")),
            players = players.choices,
            playerId = players.player,
            variantId = players.variant,
            sheets = SkinPlayers.sheets(root["sheets"]),
            looks = SkinLooks.parse(root.obj("looks")),
        )
    }

    internal data class Resolved(val options: List<SkinOption>, val settings: List<SkinSetting>, val values: Map<String, String>, val root: JsonObject)

    /** [manifest] with the user's options and settings applied: what [parse] reads. */
    internal fun resolve(
        manifest: JsonObject,
        saved: (String) -> String?,
        choice: (String) -> Boolean?,
        pick: SkinPlayerPick = SkinPlayerPick(),
    ): Resolved {
        val options = ((manifest["options"] as? JsonArray)?.take(16) ?: emptyList()).mapNotNull { element ->
            val o = element as? JsonObject ?: return@mapNotNull null
            val id = safeId(o.string("id")) ?: return@mapNotNull null
            val on = choice(id) ?: o.bool("default") ?: true
            o to SkinOption(id, o.string("name")?.take(48)?.takeIf { it.isNotBlank() } ?: id, on)
        }.distinctBy { it.second.id }
        // Each option changes the manifest before it is read, so it can switch anything a skin can say.
        val optioned = options.fold(manifest) { merged, (o, option) -> merge(merged, o.obj(if (option.on) "on" else "off")) }
        val settings = readSettings(manifest)
        // The picked sub-style may hold some settings, so it is found before they are filled in.
        val held = SkinPlayers.resolve(optioned, pick).held
        val values = settings.associate { it.id to (held[it.id]?.let(it::valid) ?: it.clean(saved(it.id))) }
        return Resolved(options.map { it.second }, settings, values, applySettings(optioned, settings, values))
    }

    /** JSON Merge Patch: objects merge, null removes, anything else replaces. */
    fun merge(base: JsonObject, patch: JsonObject?): JsonObject {
        if (patch == null) return base
        val merged = base.toMutableMap()
        for ((key, value) in patch) {
            when (value) {
                JsonNull -> merged.remove(key)
                is JsonObject -> merged[key] = merge(merged[key] as? JsonObject ?: JsonObject(emptyMap()), value)
                else -> merged[key] = value
            }
        }
        return JsonObject(merged)
    }

    /** A patch for [merge] that sets one value, named by its dotted path; `JsonNull` removes it. */
    fun patchOf(path: String, value: JsonElement): JsonObject =
        path.split('.').dropLast(1).foldRight(JsonObject(mapOf(path.substringAfterLast('.') to value))) { key, inner ->
            JsonObject(mapOf(key to inner))
        }

    fun readManifest(text: String): JsonObject? = runCatching { json.parseToJsonElement(text) }.getOrNull() as? JsonObject

    /** Lower-case letters, digits, dot, dash and underscore only, so an id is always a safe folder name. */
    fun safeId(raw: String?): String? = raw?.lowercase()
        ?.map { if (it in 'a'..'z' || it in '0'..'9' || it == '.' || it == '-' || it == '_') it else '-' }
        ?.joinToString("")?.trim('-', '.')?.take(48)?.takeIf { it.isNotEmpty() }

    /** `#RGB`, `#RRGGBB` or `#AARRGGBB`; anything else is null. */
    fun color(raw: String?): SkinColor? {
        val hex = raw?.trim()?.removePrefix("#") ?: return null
        if (hex.any { it.digitToIntOrNull(16) == null }) return null
        val argb = when (hex.length) {
            3 -> 0xFF000000L or hex.map { "$it$it" }.joinToString("").toLong(16)
            6 -> 0xFF000000L or hex.toLong(16)
            8 -> hex.toLong(16)
            else -> return null
        }
        return SkinColor(argb)
    }

    private fun theme(o: JsonObject?): SkinTheme {
        if (o == null) return SkinTheme()
        val colors = o["colors"] as? JsonObject
        val shared = colors(colors)
        return SkinTheme(
            dark = colors(colors?.obj("dark"), shared),
            light = colors(colors?.obj("light"), shared),
            corners = when (o.string("corners")?.lowercase()) {
                "square" -> SkinCorners.SQUARE
                "round", "pill" -> SkinCorners.ROUND
                else -> SkinCorners.DEFAULT
            },
            cornerScale = o.float("cornerScale")?.coerceIn(0f, 2f) ?: 1f,
            font = o.path("font"),
            outline = o.float("outline")?.coerceIn(0f, 4f) ?: 0f,
            glass = o.bool("glass") ?: true,
            coverTint = o.bool("coverTint") ?: true,
            motion = when (o.string("motion")?.lowercase()) {
                "fade" -> SkinMotion.FADE
                "cut", "none" -> SkinMotion.CUT
                "flicker" -> SkinMotion.FLICKER
                "glitch" -> SkinMotion.GLITCH
                else -> SkinMotion.DEFAULT
            },
            motionFps = o.float("motionFps")?.toInt()?.coerceIn(4, 30) ?: 12,
            press = if (o.string("press")?.lowercase() == "flicker") SkinPress.FLICKER else SkinPress.DEFAULT,
            lyrics = lyrics(o["lyrics"]),
            queue = queue(o["queue"]),
            sounds = o.obj("sounds")?.let { sounds ->
                SkinSound.entries.mapNotNull { role -> sounds.path(role.name.lowercase())?.let { role to it } }.toMap()
            } ?: emptyMap(),
            soundVolume = o.float("soundVolume")?.coerceIn(0f, 1f) ?: 0.5f,
            screenShader = shader(o["screenShader"]),
            lyricsLook = if (style(o["lyrics"]) == "custom") lyricsLook(o.obj("lyrics")) else null,
            queueLook = if (style(o["queue"]) == "custom") queueLook(o.obj("queue")) else null,
            coverShader = shader(o["coverShader"]),
        )
    }

    /** `"terminal"` or `{ "style": "terminal", "header": ..., "prompt": ..., ... }`. */
    private fun lyrics(element: JsonElement?): SkinLyrics? {
        val o = element as? JsonObject
        if (style(element) != "terminal") return null
        val defaults = SkinLyrics()
        return SkinLyrics(
            header = o?.string("header")?.take(40) ?: defaults.header,
            prompt = o?.string("prompt")?.take(8) ?: defaults.prompt,
            timestamps = o?.bool("timestamps") ?: defaults.timestamps,
            cursor = o?.bool("cursor") ?: defaults.cursor,
            transport = o?.bool("transport") ?: defaults.transport,
            tools = o?.bool("tools") ?: defaults.tools,
        )
    }

    /** `"tree"` or `{ "style": "tree", "header": ... }`. */
    private fun queue(element: JsonElement?): SkinQueue? {
        if (style(element) != "tree") return null
        val o = element as? JsonObject
        val defaults = SkinQueue()
        return SkinQueue(o?.string("header")?.take(40) ?: defaults.header, o?.bool("reorder") ?: defaults.reorder)
    }

    /** A page's style, written alone or as the `style` of an object. */
    private fun style(element: JsonElement?): String? =
        ((element as? JsonObject)?.string("style") ?: (element as? JsonPrimitive)?.contentOrNull)?.lowercase()

    private fun colors(o: JsonObject?, base: SkinColors = SkinColors()): SkinColors {
        if (o == null) return base
        fun c(key: String, fallback: SkinColor?) = color(o.string(key)) ?: fallback
        return SkinColors(
            background = c("background", base.background),
            surface = c("surface", base.surface),
            container = c("container", base.container),
            ink = c("ink", base.ink),
            muted = c("muted", base.muted),
            accent = c("accent", base.accent),
            onAccent = c("onAccent", base.onAccent),
            line = c("line", base.line),
            error = c("error", base.error),
        )
    }

    private fun player(o: JsonObject): SkinPlayer {
        val layout = (o["layout"] as? JsonArray)?.mapNotNull { element ->
            part((element as? JsonPrimitive)?.contentOrNull)?.takeIf { it !in FreeOnly }
        }?.take(16)?.takeIf { it.isNotEmpty() } ?: DefaultLayout
        val controls = o.obj("controls")
        return SkinPlayer(
            layout = layout,
            pages = if (o.bool("free") == false) emptyList() else rawPages(o).map(::elements).filter { it.isNotEmpty() },
            background = background(o.obj("background")),
            foreground = color(o.string("foreground")),
            accent = color(o.string("accent")),
            artwork = artwork(o.obj("artwork")),
            info = info(o.obj("info")),
            seekbar = when (o.string("seekbar")?.lowercase()) {
                "wavy" -> SkinSeekbar.WAVY
                "waveform" -> SkinSeekbar.WAVEFORM
                else -> SkinSeekbar.DEFAULT
            },
            controls = SkinControls(
                size = controls?.float("size")?.coerceIn(48f, 120f) ?: 72f,
                icons = controls?.obj("icons")?.let { icons ->
                    SkinIcon.entries.mapNotNull { role -> icons.path(role.name.lowercase())?.let { role to it } }.toMap()
                } ?: emptyMap(),
            ),
            visualizer = visualizer(o.obj("visualizer")),
            overlay = o.path("overlay"),
            backgroundShader = shader(o["backgroundShader"]),
            animations = SkinMotionParser.animations(o.obj("animations")),
            menu = SkinPlayers.menu(o["menu"]),
            landscapePages = when (val sideways = o["landscape"]) {
                is JsonObject -> rawPages(sideways)
                is JsonArray -> listOf(sideways)
                else -> emptyList()
            }.map(::elements).filter { it.isNotEmpty() },
            // Said outright, or meant by anything that asks which way up the phone is or turns it.
            landscapeReady = o.bool("landscape") ?: o.toString().lowercase().let { "landscape" in it || RotateAction in it },
        )
    }

    private fun part(name: String?): SkinPlayerElement? = when (name?.lowercase()) {
        "topbar", "top_bar", "header" -> SkinPlayerElement.TOP_BAR
        "artwork", "cover" -> SkinPlayerElement.ARTWORK
        "info", "title" -> SkinPlayerElement.INFO
        "seekbar", "progress" -> SkinPlayerElement.SEEKBAR
        "controls", "transport" -> SkinPlayerElement.CONTROLS
        "actions" -> SkinPlayerElement.ACTIONS
        "spacer" -> SkinPlayerElement.SPACER
        "visualizer" -> SkinPlayerElement.VISUALIZER
        "text" -> SkinPlayerElement.TEXT
        "image" -> SkinPlayerElement.IMAGE
        "box" -> SkinPlayerElement.BOX
        "surface" -> SkinPlayerElement.SURFACE
        "lyrics" -> SkinPlayerElement.LYRICS
        "queue" -> SkinPlayerElement.QUEUE
        "shader" -> SkinPlayerElement.SHADER
        else -> null
    }

    private fun elements(list: JsonElement?): List<SkinElement> = SkinNest().elements(list)

    /** A player's free-form pages as written: `pages`, or `elements` as the only one. */
    fun rawPages(player: JsonObject): List<JsonElement> =
        (player["pages"] as? JsonArray)?.take(5) ?: listOfNotNull(player["elements"])

    fun element(o: JsonObject, nest: SkinNest = SkinNest()): SkinElement? {
        if (!nest.take()) return null
        val type = (blockType(o) ?: part(o.string("type")))?.takeIf { it != SkinPlayerElement.SPACER || nest.inside } ?: return null
        return SkinElement(
            type = type,
            x = o.float("x")?.coerceIn(-0.5f, 1.5f) ?: 0.5f,
            y = o.float("y")?.coerceIn(-0.5f, 1.5f) ?: 0.5f,
            width = o.float("width")?.coerceIn(0.02f, 2f),
            height = o.float("height")?.coerceIn(0.005f, 2f),
            limits = SkinLimits(limit(o, "minWidth"), limit(o, "maxWidth"), limit(o, "minHeight"), limit(o, "maxHeight")),
            shrink = o.bool("shrink") ?: false,
            rotation = o.float("rotation")?.mod(360f) ?: 0f,
            alpha = o.float("alpha")?.coerceIn(0f, 1f) ?: 1f,
            loop = loop(o["animation"]),
            text = (o.string("text") ?: if (o.string("type")?.lowercase() == "time") "{time}" else "").take(200),
            textSize = o.float("textSize")?.coerceIn(6f, 160f) ?: 16f,
            bold = o.bool("bold") ?: false,
            align = if (o.string("align")?.lowercase() == "start") SkinAlign.START else SkinAlign.CENTER,
            font = o.path("font"),
            color = color(o.string("color")),
            corner = o.float("corner")?.coerceIn(0f, 200f) ?: 0f,
            image = o.path("image"),
            activeImage = o.path("activeImage"),
            action = action(o.string("action")),
            toggle = toggle(o.string("action")),
            menu = (o["menu"] as? JsonArray ?: o.obj("menu")?.get("items") as? JsonArray)?.take(12)?.mapNotNull { item ->
                val name = (item as? JsonPrimitive)?.contentOrNull
                SkinMenuItem(action(name), toggle(name), SkinPlayers.go(name)).takeIf { it.action != null || it.toggle != null || it.go != null }
            } ?: emptyList(),
            group = o.string("group")?.take(32),
            hidden = o.bool("hidden") ?: false,
            motion = SkinMotionParser.element(o),
            lyrics = o.obj("lyrics")?.let { lyricsLook(it) },
            queue = o.obj("queue")?.let { queueLook(it) },
            shader = shader(o["shader"]),
            weight = o.float("weight")?.takeIf { it > 0f }?.coerceIn(0.01f, 100f) ?: if (type == SkinPlayerElement.SPACER) 1f else null,
            conditions = conditions(o["when"]),
            block = block(o, type, nest),
            go = SkinPlayers.go(o.string("action")),
            extra = elementExtra(o),
            menuLook = SkinChromeParser.bubble(o.obj("menu")),
            surface = if (type == SkinPlayerElement.SURFACE) SkinSurface.parse(o) else SkinSurface(),
        )
    }

    // The action by name, not the `rotate` a keyframe turns by.
    private val RotateAction = Regex(""""rotate"(?!:)""")

    private fun limit(o: JsonObject, key: String) = o.float(key)?.coerceIn(0f, 2000f)

    /** `add_to_playlist`, `add-to-playlist` and `addToPlaylist` are the same action. */
    internal fun action(name: String?): SkinAction? {
        val letters = name?.filter { it != '_' && it != '-' } ?: return null
        return SkinAction.entries.firstOrNull { it.name.replace("_", "").equals(letters, ignoreCase = true) }
    }

    /** The group name in `"toggle:<group>"`. */
    private fun toggle(name: String?): String? =
        name?.takeIf { it.startsWith("toggle:") }?.removePrefix("toggle:")?.trim()?.take(32)?.takeIf { it.isNotEmpty() }

    /** `"spin"` or `{ "type": "spin", "seconds": 8, "amount": 0.5 }`. */
    private fun loop(element: JsonElement?): SkinLoop? {
        val o = element as? JsonObject
        val name = o?.string("type") ?: (element as? JsonPrimitive)?.contentOrNull
        val type = SkinLoopType.entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: return null
        return SkinLoop(
            type = type,
            seconds = o?.float("seconds")?.coerceIn(0.2f, 120f) ?: 4f,
            amount = o?.float("amount")?.coerceIn(0f, 1f) ?: 0.5f,
        )
    }

    internal fun background(o: JsonObject?): SkinBackground {
        if (o == null) return SkinBackground()
        val type = when (o.string("type")?.lowercase()) {
            "color" -> SkinBackgroundType.COLOR
            "gradient" -> SkinBackgroundType.GRADIENT
            "image" -> SkinBackgroundType.IMAGE
            "artwork" -> SkinBackgroundType.ARTWORK
            "shader" -> SkinBackgroundType.SHADER
            else -> SkinBackgroundType.DEFAULT
        }
        return SkinBackground(
            type = type,
            color = color(o.string("color")),
            colors = (o["colors"] as? JsonArray)?.mapNotNull { color((it as? JsonPrimitive)?.contentOrNull) }?.take(8)
                ?: emptyList(),
            angle = o.float("angle")?.mod(360f) ?: 0f,
            image = o.path("image"),
            blur = o.float("blur")?.coerceIn(0f, 100f) ?: 0f,
            dim = o.float("dim")?.coerceIn(0f, 1f) ?: 0f,
            opacity = o.float("opacity")?.coerceIn(0f, 1f) ?: 1f,
            loop = SkinMotionParser.backgroundLoop(o["animation"]),
            layers = SkinMotionParser.layers(o, ::background),
            shader = shader(o["shader"]),
            media = o.media(),
        )
    }

    private fun artwork(o: JsonObject?): SkinArtwork {
        if (o == null) return SkinArtwork()
        return SkinArtwork(
            shape = shape(o.string("shape")),
            corner = o.float("corner")?.coerceIn(0f, 64f) ?: 24f,
            size = o.float("size")?.coerceIn(0.3f, 1f) ?: 0.86f,
            spin = o.bool("spin") ?: false,
            spinSeconds = o.float("spinSeconds")?.coerceIn(2f, 120f) ?: 12f,
            borderWidth = o.float("borderWidth")?.coerceIn(0f, 16f) ?: 0f,
            borderColor = color(o.string("borderColor")),
            shadow = o.float("shadow")?.coerceIn(0f, 48f) ?: 0f,
            frame = o.path("frame"),
            beat = o.float("beat")?.coerceIn(0f, 1f) ?: 0f,
            shader = shader(o["shader"]),
            media = o.media(),
        )
    }

    private fun shape(name: String?): SkinArtworkShape = when (name?.lowercase()) {
        "square" -> SkinArtworkShape.SQUARE
        "circle", "disc", "vinyl" -> SkinArtworkShape.CIRCLE
        else -> SkinArtworkShape.ROUNDED
    }

    private fun mini(o: JsonObject) = SkinMini(
        background = color(o.string("background")),
        image = o.path("image"),
        foreground = color(o.string("foreground")),
        // Screens keep room for a bar of up to 80 dp.
        height = o.float("height")?.coerceIn(52f, 80f) ?: 64f,
        corner = o.float("corner")?.coerceIn(0f, 40f) ?: 24f,
        borderWidth = o.float("borderWidth")?.coerceIn(0f, 8f) ?: 0f,
        borderColor = color(o.string("borderColor")),
        artworkShape = shape(o.string("artworkShape")),
        previous = o.bool("previous") ?: false,
        progress = o.bool("progress") ?: true,
        uppercase = o.bool("uppercase") ?: false,
        blocks = SkinNest().elements(o["blocks"]),
        margin = o.float("margin")?.coerceIn(0f, 48f),
    )

    private fun visualizer(o: JsonObject?): SkinVisualizer {
        if (o == null) return SkinVisualizer()
        return SkinVisualizer(
            style = SkinVisualizerStyle.entries.firstOrNull { it.name.equals(o.string("style"), ignoreCase = true) }
                ?: SkinVisualizerStyle.BARS,
            height = o.float("height")?.coerceIn(16f, 320f) ?: 72f,
            color = color(o.string("color")),
            thickness = o.float("thickness")?.coerceIn(0.05f, 1f) ?: 0.6f,
        )
    }

    private fun info(o: JsonObject?): SkinInfo {
        if (o == null) return SkinInfo()
        return SkinInfo(
            align = if (o.string("align")?.lowercase() == "start") SkinAlign.START else SkinAlign.CENTER,
            titleSize = o.float("titleSize")?.coerceIn(12f, 48f) ?: 24f,
            artistSize = o.float("artistSize")?.coerceIn(10f, 32f) ?: 16f,
            font = o.path("font"),
            uppercase = o.bool("uppercase") ?: false,
        )
    }

    /** `"shaders/crt.agsl"` or `{ "file": ..., "animated": true, "uniforms": { "amount": 0.4 } }`. */
    internal fun shader(element: JsonElement?): SkinShaderRef? {
        val o = element as? JsonObject
        val file = sanitizePath(o?.string("file") ?: (element as? JsonPrimitive)?.contentOrNull) ?: return null
        if (!file.endsWith(".agsl", ignoreCase = true)) return null
        val uniforms = o?.obj("uniforms")?.entries?.take(16)?.mapNotNull { (key, value) ->
            (value as? JsonPrimitive)?.floatOrNull?.takeIf { it.isFinite() }?.let { key.take(32) to it }
        }?.toMap() ?: emptyMap()
        return SkinShaderRef(file, animated = o?.bool("animated") ?: false, beat = o?.bool("beat") ?: false, uniforms = uniforms, fallback = color(o?.string("fallback")))
    }

    /** A relative path inside the skin, or null for anything that climbs out of it. */
    fun sanitizePath(raw: String?): String? {
        val path = raw?.trim()?.replace('\\', '/')?.trimStart('/') ?: return null
        if (path.isEmpty() || path.length > 128 || '\u0000' in path) return null
        if (path.split('/').any { it.isEmpty() || it == "." || it == ".." }) return null
        return path
    }

    private val FreeOnly = setOf(
        SkinPlayerElement.TEXT, SkinPlayerElement.IMAGE, SkinPlayerElement.BOX, SkinPlayerElement.LYRICS, SkinPlayerElement.QUEUE,
        SkinPlayerElement.SHADER,
        SkinPlayerElement.SURFACE,
    )

    private val DefaultLayout = listOf(
        SkinPlayerElement.TOP_BAR,
        SkinPlayerElement.SPACER,
        SkinPlayerElement.ARTWORK,
        SkinPlayerElement.SPACER,
        SkinPlayerElement.INFO,
        SkinPlayerElement.SEEKBAR,
        SkinPlayerElement.CONTROLS,
        SkinPlayerElement.ACTIONS,
    )
}

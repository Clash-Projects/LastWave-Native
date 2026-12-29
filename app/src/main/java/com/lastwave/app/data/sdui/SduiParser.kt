package com.lastwave.app.data.sdui

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.longOrNull

/**
 * Turns a payload into something the renderer cannot trip over. Every number is clamped to what
 * Compose accepts, unknown properties are ignored, and an unknown element becomes its fallback or
 * nothing. A campaign that cannot be read is left out; the others still show.
 */
object SduiParser {
    private const val MAX_DEPTH = 12
    private const val MAX_NODES = 150
    private val MEDIA = Regex("/m/[0-9a-f]{32}\\.(png|jpg|webp|gif|svg)")
    private val HEX = Regex("#([0-9a-fA-F]{6}|[0-9a-fA-F]{8})")

    /** Null when this is not a document at all, so the last good one stays. */
    fun document(payload: String): SduiDocument? {
        val body = runCatching { Json.parseToJsonElement(payload) }.getOrNull() as? JsonObject ?: return null
        val campaigns = body["campaigns"] as? JsonArray ?: return null
        return SduiDocument(
            pollSeconds = (body.long("poll") ?: 1800L).coerceIn(300L, 86_400L),
            campaigns = campaigns.mapNotNull { (it as? JsonObject)?.let(::campaign) },
        )
    }

    fun campaign(o: JsonObject): SduiCampaign? = runCatching {
        if ((o.long("minSchema") ?: 1L) > SDUI_SCHEMA) return null
        val target = o["target"] as? JsonObject
        SduiCampaign(
            id = o.string("id")?.takeIf { it.isNotBlank() } ?: return null,
            rev = o.long("rev") ?: 0L,
            surface = o.string("surface") ?: return null,
            priority = o.long("priority")?.toInt() ?: 50,
            startsAt = o.long("startsAt"),
            endsAt = o.long("endsAt"),
            dismissible = o.flag("dismissible"),
            hideAfterClick = o.flag("hideAfterClick"),
            returnsDaily = o.flag("returnsDaily"),
            target = if (target == null) SduiTarget() else SduiTarget(
                minVersion = target.long("minVersion")?.toInt() ?: 0,
                maxVersion = target.long("maxVersion")?.toInt() ?: Int.MAX_VALUE,
                minSdk = target.long("minSdk")?.toInt() ?: 0,
                form = target.string("form"),
                languages = (target["languages"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.content },
                percent = target.long("percent")?.toInt() ?: 100,
            ),
            root = Tree().node(o["root"], 1, scrolling = false) ?: return null,
            tablet = Tree().node(o["tablet"], 1, scrolling = false),
        )
    }.getOrNull()

    /** One layout. Counts its elements, so a huge one is cut instead of freezing the phone. */
    private class Tree {
        private var nodes = 0

        fun node(element: JsonElement?, depth: Int, scrolling: Boolean): SduiNode? {
            val o = element as? JsonObject ?: return null
            if (depth > MAX_DEPTH || ++nodes > MAX_NODES) return null
            val content = content(o, depth, scrolling) ?: return node(o["fallback"], depth + 1, scrolling)
            return SduiNode(look(o), content)
        }

        private fun children(o: JsonObject, depth: Int, scrolling: Boolean) =
            (o["children"] as? JsonArray).orEmpty().mapNotNull { node(it, depth + 1, scrolling) }

        private fun content(o: JsonObject, depth: Int, scrolling: Boolean): SduiContent? = when (val type = o.string("type")) {
            "column", "row" -> {
                // A scroller inside a scroller in the same direction has no width to measure with.
                val scroll = type == "row" && o.flag("scroll") && !scrolling
                SduiContent.Stack(
                    row = type == "row",
                    children = children(o, depth, scrolling || scroll),
                    gap = o.number("gap", 0f, 200f) ?: 0f,
                    justify = o.string("justify") ?: "start",
                    items = o.string("items") ?: "start",
                    scroll = scroll,
                )
            }
            "box" -> SduiContent.Layers(children(o, depth, scrolling))
            "canvas" -> SduiContent.Canvas(children(o, depth, scrolling))
            "text" -> o.text("text")?.let {
                SduiContent.Text(
                    text = it,
                    rich = o.flag("rich"),
                    style = textStyle(o, "bodyMedium"),
                    maxLines = o.number("maxLines", 1f, 50f)?.toInt() ?: Int.MAX_VALUE,
                    italic = o.flag("italic"),
                    underline = o.flag("underline"),
                )
            }
            "countdown" -> o.long("to")?.let { SduiContent.Countdown(it, o.text("done"), textStyle(o, "titleLarge")) }
            "image" -> o.media("src")?.let {
                SduiContent.Image(it, o.media("darkSrc"), o.string("fit") ?: "cover", color(o["tint"]))
            }
            "icon" -> o.string("name")?.let { SduiContent.Icon(it, o.number("size", 8f, 200f) ?: 24f, color(o["color"])) }
            "button" -> o.text("text")?.let {
                SduiContent.Button(it, o.string("variant") ?: "filled", o.string("icon"), color(o["color"]), color(o["textColor"]))
            }
            "spacer" -> SduiContent.Spacer(o.number("size", 0f, 400f))
            "divider" -> SduiContent.Divider(color(o["color"]), o.number("thickness", 0.5f, 20f) ?: 1f)
            "progress" -> SduiContent.Progress(o.number("value", 0f, 1f) ?: 0f, color(o["color"]), color(o["track"]))
            "carousel" -> if (scrolling || o.number("height", 1f, 2000f) == null) null else {
                val autoplay = o.number("autoplay", 0f, 30_000f) ?: 0f
                SduiContent.Carousel(children(o, depth, scrolling = true), if (autoplay < 2000f) 0L else autoplay.toLong(), o.flag("dots"))
                    .takeIf { it.pages.isNotEmpty() }
            }
            "html" -> o.string("html")?.takeIf { o.number("height", 1f, 2000f) != null }
                ?.let { SduiContent.Html(it, node(o["fallback"], depth + 1, scrolling)) }
            else -> null
        }
    }

    private fun look(o: JsonObject): SduiLook {
        val condition = o["when"] as? JsonObject
        return SduiLook(
            width = size(o["width"]),
            height = size(o["height"]),
            maxWidth = o.number("maxWidth", 1f, 2000f),
            weight = o.number("weight", 0.01f, 100f),
            aspect = o.number("aspect", 0.1f, 10f),
            margin = edges(o["margin"]),
            padding = edges(o["padding"]),
            background = fill(o["background"]),
            radius = o.number("radius", 0f, 200f),
            border = (o["border"] as? JsonObject)?.let { b ->
                color(b["color"])?.let { SduiBorder(b.number("width", 0.5f, 20f) ?: 1f, it) }
            },
            opacity = o.number("opacity", 0f, 1f) ?: 1f,
            rotate = o.number("rotate", -360f, 360f) ?: 0f,
            align = o.string("align"),
            position = o.string("position"),
            x = o.number("x", -50f, 150f) ?: 0f,
            y = o.number("y", -50f, 150f) ?: 0f,
            w = o.number("w", 1f, 200f) ?: 50f,
            h = o.number("h", 1f, 200f),
            action = action(o["action"]),
            enter = motion(o["enter"], 350, 50f, 3000f),
            accent = motion(o["loop"], 2000, 400f, 60_000f),
            form = condition?.string("form"),
            theme = condition?.string("theme"),
            label = o.text("label"),
        )
    }

    private fun textStyle(o: JsonObject, fallback: String) = SduiTextStyle(
        style = o.string("style") ?: fallback,
        size = o.number("size", 6f, 120f),
        weight = o.number("fontWeight", 100f, 900f)?.toInt(),
        color = color(o["color"]),
        align = o.string("textAlign") ?: "start",
        lineHeight = o.number("lineHeight", 0.8f, 3f),
        letterSpacing = o.number("letterSpacing", -5f, 20f),
    )

    private fun action(element: JsonElement?): SduiAction? {
        val o = element as? JsonObject ?: return null
        val type = o.string("type") ?: return null
        val args = o.keys.filter { it != "type" && it != "dismiss" }.mapNotNull { key -> o.text(key)?.let { key to it } }
        return SduiAction(type, args.toMap(), o.flag("dismiss"))
    }

    private fun motion(element: JsonElement?, duration: Int, min: Float, max: Float): SduiMotion? {
        val o = element as? JsonObject ?: return null
        return SduiMotion(
            type = o.string("type") ?: return null,
            delay = o.number("delay", 0f, 5000f)?.toInt() ?: 0,
            duration = o.number("duration", min, max)?.toInt() ?: duration,
        )
    }

    private fun size(element: JsonElement?): SduiSize? {
        val p = element as? JsonPrimitive ?: return null
        return when {
            p.isString && p.content == "fill" -> SduiSize.Fill
            p.isString && p.content == "wrap" -> SduiSize.Wrap
            else -> p.finite(0f, 2000f)?.let(SduiSize::Fixed)
        }
    }

    private fun edges(element: JsonElement?): SduiEdges? = when (element) {
        is JsonPrimitive -> element.finite(0f, 400f)?.let { SduiEdges(it, it, it, it) }
        is JsonArray -> element.map { (it as? JsonPrimitive)?.finite(0f, 400f) ?: 0f }
            .takeIf { it.size == 4 }?.let { (start, top, end, bottom) -> SduiEdges(start, top, end, bottom) }
        else -> null
    }

    private fun fill(element: JsonElement?): SduiFill? {
        val gradient = (element as? JsonObject)?.get("gradient") as? JsonArray
            ?: return color(element)?.let { SduiFill(listOf(it)) }
        return gradient.mapNotNull(::color).takeIf { it.isNotEmpty() }
            ?.let { SduiFill(it, element.number("angle", 0f, 360f) ?: 180f) }
    }

    fun color(element: JsonElement?): SduiColor? = when (element) {
        is JsonObject -> paint(element["light"])?.let { light -> SduiColor(light, paint(element["dark"]) ?: light) }
        else -> paint(element)?.let { SduiColor(it) }
    }

    private fun paint(element: JsonElement?): SduiColor.Paint? {
        val value = (element as? JsonPrimitive)?.takeIf { it.isString }?.content ?: return null
        if (value.startsWith("#")) {
            if (!HEX.matches(value)) return null
            // #RRGGBB or CSS order #RRGGBBAA
            val alpha = if (value.length == 9) value.substring(7) else "FF"
            return SduiColor.Paint(argb = (alpha + value.substring(1, 7)).toLong(16).toInt())
        }
        val alpha = value.substringAfter('/', "100").toFloatOrNull()?.takeIf { it.isFinite() } ?: return null
        return SduiColor.Paint(token = value.substringBefore('/'), alpha = (alpha / 100f).coerceIn(0f, 1f))
    }

    private fun JsonPrimitive.finite(min: Float, max: Float): Float? =
        if (isString) null else floatOrNull?.takeIf { it.isFinite() }?.coerceIn(min, max)

    private fun JsonObject.primitive(key: String) = get(key) as? JsonPrimitive
    private fun JsonObject.number(key: String, min: Float, max: Float) = primitive(key)?.finite(min, max)
    private fun JsonObject.long(key: String) = primitive(key)?.takeIf { !it.isString }?.longOrNull
    private fun JsonObject.string(key: String) = primitive(key)?.takeIf { it.isString }?.content
    private fun JsonObject.flag(key: String) = primitive(key)?.takeIf { !it.isString }?.booleanOrNull == true
    private fun JsonObject.media(key: String) = string(key)?.takeIf(MEDIA::matches)
    private fun JsonObject.text(key: String): SduiText? = when (val v = get(key)) {
        is JsonPrimitive -> if (v.isString) SduiText(mapOf("default" to v.content)) else null
        is JsonObject -> SduiText(v.mapNotNull { (lang, s) -> (s as? JsonPrimitive)?.takeIf { it.isString }?.let { lang to it.content } }.toMap())
        else -> null
    }
}

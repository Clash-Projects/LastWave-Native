package com.lastwave.app.data.skin

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** Where things go along one direction of a container; the last three only work along its flow. */
enum class SkinArrange { START, CENTER, END, BETWEEN, AROUND, EVENLY }

enum class SkinProgressStyle { LINE, KNOB, DOTS, SEGMENTS, RING, FILL }

/** The part of a drawing's own coordinates that fills the element. */
data class SkinViewBox(val x: Float = 0f, val y: Float = 0f, val width: Float = 24f, val height: Float = 24f)

/** What containers, buttons, bars and drawings need on top of a plain [SkinElement]. Sizes are dp. */
data class SkinBlock(
    /** Laid out by the container; their x and y are not used. */
    val children: List<SkinElement> = emptyList(),
    val gap: Float = 0f,
    val padding: Float = 0f,
    /** Along the flow; across the width for a stack or box. */
    val arrange: SkinArrange = SkinArrange.CENTER,
    /** Across the flow; down the height for a stack or box. */
    val align: SkinArrange = SkinArrange.CENTER,
    /** A scroll that runs sideways. */
    val sideways: Boolean = false,
    val gradient: List<SkinColor> = emptyList(),
    /** Degrees, 0 = top to bottom. */
    val angle: Float = 0f,
    val borderWidth: Float = 0f,
    val borderColor: SkinColor? = null,
    val glass: Boolean = false,
    val style: SkinProgressStyle? = null,
    val seek: Boolean = false,
    val track: SkinColor? = null,
    val thickness: Float = 4f,
    /** Dots or segments in a bar. */
    val steps: Int = 24,
    /** A button's size. */
    val size: Float = 48f,
    /** SVG path data. */
    val path: String = "",
    val viewBox: SkinViewBox = SkinViewBox(),
    /** Draws the path's outline this wide; 0 fills it. */
    val stroke: Float = 0f,
)

/** What is left of one page's elements while it is read, and how deep the reader is. */
class SkinNest {
    private var left = 200
    /** Containers being read around the current element. */
    private var depth = 0

    /** Inside a container, not on the page itself. */
    val inside: Boolean get() = depth > 0

    fun take(): Boolean = left-- > 0

    fun elements(list: JsonElement?): List<SkinElement> =
        (list as? JsonArray)?.take(64)?.mapNotNull { (it as? JsonObject)?.let { o -> SkinParser.element(o, this) } }.orEmpty()

    /** A container's children; five containers deep at most. */
    fun children(list: JsonElement?): List<SkinElement> {
        if (depth == 5) return emptyList()
        depth++
        return elements(list).also { depth-- }
    }
}

/** Every element on every page, the ones inside containers too. */
val SkinPlayer.allElements: Sequence<SkinElement>
    get() = pages.asSequence().flatten().flatMap { it.withChildren() }

private fun SkinElement.withChildren(): Sequence<SkinElement> =
    sequenceOf(this) + block.children.asSequence().flatMap { it.withChildren() }

internal fun blockType(o: JsonObject): SkinPlayerElement? = when (o.string("type")?.lowercase()) {
    "row" -> SkinPlayerElement.ROW
    "column" -> SkinPlayerElement.COLUMN
    "stack" -> SkinPlayerElement.STACK
    "scroll" -> SkinPlayerElement.SCROLL
    "volume" -> SkinPlayerElement.VOLUME
    // Without a style this name has always meant the seek bar.
    "progress" -> if (o.string("style") != null) SkinPlayerElement.PROGRESS else null
    "button" -> SkinPlayerElement.BUTTON
    "vector", "shape" -> SkinPlayerElement.VECTOR
    "time" -> SkinPlayerElement.TEXT
    "blur" -> SkinPlayerElement.BLUR
    "bottombar" -> SkinPlayerElement.BOTTOMBAR
    "applyrics" -> SkinPlayerElement.APP_LYRICS
    "appqueue" -> SkinPlayerElement.APP_QUEUE
    else -> null
}

internal fun block(o: JsonObject, type: SkinPlayerElement, nest: SkinNest): SkinBlock {
    val defaults = SkinBlock()
    return SkinBlock(
        children = if (type in Containers) nest.children(o["children"]) else defaults.children,
        gap = o.float("gap")?.coerceIn(0f, 200f) ?: defaults.gap,
        padding = o.float("padding")?.coerceIn(0f, 200f) ?: defaults.padding,
        arrange = enumNamed<SkinArrange>(o.string("arrange")) ?: defaults.arrange,
        align = enumNamed<SkinArrange>(o.string("align")) ?: defaults.align,
        sideways = o.string("direction")?.lowercase() == "row",
        gradient = (o["gradient"] as? JsonArray)?.take(8)
            ?.mapNotNull { SkinParser.color((it as? JsonPrimitive)?.contentOrNull) } ?: defaults.gradient,
        angle = o.float("angle")?.mod(360f) ?: defaults.angle,
        borderWidth = o.float("borderWidth")?.coerceIn(0f, 16f) ?: defaults.borderWidth,
        borderColor = SkinParser.color(o.string("borderColor")),
        glass = o.bool("glass") ?: defaults.glass,
        style = enumNamed<SkinProgressStyle>(o.string("style")),
        seek = o.bool("seek") ?: defaults.seek,
        track = SkinParser.color(o.string("track")),
        thickness = o.float("thickness")?.coerceIn(1f, 48f) ?: defaults.thickness,
        steps = o.float("steps")?.toInt()?.coerceIn(2, 100) ?: defaults.steps,
        size = o.float("size")?.coerceIn(24f, 160f) ?: defaults.size,
        path = if (o.string("type")?.lowercase() == "shape") Shapes[o.string("shape").orEmpty().lowercase()] ?: Circle
        // A cut path would draw something else, so a longer one is dropped whole.
        else o.string("path")?.takeIf { it.length <= 8000 } ?: defaults.path,
        viewBox = viewBox(o.string("viewBox")) ?: defaults.viewBox,
        stroke = o.float("stroke")?.coerceIn(0f, 32f) ?: defaults.stroke,
    )
}

/** `when`: one condition or a list that must all hold. */
internal fun conditions(element: JsonElement?): List<SkinCondition> =
    (element as? JsonArray ?: listOfNotNull(element)).take(8)
        .mapNotNull { SkinCondition.parse((it as? JsonPrimitive)?.contentOrNull) }

/** `"0 0 24 24"`, as in an SVG file. */
private fun viewBox(raw: String?): SkinViewBox? {
    val numbers = raw?.take(64)?.trim()?.split(Regex("[\\s,]+"))?.mapNotNull { it.toFloatOrNull()?.takeIf(Float::isFinite) }
    if (numbers?.size != 4 || numbers[2] < 0.01f || numbers[3] < 0.01f) return null
    return SkinViewBox(numbers[0], numbers[1], numbers[2], numbers[3])
}

private inline fun <reified T : Enum<T>> enumNamed(name: String?): T? =
    enumValues<T>().firstOrNull { it.name.equals(name, ignoreCase = true) }

private val Containers = setOf(
    SkinPlayerElement.BOX, SkinPlayerElement.ROW, SkinPlayerElement.COLUMN, SkinPlayerElement.STACK, SkinPlayerElement.SCROLL,
)

private const val Circle = "M12 0A12 12 0 1 1 12 24A12 12 0 1 1 12 0Z"

/** Drawn in the default 24 by 24 view box. */
private val Shapes = mapOf(
    "circle" to Circle,
    "square" to "M0 0H24V24H0Z",
    "triangle" to "M12 1L24 22H0Z",
    "diamond" to "M12 0L24 12L12 24L0 12Z",
    "pentagon" to "M12 0L23.4 8.3L19.05 21.7H4.95L0.6 8.3Z",
    "hexagon" to "M12 0L22.4 6V18L12 24L1.6 18V6Z",
    "star" to "M12 0L14.7 8.3H23.4L16.4 13.4L19.05 21.7L12 16.6L4.95 21.7L7.6 13.4L0.6 8.3H9.3Z",
    "heart" to "M12 22C5 16 1 12 1 8A6 6 0 0 1 12 5A6 6 0 0 1 23 8C23 12 19 16 12 22Z",
)

package com.lastwave.app.data.sound

import androidx.compose.ui.graphics.vector.PathNode
import androidx.compose.ui.graphics.vector.PathParser
import com.lastwave.app.data.skin.float
import com.lastwave.app.data.skin.string
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** A module's own picture, drawn from shapes so it stays one small text file and is sharp at any size. Colours are ARGB. */
class SoundLogo(
    /** The square the shapes are drawn in, [size] by [size]. */
    val size: Float,
    /** One colour, or several from the top left to the bottom right. */
    val background: List<Int>,
    val shapes: List<Shape>,
) {
    class Shape(val path: List<PathNode>, val fill: Int?, val stroke: Int?, val width: Float)

    companion object {
        private const val MAX_SHAPES = 24
        private const val MAX_PATH = 2000
        private const val MAX_COLOURS = 4
        private val COLOUR = Regex("#(?:[0-9a-fA-F]{2})?[0-9a-fA-F]{6}")

        fun parse(o: JsonObject): SoundLogo {
            check(o, "size", "background", "shapes")
            val background = o["background"].let { if (it is JsonArray) it.toList() else listOfNotNull(it) }.map(::colour)
            if (background.size !in 1..MAX_COLOURS) fail("needs a background of 1 to $MAX_COLOURS colours")
            val shapes = (o["shapes"] as? JsonArray).orEmpty()
            if (shapes.size > MAX_SHAPES) fail("has more than $MAX_SHAPES shapes")
            return SoundLogo(
                size = (o.float("size") ?: 48f).takeIf { it in 1f..1024f } ?: fail("needs a size from 1 to 1024"),
                background = background,
                shapes = shapes.map { shape(it as? JsonObject ?: fail("has a shape that is not an object")) },
            )
        }

        private fun shape(o: JsonObject): Shape {
            check(o, "path", "fill", "stroke", "width")
            val text = o.string("path")?.takeIf { it.length <= MAX_PATH } ?: fail("needs a path of $MAX_PATH letters at most in every shape")
            val path = runCatching { PathParser().parsePathString(text).toNodes() }.getOrNull()
                ?.takeIf { it.firstOrNull() is PathNode.MoveTo } ?: fail("has a path it cannot draw: ${text.take(24)}")
            val fill = o["fill"]?.let(::colour)
            val stroke = o["stroke"]?.let(::colour)
            if (fill == null && stroke == null) fail("has a shape with neither fill nor stroke")
            return Shape(path, fill, stroke, (o.float("width") ?: 2f).coerceIn(0f, 1024f))
        }

        private fun check(o: JsonObject, vararg keys: String) {
            o.keys.firstOrNull { it !in keys }?.let { fail("has no setting $it") }
        }

        private fun colour(value: JsonElement): Int {
            val text = (value as? JsonPrimitive)?.contentOrNull?.takeIf(COLOUR::matches) ?: fail("needs colours like #3A7BD5")
            val number = text.drop(1).toLong(16)
            return (if (text.length == 7) number or 0xFF000000L else number).toInt()
        }

        private fun fail(what: String): Nothing = throw InvalidSound("the logo $what")
    }
}

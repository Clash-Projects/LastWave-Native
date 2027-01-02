package com.lastwave.app.data.skin

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.IntSize
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlin.math.floor

/** How a code surface's frames fill its element. [PIXEL] scales by whole numbers, without smoothing. */
enum class SkinSurfaceFit { CONTAIN, COVER, STRETCH, PIXEL }

/** Which way up the fullscreen surface is held. */
enum class SkinSurfaceTurn { LANDSCAPE, PORTRAIT, ANY }

/** Keys the app draws over a surface; presses and releases go to the skin's code. */
data class SkinSurfaceControls(
    val dpad: Boolean = true,
    /** Names from [SkinSurface.Buttons]. */
    val buttons: List<String> = emptyList(),
    val opacity: Float = 0.6f,
    /** Times the standard 48 dp key, never smaller, so each stays easy to hit. */
    val size: Float = 1f,
)

/** What a `surface` element adds: how frames fit, its keys, the way up in fullscreen and a fixed picture size. */
data class SkinSurface(
    val fit: SkinSurfaceFit = SkinSurfaceFit.CONTAIN,
    val controls: SkinSurfaceControls? = null,
    val fullscreen: SkinSurfaceTurn = SkinSurfaceTurn.LANDSCAPE,
    /** Pixels the code draws, whatever the element's size; null follows the element. */
    val resolution: IntSize? = null,
) {
    companion object {
        /** Every key, in the order of the API's `SkinEvent.KEY_` numbers. */
        val Keys = listOf("up", "down", "left", "right", "a", "b", "c", "x", "y", "z", "l", "r", "start", "select")
        val Buttons = Keys.drop(4)
        const val MAX_BUTTONS = 6

        fun parse(o: JsonObject): SkinSurface = SkinSurface(
            fit = SkinSurfaceFit.entries.firstOrNull { it.name.equals(o.string("fit"), ignoreCase = true) } ?: SkinSurfaceFit.CONTAIN,
            controls = o.obj("controls")?.let(::controls),
            fullscreen = SkinSurfaceTurn.entries.firstOrNull { it.name.equals(o.string("fullscreen"), ignoreCase = true) }
                ?: SkinSurfaceTurn.LANDSCAPE,
            resolution = (o["resolution"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.intOrNull }
                ?.takeIf { it.size == 2 }?.let { (w, h) -> IntSize(w.coerceIn(16, 720), h.coerceIn(16, 720)) },
        )

        private fun controls(o: JsonObject): SkinSurfaceControls? {
            val layout = o.string("layout")?.lowercase()?.replace(" ", "") ?: "dpad"
            if (layout !in listOf("dpad", "buttons", "dpad+buttons")) return null
            val named = (o["buttons"] as? JsonArray)?.take(32)
                ?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.lowercase()?.takeIf(Buttons::contains) }
                ?.distinct()?.take(MAX_BUTTONS)
            return SkinSurfaceControls(
                dpad = layout != "buttons",
                buttons = if (layout == "dpad") emptyList() else named?.takeIf { it.isNotEmpty() } ?: listOf("a", "b"),
                opacity = o.float("opacity")?.coerceIn(0.1f, 1f) ?: 0.6f,
                size = o.float("size")?.coerceIn(1f, 2f) ?: 1f,
            )
        }

        /** Where a [picture] lands in an area of [area], centred; [SkinSurfaceFit.COVER] spills over and is clipped. */
        fun place(fit: SkinSurfaceFit, picture: IntSize, area: Size): Rect {
            if (picture.width <= 0 || picture.height <= 0 || area.width <= 0f || area.height <= 0f) return Rect.Zero
            val across = area.width / picture.width
            val down = area.height / picture.height
            val scale = when (fit) {
                SkinSurfaceFit.STRETCH -> return Rect(Offset.Zero, area)
                SkinSurfaceFit.CONTAIN -> minOf(across, down)
                SkinSurfaceFit.COVER -> maxOf(across, down)
                // Below 1x no whole number fits, so it shrinks smoothly to fit like CONTAIN.
                SkinSurfaceFit.PIXEL -> minOf(across, down).let { if (it >= 1f) floor(it) else it }
            }
            val size = Size(picture.width * scale, picture.height * scale)
            return Rect(Offset((area.width - size.width) / 2f, (area.height - size.height) / 2f), size)
        }
    }
}

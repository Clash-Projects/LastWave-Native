package com.lastwave.app.data.skin

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.IntSize
import com.google.common.truth.Truth.assertThat
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.junit.Test

class SkinSurfaceTest {
    private fun element(json: String) = SkinParser.element(Json.parseToJsonElement(json) as JsonObject)!!

    @Test fun readsFitKeysTurnAndResolution() {
        val surface = element(
            """{ "type": "surface", "fit": "pixel", "fullscreen": "portrait", "resolution": [160, 144],
                 "controls": { "layout": "dpad+buttons", "buttons": ["A", "b", "up", "q", "a", "x", "y", "l", "r", "start"],
                               "opacity": 3, "size": 0.2 } }""",
        ).surface
        assertThat(surface).isEqualTo(
            SkinSurface(
                fit = SkinSurfaceFit.PIXEL,
                controls = SkinSurfaceControls(dpad = true, buttons = listOf("a", "b", "x", "y", "l", "r"), opacity = 1f, size = 1f),
                fullscreen = SkinSurfaceTurn.PORTRAIT,
                resolution = IntSize(160, 144),
            ),
        )
    }

    @Test fun layoutsPickTheKeys() {
        fun controls(json: String) = element("""{ "type": "surface", "controls": $json }""").surface.controls
        assertThat(controls("""{ "layout": "buttons" }""")).isEqualTo(SkinSurfaceControls(dpad = false, buttons = listOf("a", "b")))
        assertThat(controls("""{ "layout": "dpad", "buttons": ["x"] }""")).isEqualTo(SkinSurfaceControls(dpad = true, buttons = emptyList()))
        assertThat(controls("""{ "buttons": ["x"] }""")).isEqualTo(SkinSurfaceControls(dpad = true, buttons = emptyList()))
        assertThat(controls("""{ "layout": "wheel" }""")).isNull()
        assertThat(controls("""{ "layout": "dpad", "opacity": 0, "size": 9 }""")).isEqualTo(SkinSurfaceControls(opacity = 0.1f, size = 2f))
    }

    @Test fun badValuesFallBackAndOtherElementsStayPlain() {
        assertThat(element("""{ "type": "surface" }""").surface).isEqualTo(SkinSurface())
        assertThat(element("""{ "type": "surface", "fit": "zoom", "fullscreen": 3, "resolution": [1] }""").surface).isEqualTo(SkinSurface())
        assertThat(element("""{ "type": "surface", "resolution": [5, 9999] }""").surface.resolution).isEqualTo(IntSize(16, 720))
        assertThat(element("""{ "type": "text", "fit": "pixel", "controls": {} }""").surface).isEqualTo(SkinSurface())
        assertThat(SkinParser.action("fullscreen")).isEqualTo(SkinAction.FULLSCREEN)
        assertThat(SkinParser.action("best_part")).isEqualTo(SkinAction.BEST_PART)
        assertThat(SkinParser.action("quality")).isEqualTo(SkinAction.QUALITY)
    }

    @Test fun fitsAWidePictureInASquare() {
        val picture = IntSize(100, 50)
        val area = Size(300f, 300f)
        assertThat(SkinSurface.place(SkinSurfaceFit.CONTAIN, picture, area)).isEqualTo(Rect(Offset(0f, 75f), Size(300f, 150f)))
        assertThat(SkinSurface.place(SkinSurfaceFit.COVER, picture, area)).isEqualTo(Rect(Offset(-150f, 0f), Size(600f, 300f)))
        assertThat(SkinSurface.place(SkinSurfaceFit.STRETCH, picture, area)).isEqualTo(Rect(Offset.Zero, area))
    }

    @Test fun pixelScalesByWholeNumbersAndShrinksWhenItMust() {
        // 2.5x fits, so 2x: 200 x 100, centred in 250 x 250.
        assertThat(SkinSurface.place(SkinSurfaceFit.PIXEL, IntSize(100, 50), Size(250f, 250f))).isEqualTo(Rect(Offset(25f, 75f), Size(200f, 100f)))
        assertThat(SkinSurface.place(SkinSurfaceFit.PIXEL, IntSize(100, 100), Size(50f, 80f))).isEqualTo(Rect(Offset(0f, 15f), Size(50f, 50f)))
        assertThat(SkinSurface.place(SkinSurfaceFit.CONTAIN, IntSize(0, 10), Size(50f, 80f))).isEqualTo(Rect.Zero)
    }
}

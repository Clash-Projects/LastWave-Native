package com.lastwave.app.data.skin

import com.google.common.truth.Truth.assertThat
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.File

class SkinParserTest {
    private val dir = File("skin")

    @Test fun readsThemeAndPlayer() {
        val skin = SkinParser.parse(
            """
            {
              "id": "Neon TTY!", "name": "Neon", "author": "me",
              "theme": {
                "colors": { "accent": "#0f0", "dark": { "background": "#000000" }, "light": { "accent": "#FF112233" } },
                "corners": "square", "cornerScale": 9, "outline": 9, "glass": false, "motion": "glitch", "motionFps": 99, "press": "flicker", "lyrics": { "style": "terminal", "prompt": "abcdefghijk" }, "queue": "tree", "sounds": { "tap": "s/tap.ogg", "open": "/../x.ogg" },
                "screenShader": { "file": "fx/crt.agsl", "animated": true, "uniforms": { "amount": 0.4, "bad": "x" } }
              },
              "player": {
                "layout": ["topbar", "cover", "nope", "spacer", "controls"],
                "artwork": { "shape": "vinyl", "size": 5, "spin": true },
                "controls": { "icons": { "play": "icons/play.png", "pause": "../escape.png" } },
                "seekbar": "wavy", "visualizer": { "style": "Ring", "height": 1 }
              }
            }
            """.trimIndent(),
            dir,
            "fallback",
        )
        assertThat(skin.id).isEqualTo("neon-tty")
        assertThat(skin.theme.dark.accent).isEqualTo(SkinColor(0xFF00FF00))
        assertThat(skin.theme.dark.background).isEqualTo(SkinColor(0xFF000000))
        assertThat(skin.theme.light.accent).isEqualTo(SkinColor(0xFF112233))
        assertThat(skin.theme.light.background).isNull()
        assertThat(skin.theme.corners).isEqualTo(SkinCorners.SQUARE)
        assertThat(skin.theme.cornerScale).isEqualTo(2f)
        assertThat(skin.theme.outline).isEqualTo(4f)
        assertThat(skin.theme.glass).isFalse()
        assertThat(skin.theme.motion).isEqualTo(SkinMotion.GLITCH)
        assertThat(skin.theme.motionFps).isEqualTo(30)
        assertThat(skin.theme.press).isEqualTo(SkinPress.FLICKER)
        assertThat(skin.theme.lyrics).isEqualTo(SkinLyrics(prompt = "abcdefgh"))
        assertThat(skin.theme.queue).isEqualTo(SkinQueue())
        assertThat(skin.theme.screenShader).isEqualTo(SkinShaderRef("fx/crt.agsl", animated = true, uniforms = mapOf("amount" to 0.4f)))
        val player = skin.player!!
        assertThat(player.layout).containsExactly(
            SkinPlayerElement.TOP_BAR, SkinPlayerElement.ARTWORK, SkinPlayerElement.SPACER, SkinPlayerElement.CONTROLS,
        ).inOrder()
        assertThat(player.artwork.shape).isEqualTo(SkinArtworkShape.CIRCLE)
        assertThat(player.artwork.size).isEqualTo(1f)
        assertThat(player.controls.icons).containsExactly(SkinIcon.PLAY, "icons/play.png")
        assertThat(skin.theme.sounds).containsExactly(SkinSound.TAP, "s/tap.ogg")
        assertThat(player.visualizer).isEqualTo(SkinVisualizer(SkinVisualizerStyle.RING, height = 16f))
        assertThat(player.seekbar).isEqualTo(SkinSeekbar.WAVY)
    }

    @Test fun themeOnlySkinKeepsTheStockPlayer() {
        val skin = SkinParser.parse("""{ "name": "Plain" }""", dir, "My Skin")
        assertThat(skin.id).isEqualTo("my-skin")
        assertThat(skin.player).isNull()
        assertThat(skin.theme).isEqualTo(SkinTheme())
    }

    @Test fun readsFreeFormElements() {
        val skin = SkinParser.parse(
            """
            { "name": "Free", "player": { "elements": [
              { "type": "text", "x": 0.2, "y": 9, "text": "{title}", "textSize": 20, "animation": "blink", "action": "Like" },
              { "type": "image", "image": "../x.png", "animation": { "type": "spin", "seconds": 0 } },
              { "type": "spacer" }, { "type": "nope" }, "text"
            ] } }
            """.trimIndent(),
            dir,
            "x",
        )
        assertThat(skin.player!!.pages.single()).containsExactly(
            SkinElement(
                SkinPlayerElement.TEXT, x = 0.2f, y = 1.5f, text = "{title}", textSize = 20f,
                loop = SkinLoop(SkinLoopType.BLINK), action = SkinAction.LIKE,
            ),
            SkinElement(SkinPlayerElement.IMAGE, loop = SkinLoop(SkinLoopType.SPIN, seconds = 0.2f)),
        ).inOrder()
    }

    @Test fun readsPagesMenusGroupsAndMiniPlayer() {
        val skin = SkinParser.parse(
            """
            { "name": "Pages", "preview": "p.png",
              "miniPlayer": { "height": 500, "artworkShape": "circle", "previous": true },
              "player": { "pages": [
                [ { "type": "box", "group": "info", "hidden": true }, { "type": "text", "action": "toggle:info" } ],
                [],
                [ { "type": "image", "menu": ["queue", "toggle:info", "nope", "toggle:"] } ]
              ] } }
            """.trimIndent(),
            dir,
            "x",
        )
        assertThat(skin.preview).isEqualTo("p.png")
        assertThat(skin.mini).isEqualTo(SkinMini(height = 80f, artworkShape = SkinArtworkShape.CIRCLE, previous = true))
        assertThat(skin.player!!.pages).containsExactly(
            listOf(
                SkinElement(SkinPlayerElement.BOX, group = "info", hidden = true),
                SkinElement(SkinPlayerElement.TEXT, toggle = "info"),
            ),
            listOf(
                SkinElement(SkinPlayerElement.IMAGE, menu = listOf(SkinMenuItem(SkinAction.QUEUE), SkinMenuItem(toggle = "info"))),
            ),
        ).inOrder()
    }

    @Test fun optionsSwitchPartsOfTheSkin() {
        val text = """
            { "name": "Opt", "theme": { "corners": "square", "screenShader": "fx/crt.agsl" },
              "options": [
                { "id": "crt", "name": "CRT", "off": { "theme": { "screenShader": null } } },
                { "id": "round", "default": false, "on": { "theme": { "corners": "round" } } }
              ] }
        """.trimIndent()
        val defaults = SkinParser.parse(text, dir, "x")
        assertThat(defaults.options).containsExactly(SkinOption("crt", "CRT", true), SkinOption("round", "round", false)).inOrder()
        assertThat(defaults.theme.screenShader).isNotNull()
        assertThat(defaults.theme.corners).isEqualTo(SkinCorners.SQUARE)

        val flipped = SkinParser.parse(text, dir, "x") { it == "round" }
        assertThat(flipped.theme.screenShader).isNull()
        assertThat(flipped.theme.corners).isEqualTo(SkinCorners.ROUND)
    }

    @Test fun patchesSetAndRemoveOneValue() {
        val base = SkinParser.readManifest("""{ "name": "x", "theme": { "outline": 1, "colors": { "accent": "#fff" } } }""")!!
        val set = SkinParser.merge(base, SkinParser.patchOf("theme.colors.dark.ink", JsonPrimitive("#000")))
        val unset = SkinParser.merge(set, SkinParser.patchOf("theme.outline", JsonNull))
        assertThat(unset).isEqualTo(
            SkinParser.readManifest("""{ "name": "x", "theme": { "colors": { "accent": "#fff", "dark": { "ink": "#000" } } } }"""),
        )
        assertThat(SkinParser.merge(base, SkinParser.patchOf("name", JsonPrimitive("y")))["name"]).isEqualTo(JsonPrimitive("y"))
    }

    @Test fun switchedOffPlayersKeepTheStockOnes() {
        val skin = SkinParser.parse(
            """{ "name": "x", "player": { "enabled": false }, "miniPlayer": { "enabled": false } }""", dir, "x",
        )
        assertThat(skin.player).isNull()
        assertThat(skin.mini).isNull()
    }

    @Test fun refusesBrokenOrFutureSkins() {
        assertThrows(SkinParser.InvalidSkin::class.java) { SkinParser.parse("not json", dir, "x") }
        assertThrows(SkinParser.InvalidSkin::class.java) { SkinParser.parse("""{ "id": "x" }""", dir, "x") }
        assertThrows(SkinParser.InvalidSkin::class.java) { SkinParser.parse("""{ "name": "x", "format": 99 }""", dir, "x") }
    }

    @Test fun pathsCannotLeaveTheSkin() {
        assertThat(SkinParser.sanitizePath("img/a.png")).isEqualTo("img/a.png")
        assertThat(SkinParser.sanitizePath("/img\\a.png")).isEqualTo("img/a.png")
        assertThat(SkinParser.sanitizePath("../a.png")).isNull()
        assertThat(SkinParser.sanitizePath("img/./a.png")).isNull()
        assertThat(SkinParser.sanitizePath("img//a.png")).isNull()
    }

    @Test fun colorsAcceptOnlyHex() {
        assertThat(SkinParser.color("#abc")).isEqualTo(SkinColor(0xFFAABBCC))
        assertThat(SkinParser.color("80FFFFFF")).isEqualTo(SkinColor(0x80FFFFFF))
        assertThat(SkinParser.color("#12345")).isNull()
        assertThat(SkinParser.color("red")).isNull()
    }
}

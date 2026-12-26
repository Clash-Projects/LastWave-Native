package com.lastwave.app.data.skin

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import org.junit.Test
import java.io.File

class SkinSettingsTest {
    /** `@` stands for the `$` a Kotlin string can't hold plainly. */
    private fun manifest(text: String): JsonObject = SkinParser.readManifest(text.replace('@', '$'))!!

    private val text = """
        {
          "name": "Set",
          "settings": [
            { "id": "Size", "type": "slider", "min": 20, "max": 60, "step": 5, "default": 33, "unit": "sp" },
            { "id": "ink", "type": "color", "default": "#fff" },
            { "id": "line", "type": "color" },
            { "id": "spin", "type": "switch", "default": true },
            { "id": "word", "type": "text", "default": "hi", "group": "Words", "when": "@spin" },
            { "id": "back", "type": "picture" },
            { "id": "look", "type": "choice", "choices": [
              "plain", { "id": "boxy", "name": "Boxy", "patch": { "theme": { "corners": "square", "outline": "@size" } } }
            ] },
            { "id": "look", "type": "switch" }, { "id": "1bad", "type": "switch" }, { "id": "none", "type": "choice" },
            { "id": "flat", "type": "slider", "min": 2, "max": 1 }, { "id": "odd", "type": "nope" }
          ],
          "theme": {
            "colors": { "ink": "@ink", "line": "@line" },
            "screenShader": { "file": "a.agsl", "uniforms": { "amount": "@size" } }
          },
          "player": {
            "info": { "titleSize": "@size" }, "artwork": { "spin": "@spin" },
            "background": { "type": "image", "image": "@back" },
            "elements": [ { "type": "text", "text": "{@word} {title} {@size} {@nope}" } ]
          }
        }
    """.trimIndent().replace('@', '$')

    private fun skin(vararg picked: Pair<String, String>): Skin {
        val saved = picked.toMap()
        return SkinParser.parse(text, File("skin"), "x", saved = { saved[it] })
    }

    @Test fun defaultsFillTheManifest() {
        val skin = skin()
        assertThat(skin.settings.map { it.id }).containsExactly("size", "ink", "line", "spin", "word", "back", "look").inOrder()
        assertThat(skin.values).isEqualTo(
            mapOf("size" to "35", "ink" to "#FFFFFFFF", "line" to "", "spin" to "true", "word" to "hi", "back" to "", "look" to "plain"),
        )
        assertThat(skin.theme.dark.ink).isEqualTo(SkinColor(0xFFFFFFFF))
        assertThat(skin.theme.dark.line).isNull()
        assertThat(skin.theme.screenShader!!.uniforms).isEqualTo(mapOf("amount" to 35f))
        val player = skin.player!!
        assertThat(player.info.titleSize).isEqualTo(35f)
        assertThat(player.artwork.spin).isTrue()
        assertThat(player.background.image).isNull()
        assertThat(player.pages.single().single().text).isEqualTo("hi {title} 35 {\$nope}")
        assertThat(skin.settings[4].group).isEqualTo("Words")
        assertThat(skin.settings[4].condition).isEqualTo(SkinCondition("\$spin"))
    }

    @Test fun savedValuesAreCheckedAgainstTheDeclaration() {
        val skin = skin(
            "size" to "999", "ink" to "red", "line" to "#123", "spin" to "maybe", "word" to "{\$size}",
            "back" to "../x.png", "look" to "gone",
        )
        assertThat(skin.values).isEqualTo(
            mapOf(
                "size" to "60", "ink" to "#FFFFFFFF", "line" to "#FF112233", "spin" to "true", "word" to "{\$size}",
                "back" to "", "look" to "plain",
            ),
        )
        // The parser's own limits still hold, and what the user typed is never filled in again.
        assertThat(skin.player!!.info.titleSize).isEqualTo(48f)
        assertThat(skin.player!!.pages.single().single().text).isEqualTo("{\$size} {title} 60 {\$nope}")
        assertThat(skin("size" to "NaN").values["size"]).isEqualTo("35")
    }

    @Test fun choicesPatchTheManifest() {
        assertThat(skin().theme.corners).isEqualTo(SkinCorners.DEFAULT)
        val boxy = skin("look" to "boxy", "size" to "20", "back" to ".user/back-1.png")
        assertThat(boxy.theme.corners).isEqualTo(SkinCorners.SQUARE)
        assertThat(boxy.theme.outline).isEqualTo(4f)
        assertThat(boxy.player!!.background.image).isEqualTo(".user/back-1.png")
    }

    @Test fun valuesKeepTheirJsonType() {
        val settings = readSettings(
            manifest(
                """{ "settings": [ { "id": "n", "type": "slider", "default": 0.3 }, { "id": "b", "type": "switch" },
                { "id": "c", "type": "color" }, { "id": "t", "type": "text" } ] }""",
            ),
        )
        val filled = applySettings(
            manifest("""{ "a": ["@n", "@b", "@c", "@t", "@ ", "@x"], "o": { "c": "@C", "n": "@N" } }"""),
            settings,
            settings.associate { it.id to it.default },
        )
        assertThat(filled).isEqualTo(manifest("""{ "a": [0.3, false, "", "@ ", "@x"], "o": { "n": 0.3 } }"""))
    }

    @Test fun deepNestingIsLeftAlone() {
        val deep = manifest("{\"a\":".repeat(150) + "\"@n\"" + "}".repeat(150))
        val settings = readSettings(manifest("""{ "settings": [ { "id": "n", "type": "switch" } ] }"""))
        assertThat(applySettings(deep, settings, mapOf("n" to "false"))).isEqualTo(deep)
    }

    @Test fun undoAndRedoRestoreTheManifest() = runBlocking {
        val first = manifest("""{ "name": "x", "theme": { "outline": 1, "lyrics": { "style": "terminal", "prompt": ">" } } }""")
        var now = first
        val history = SkinHistory(limit = 2)
        val save: suspend (JsonObject) -> JsonObject = { patch ->
            val back = inversePatch(now, patch)
            now = SkinParser.merge(now, patch)
            back
        }
        suspend fun edit(raw: String) {
            val patch = manifest(raw)
            history.record(patch, save(patch))
        }

        edit("""{ "theme": { "outline": 1 } }""")
        assertThat(history.canUndo).isFalse()
        edit("""{ "theme": { "lyrics": null, "colors": { "ink": "#000" } } }""")
        edit("""{ "theme": { "outline": 3 }, "player": { "free": true } }""")
        val last = now
        repeat(2) { history.step(true, save) }
        assertThat(now).isEqualTo(first)
        assertThat(history.canUndo).isFalse()
        repeat(2) { history.step(false, save) }
        assertThat(now).isEqualTo(last)
        edit("""{ "a": 1 }""")
        edit("""{ "a": 2 }""")
        assertThat(history.canRedo).isFalse()
        // Only the last two are kept.
        repeat(5) { history.step(true, save) }
        assertThat(now).isEqualTo(last)
    }
}

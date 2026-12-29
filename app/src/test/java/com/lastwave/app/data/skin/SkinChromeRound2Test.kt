package com.lastwave.app.data.skin

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.io.File

class SkinChromeRound2Test {
    private fun parse(body: String) = SkinParser.parse("""{ "name": "x", $body }""", File("skin"), "x")

    @Test fun navBarShaderAnimationsAndStandalone() {
        val nav = parse(
            """
            "navBar": {
              "shader": "fx/bar.agsl", "mergeMini": true, "standalone": "Search",
              "animations": {
                "press": { "keyframes": [ { "scale": 1 }, { "scale": 0.9 } ] },
                "wiggle": { "keyframes": [ { "rotate": 0 }, { "rotate": 9 } ] }
              }
            }
            """,
        ).chrome.navBar!!
        assertThat(nav.shader).isEqualTo(SkinShaderRef("fx/bar.agsl"))
        assertThat(nav.animations.keys).containsExactly("press")
        assertThat(nav.mergeMini).isTrue()
        assertThat(nav.standalone).isEqualTo(SkinNavButton(SkinNavPage.SEARCH))
        assertThat(nav.glass).isFalse()
        assertThat(nav.glassLook).isNull()

        assertThat(parse(""""navBar": { "standalone": { "page": "settings", "icon": "i/s.png" } }""").chrome.navBar!!.standalone)
            .isEqualTo(SkinNavButton(SkinNavPage.SETTINGS, "i/s.png"))
        assertThat(parse(""""navBar": { "standalone": "nope" }""").chrome.navBar!!.standalone).isNull()
    }

    @Test fun glassIsClampedAndBound() {
        val nav = parse(
            """
            "navBar": { "glass": {
              "shader": "fx/glass.agsl", "blur": 99, "margin": -1, "tint": "#80000000",
              "uniforms": { "a": 2, "b": "x" }, "bindings": { "amount": "${'$'}Glow", "n": 3 }
            } }
            """,
        ).chrome.navBar!!
        assertThat(nav.glass).isTrue()
        assertThat(nav.glassLook).isEqualTo(
            SkinGlass(
                shader = SkinShaderRef("fx/glass.agsl", uniforms = mapOf("a" to 2f)),
                blur = 64f,
                margin = 0f,
                tint = SkinColor(0x80000000),
                bindings = mapOf("amount" to "glow"),
            ),
        )
        assertThat(parse(""""miniPlayer": { "glass": { "blur": 8 } }""").chrome.miniGlass).isEqualTo(SkinGlass(blur = 8f))
    }

    @Test fun themeLooksAndShaderRules() {
        val chrome = parse(
            """
            "theme": {
              "detailLayout": "Terminal", "dropdown": "outlined", "chevron": { "closed": "c.png", "open": "../o.png" },
              "coverShaders": [
                { "shader": "a.agsl", "when": "${'$'}crt" }, { "shader": "b.agsl" }, { "shader": "c.png" }, { "shader": "d.agsl", "when": "%%" }
              ]
            }
            """,
        ).chrome
        assertThat(chrome.detailLayout).isEqualTo(SkinDetailLayout.TERMINAL)
        assertThat(chrome.dropdown).isEqualTo(SkinDropdown.OUTLINED)
        assertThat(chrome.chevron).isEqualTo("c.png")
        assertThat(chrome.chevronOpen).isNull()
        assertThat(chrome.coverShaders).containsExactly(
            SkinShaderRule(SkinShaderRef("a.agsl"), SkinCondition("\$crt")),
            SkinShaderRule(SkinShaderRef("b.agsl")),
        ).inOrder()
        val fallback = SkinShaderRef("old.agsl")
        assertThat(chrome.coverShaders.pick(fallback) { if (it == "\$crt") "true" else null }!!.file).isEqualTo("a.agsl")
        assertThat(chrome.coverShaders.pick(fallback) { null }!!.file).isEqualTo("b.agsl")
        assertThat(chrome.screenShaders.pick(fallback) { null }).isEqualTo(fallback)
    }

    @Test fun elementMenuMayBeAStyledBubble() {
        val elements = parse(
            """
            "player": { "elements": [
              { "type": "image", "menu": { "items": ["like", "toggle:x", "nope"], "layout": "grid", "columns": 9, "dim": 2 } },
              { "type": "image", "menu": ["next"] }
            ] }
            """,
        ).player!!.pages.single()
        assertThat(elements[0].menu).containsExactly(SkinMenuItem(action = SkinAction.LIKE), SkinMenuItem(toggle = "x")).inOrder()
        assertThat(elements[0].menuLook).isEqualTo(SkinBubble(layout = SkinBubbleLayout.GRID, columns = 6, dim = 1f))
        assertThat(elements[1].menu).containsExactly(SkinMenuItem(action = SkinAction.NEXT))
        assertThat(elements[1].menuLook).isNull()
    }

    @Test fun startupShaderCursorAndTyping() {
        val startup = parse(""""startup": { "shader": "fx/boot.agsl", "cursor": true, "letterMs": 1, "seconds": 2 }""").startup!!
        assertThat(startup.shader).isEqualTo(SkinShaderRef("fx/boot.agsl"))
        assertThat(startup.shaderSeconds).isEqualTo(0.8f)
        assertThat(startup.cursor).isTrue()
        assertThat(startup.letterMs).isEqualTo(5)
        assertThat(parse(""""startup": { "shaderSeconds": 1.5 }""").startup).isNull()
        assertThat(parse(""""startup": { "lines": ["hi"], "shaderSeconds": 1.5 }""").startup!!.shaderSeconds).isEqualTo(0f)
    }
}

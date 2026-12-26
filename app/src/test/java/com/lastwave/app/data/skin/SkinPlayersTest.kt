package com.lastwave.app.data.skin

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.io.File

class SkinPlayersTest {
    private val text = """
        {
          "name": "Many",
          "settings": [ { "id": "size", "type": "slider", "min": 10, "max": 50, "default": 20 } ],
          "player": { "accent": "#111111" },
          "players": [
            { "id": "Disc", "name": "Disc", "accent": "#222222", "info": { "titleSize": "${'$'}size" },
              "variants": [
                { "id": "dark", "name": "Dark", "patch": { "foreground": "#FFFFFF" } },
                { "id": "big", "name": "Big", "patch": { "accent": "#333333" }, "values": { "size": 40 } },
                { "id": "dark" }
              ] },
            { "id": "main", "accent": "#999999" },
            { "name": "no id" },
            { "id": "off", "enabled": false }
          ]
        }
    """.trimIndent()

    private fun skin(pick: SkinPlayerPick = SkinPlayerPick(), saved: Map<String, String> = emptyMap()) =
        SkinParser.parse(text, File("skin"), "x", saved = { saved[it] }, pick = pick)

    @Test fun listsPlayersWithTheLonePlayerFirst() {
        val skin = skin()
        assertThat(skin.players).containsExactly(
            SkinPlayerChoice("main", "main"),
            SkinPlayerChoice("disc", "Disc", listOf(SkinVariantChoice("dark", "Dark"), SkinVariantChoice("big", "Big"))),
        ).inOrder()
        assertThat(skin.playerId).isEqualTo("main")
        assertThat(skin.variantId).isNull()
        assertThat(skin.player!!.accent).isEqualTo(SkinColor(0xFF111111))
    }

    @Test fun pickedPlayerTakesItsFirstVariantByDefault() {
        val skin = skin(SkinPlayerPick(player = "disc"))
        assertThat(skin.variantId).isEqualTo("dark")
        assertThat(skin.player!!.foreground).isEqualTo(SkinColor(0xFFFFFFFF))
        assertThat(skin.player!!.accent).isEqualTo(SkinColor(0xFF222222))
        assertThat(skin.player!!.info.titleSize).isEqualTo(20f)
    }

    @Test fun variantPatchesAndHoldsSettings() {
        val skin = skin(SkinPlayerPick(player = "disc", variants = mapOf("disc" to "big")), saved = mapOf("size" to "30"))
        assertThat(skin.variantId).isEqualTo("big")
        assertThat(skin.player!!.accent).isEqualTo(SkinColor(0xFF333333))
        assertThat(skin.player!!.foreground).isNull()
        assertThat(skin.values["size"]).isEqualTo("40")
        assertThat(skin.player!!.info.titleSize).isEqualTo(40f)
    }

    @Test fun goneIdsFallBackToTheFirst() {
        val skin = skin(SkinPlayerPick(player = "gone", variants = mapOf("main" to "nope")))
        assertThat(skin.playerId).isEqualTo("main")
        val disc = skin(SkinPlayerPick(player = "disc", variants = mapOf("disc" to "nope")))
        assertThat(disc.variantId).isEqualTo("dark")
    }

    @Test fun lonePlayerParsesAsBefore() {
        val skin = SkinParser.parse("""{ "name": "One", "player": { "accent": "#123456" } }""", File("skin"), "x")
        assertThat(skin.players).isEmpty()
        assertThat(skin.playerId).isNull()
        assertThat(skin.player!!.accent).isEqualTo(SkinColor(0xFF123456))
        assertThat(SkinParser.parse("""{ "name": "Off", "player": { "enabled": false } }""", File("skin"), "x").player).isNull()
    }

    @Test fun sheetsMenuRowsAndGoActions() {
        val skin = SkinParser.parse(
            """
            { "name": "S",
              "sheets": [
                { "id": "Info", "title": "About", "look": "own", "height": 5, "corner": 99, "dim": 0.5,
                  "elements": [ { "type": "text", "text": "{title}" }, { "type": "button", "action": "sheet:more" } ] },
                { "id": "fit", "height": "fit" }, { "title": "no id" }
              ],
              "player": {
                "menu": [
                  { "title": "Info", "action": "sheet:info", "when": "playing" },
                  { "action": "like" }, { "title": "Bad", "action": "nope" }, { "action": "page:x" }
                ],
                "elements": [ { "type": "box", "menu": [ "page:About Us", "toggle:a", "nope" ] } ]
              },
              "miniPlayer": { "margin": 100, "blocks": [ { "type": "row", "children": [ { "type": "button", "action": "play" } ] } ] }
            }
            """.trimIndent(),
            File("skin"), "x",
        )
        val info = skin.sheets.first()
        assertThat(skin.sheets.map { it.id }).containsExactly("info", "fit").inOrder()
        assertThat(info.own).isTrue()
        assertThat(info.handle).isFalse()
        assertThat(info.height).isEqualTo(1f)
        assertThat(info.corner).isEqualTo(48f)
        assertThat(info.elements[1].go).isEqualTo("sheet:more")
        assertThat(info.elements[1].action).isNull()
        assertThat(skin.sheets[1].height).isNull()
        assertThat(skin.sheets[1].handle).isTrue()
        val menu = skin.player!!.menu
        assertThat(menu).hasSize(2)
        assertThat(menu[0].go).isEqualTo("sheet:info")
        assertThat(menu[0].conditions).containsExactly(SkinCondition("playing"))
        assertThat(menu[1].action).isEqualTo(SkinAction.LIKE)
        assertThat(skin.player!!.pages.single().single().menu)
            .containsExactly(SkinMenuItem(go = "page:about-us"), SkinMenuItem(toggle = "a")).inOrder()
        assertThat(skin.mini!!.margin).isEqualTo(48f)
        assertThat(skin.mini!!.blocks.single().block.children.single().action).isEqualTo(SkinAction.PLAY)
    }

    @Test fun `a player shows sideways only where it is made for it`() {
        fun player(json: String) = SkinParser.parse("""{ "name": "A", "player": $json }""", java.io.File("a"), "a").player!!
        val tall = """"elements": [ { "type": "text", "text": "up" } ]"""
        val plain = player("{ $tall }")
        assertThat(plain.turned(landscape = false)).isEqualTo(plain)
        assertThat(plain.turned(landscape = true)).isNull()
        assertThat(player("""{ $tall, "landscape": true }""").turned(landscape = true)?.pages).isEqualTo(plain.pages)
        val own = player("""{ $tall, "landscape": [ { "type": "text", "text": "side" } ] }""")
        assertThat(own.turned(landscape = true)!!.pages.single().single().text).isEqualTo("side")
        assertThat(own.turned(landscape = false)!!.pages.single().single().text).isEqualTo("up")
        assertThat(player("""{ "elements": [ { "type": "text", "text": "a", "when": "!landscape" } ] }""").landscapeReady).isTrue()
    }
}

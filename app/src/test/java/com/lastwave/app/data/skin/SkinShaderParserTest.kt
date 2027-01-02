package com.lastwave.app.data.skin

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.io.File

class SkinShaderParserTest {

    private fun parse(json: String) = SkinParser.parse(json, File("skin"), "x")

    @Test
    fun shadersAndMediaReadFromTheirPlaces() {
        val skin = parse(
            """
            {
              "name": "S",
              "theme": { "coverShader": "fx/dots.agsl" },
              "player": {
                "elements": [{ "type": "shader", "shader": { "file": "fx/a.agsl", "fallback": "#102030" } }],
                "background": { "type": "shader", "shader": { "file": "fx/b.agsl", "beat": true }, "media": "Canvas" },
                "artwork": { "media": "loop", "loop": "img/disc.MP4" }
              }
            }
            """.trimIndent(),
        )
        val player = skin.player!!
        assertThat(skin.theme.coverShader).isEqualTo(SkinShaderRef("fx/dots.agsl"))
        assertThat(player.pages.single().single().shader).isEqualTo(SkinShaderRef("fx/a.agsl", fallback = SkinColor(0xFF102030)))
        assertThat(player.background.type).isEqualTo(SkinBackgroundType.SHADER)
        assertThat(player.background.shader).isEqualTo(SkinShaderRef("fx/b.agsl", beat = true))
        assertThat(player.background.media).isEqualTo(SkinMedia(SkinMediaType.CANVAS))
        assertThat(player.artwork.media).isEqualTo(SkinMedia(SkinMediaType.LOOP, "img/disc.MP4"))
    }

    @Test
    fun aLoopNeedsAMovingFileInsideTheSkin() {
        fun media(artwork: String) = parse("""{ "name": "S", "player": { "artwork": $artwork } }""").player!!.artwork.media
        assertThat(media("""{ "media": "loop" }""")).isNull()
        assertThat(media("""{ "media": "loop", "loop": "../x.gif" }""")).isNull()
        assertThat(media("""{ "media": "loop", "loop": "x.ttf" }""")).isNull()
        assertThat(media("""{ "media": "film" }""")).isNull()
    }
}

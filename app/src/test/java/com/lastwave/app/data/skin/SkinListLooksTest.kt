package com.lastwave.app.data.skin

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.io.File

class SkinListLooksTest {
    private fun parse(json: String) = SkinParser.parse(json, File("skin"), "skin")

    @Test fun customStylesAreClampedAndReplaceTheReadyMadeOnes() {
        val theme = parse(
            """
            { "name": "a", "theme": {
              "lyrics": { "style": "custom", "textSize": 900, "align": "End", "lines": -3, "font": "../x.ttf", "fade": 1,
                "past": { "blur": 99, "color": "#f00" }, "subLine": "translated" },
              "queue": { "style": "custom", "limit": 9999, "coverSize": "big", "reorder": false }
            } }
            """,
        ).theme
        assertThat(theme.lyrics).isNull()
        assertThat(theme.queue).isNull()
        assertThat(theme.lyricsLook).isEqualTo(
            SkinLyricsLook(
                textSize = 96f, align = SkinLineAlign.END, lines = 0, fade = 0.45f, subLine = SkinSubLine.TRANSLATED,
                past = SkinLyricStage(SkinColor(0xFFFF0000), opacity = 0.45f, blur = 40f),
            ),
        )
        assertThat(theme.queueLook).isEqualTo(SkinQueueLook(limit = 500, reorder = false))
    }

    @Test fun aBareStyleNameTakesTheDefaults() {
        val theme = parse("""{ "name": "a", "theme": { "lyrics": "custom", "queue": "tree" } }""").theme
        assertThat(theme.lyricsLook).isEqualTo(SkinLyricsLook())
        assertThat(theme.queue).isEqualTo(SkinQueue())
        assertThat(theme.queueLook).isNull()
    }

    @Test fun elementsCarryTheirOwnLookAndStayOutOfLayouts() {
        val player = parse(
            """
            { "name": "a", "player": {
              "layout": ["lyrics", "queue", "controls"],
              "elements": [{ "type": "lyrics", "lyrics": { "lines": 3 } }, { "type": "queue" }]
            } }
            """,
        ).player!!
        assertThat(player.layout).containsExactly(SkinPlayerElement.CONTROLS)
        assertThat(player.pages.single()).containsExactly(
            SkinElement(SkinPlayerElement.LYRICS, lyrics = SkinLyricsLook(lines = 3)),
            SkinElement(SkinPlayerElement.QUEUE),
        ).inOrder()
    }
}

package com.lastwave.app.data.skin

import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.lyrics.LyricLine
import com.lastwave.app.data.lyrics.LyricSyllable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Test
import java.io.File

class SkinMoreBlocksTest {
    private fun element(json: String) = SkinParser.element(Json.parseToJsonElement(json).jsonObject)!!

    private fun player(json: String) = SkinParser.parse("""{ "name": "x", "player": $json }""", File("skin"), "x").player!!

    @Test fun readsABlurBand() {
        val band = element("""{ "type": "blur", "progressive": "Top", "tint": ["#000", "#80FFFFFF", "nope"], "blur": 500, "height": 0.2, "corner": 12 }""")
        assertThat(band.type).isEqualTo(SkinPlayerElement.BLUR)
        assertThat(band.extra.edge).isEqualTo(SkinBlurEdge.TOP)
        assertThat(band.extra.tints).containsExactly(SkinColor(0xFF000000L), SkinColor(0x80FFFFFFL)).inOrder()
        assertThat(band.extra.blur).isEqualTo(100f)
        assertThat(band.height).isEqualTo(0.2f)
        assertThat(element("""{ "type": "blur", "tint": "#fff" }""").extra.tints).containsExactly(SkinColor(0xFFFFFFFFL))
    }

    @Test fun readsBarsAndAppViews() {
        assertThat(element("""{ "type": "bottombar", "style": "pills", "fill": "#222" }""").extra.bar).isEqualTo(SkinBarStyle.PILLS)
        assertThat(element("""{ "type": "bottombar", "style": "odd" }""").extra.bar).isEqualTo(SkinBarStyle.CARDS)
        assertThat(element("""{ "type": "applyrics", "header": true }""").type).isEqualTo(SkinPlayerElement.APP_LYRICS)
        assertThat(element("""{ "type": "appqueue" }""").type).isEqualTo(SkinPlayerElement.APP_QUEUE)
    }

    @Test fun readsQueuePicturesSpacingAndOrigin() {
        assertThat(element("""{ "type": "image", "source": "NEXT10" }""").extra.source).isEqualTo("next10")
        assertThat(element("""{ "type": "image", "source": "next11" }""").extra.source).isNull()
        assertThat(element("""{ "type": "image", "source": "previous" }""").extra.source).isEqualTo("previous")
        val text = element("""{ "type": "text", "spacing": 9, "origin": [0, 2] }""")
        assertThat(text.extra.spacing).isEqualTo(2f)
        assertThat(text.extra.originX).isEqualTo(0f)
        assertThat(text.extra.originY).isEqualTo(1f)
    }

    @Test fun readsCommands() {
        assertThat(command("set:Mode=night")).isEqualTo(SkinCommand.Set("mode", "night"))
        assertThat(command("set:glow")).isEqualTo(SkinCommand.Set("glow", null))
        assertThat(command("set:=x")).isNull()
        assertThat(command("link:http://example.com")).isNull()
        assertThat(command("link:https://example.com/{title}")).isEqualTo(SkinCommand.Link("https://example.com/{title}"))
        assertThat(command("search:{artist}")).isEqualTo(SkinCommand.Search("{artist}"))
        assertThat(command("app:pure_black=true")).isEqualTo(SkinCommand.App(SkinAppSetting.PUREBLACK, true))
        assertThat(command("app:glass=maybe")).isNull()
        assertThat(command("app:downloads=false")).isNull()
        assertThat(command("toggle:menu")).isNull()
        val button = element("""{ "type": "button", "action": "set:night" }""")
        assertThat(button.action).isNull()
        assertThat(button.extra.command).isEqualTo(SkinCommand.Set("night", null))
    }

    @Test fun linksAreEncodedAndOnlyHttps() {
        val values = mapOf("title" to "A&B", "artist" to "C D")
        assertThat(skinLink("https://a.com/s?q={title}+{artist} x") { values[it] }).isEqualTo("https://a.com/s?q=A%26B+C%20D%20x")
        assertThat(skinLink("http://a.com/{title}") { values[it] }).isNull()
    }

    @Test fun wordProgressFollowsTheSyllable() {
        val syllables = listOf(LyricSyllable(1000, 500, "a"), LyricSyllable(2000, 0, "b"))
        assertThat(wordProgress(500, syllables)).isEqualTo(0f)
        assertThat(wordProgress(1250, syllables)).isEqualTo(0.5f)
        // Between the first syllable's end and the next one.
        assertThat(wordProgress(1600, syllables)).isEqualTo(0f)
        assertThat(wordProgress(2500, syllables)).isWithin(1e-6f).of(0.1f)
    }

    @Test fun singingIsFalseInGaps() {
        val lines = listOf(LyricLine(1000, text = "a"), LyricLine(3000, 1000, "b"), LyricLine(6000, text = " "))
        assertThat(isSinging(500, lines)).isFalse()
        assertThat(isSinging(2000, lines)).isTrue()
        assertThat(isSinging(3500, lines)).isTrue()
        assertThat(isSinging(4500, lines)).isFalse()
        assertThat(isSinging(6500, lines)).isFalse()
    }

    @Test fun enterPresetsStartAwayAndLandOnTheNormalPose() {
        val rise = SkinEnterPresets.getValue("rise")
        val pose = SkinPose()
        rise.addTo(pose, 0f)
        assertThat(pose[SkinMotionProperty.Y]).isEqualTo(40f)
        assertThat(pose[SkinMotionProperty.OPACITY]).isEqualTo(0f)
        pose.reset()
        rise.addTo(pose, 1f)
        assertThat(pose[SkinMotionProperty.Y]).isEqualTo(0f)
        assertThat(pose[SkinMotionProperty.OPACITY]).isEqualTo(1f)
        assertThat(SkinEnterPresets.keys).containsExactly("fade", "rise", "drop", "zoom", "slidestart", "slideend")
    }

    @Test fun readsNewLoopsClockAndVisualizer() {
        assertThat(element("""{ "type": "text", "animation": "shake" }""").loop?.type).isEqualTo(SkinLoopType.SHAKE)
        assertThat(element("""{ "type": "text", "animation": { "type": "zoom" } }""").loop?.type).isEqualTo(SkinLoopType.ZOOM)
        val spec = player("""{ "visualizer": { "style": "dots" }, "animations": { "w": { "clock": "word", "keyframes": [ { "scale": 1 }, { "scale": 2 } ] } } }""")
        assertThat(spec.visualizer.style).isEqualTo(SkinVisualizerStyle.DOTS)
        assertThat(spec.animations.getValue("w").clock).isEqualTo(SkinClock.WORD)
    }
}

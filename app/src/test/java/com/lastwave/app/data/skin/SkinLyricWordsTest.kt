package com.lastwave.app.data.skin

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.io.File

class SkinLyricWordsTest {
    private fun look(lyrics: String) =
        SkinParser.parse("""{ "name": "a", "theme": { "lyrics": { "style": "custom", $lyrics } } }""", File("skin"), "skin").theme.lyricsLook!!

    private val bounce = look(
        """
        "word": {
          "animation": { "easing": "linear", "keyframes": [
            { "scale": 1, "y": 0, "color": "#000000" }, { "at": 0.5, "scale": 1.5, "y": -10 }, { "scale": 1, "y": 0, "color": "#FFFFFF" }
          ] },
          "past": { "opacity": 0.5, "color": "#808080" },
          "upcoming": { "y": 4, "scale": 99 }
        },
        "textShader": "shaders/glow.agsl",
        "shader": { "file": "shaders/rain.agsl", "behind": true, "animated": true }
        """,
    )

    @Test fun shadersAndPosesAreRead() {
        assertThat(bounce.textShader).isEqualTo(SkinShaderRef("shaders/glow.agsl"))
        assertThat(bounce.shader).isEqualTo(SkinShaderRef("shaders/rain.agsl", animated = true))
        assertThat(bounce.shaderBehind).isTrue()
        val word = bounce.word!!
        assertThat(word.colors).containsExactly(0f to SkinColor(0xFF000000), 1f to SkinColor(0xFFFFFFFF)).inOrder()
        assertThat(word.past).isEqualTo(SkinWordPose(mapOf(SkinMotionProperty.OPACITY to 0.5f), SkinColor(0xFF808080)))
        assertThat(word.upcoming).isEqualTo(SkinWordPose(mapOf(SkinMotionProperty.Y to 4f, SkinMotionProperty.SCALE to 5f)))
    }

    @Test fun aWordPlaysItsKeyframesByItsOwnProgress() {
        val word = bounce.word!!
        val pose = SkinPose()
        word.poseOf(stage = 0, progress = 0.25f, pose)
        assertThat(pose[SkinMotionProperty.Y]).isWithin(1e-4f).of(-5f)
        assertThat(pose[SkinMotionProperty.SCALE]).isWithin(1e-4f).of(1.25f)
        assertThat(word.colorOf(0, 0.5f)).isEqualTo(SkinColor(0xFF808080))
    }

    @Test fun sungAndComingWordsTakeTheirStillPoses() {
        val word = bounce.word!!
        val pose = SkinPose()
        word.poseOf(stage = -1, progress = 0.3f, pose)
        assertThat(pose[SkinMotionProperty.OPACITY]).isEqualTo(0.5f)
        assertThat(pose[SkinMotionProperty.Y]).isEqualTo(0f)
        word.poseOf(stage = 1, progress = 0f, pose)
        assertThat(pose[SkinMotionProperty.Y]).isEqualTo(4f)
        assertThat(pose[SkinMotionProperty.OPACITY]).isEqualTo(1f)
        assertThat(word.colorOf(-1, 0f)).isEqualTo(SkinColor(0xFF808080))
        // A still pose without a colour keeps the lyrics' own.
        assertThat(word.colorOf(1, 0f)).isNull()
    }

    @Test fun withoutStillPosesTheEndsOfTheAnimationHold() {
        val word = look(""""word": { "animation": { "keyframes": [ { "y": 8, "color": "#F00" }, { "y": 0, "color": "#00F" } ] } }""").word!!
        val pose = SkinPose()
        word.poseOf(stage = 1, progress = 0.9f, pose)
        assertThat(pose[SkinMotionProperty.Y]).isEqualTo(8f)
        word.poseOf(stage = -1, progress = 0f, pose)
        assertThat(pose[SkinMotionProperty.Y]).isEqualTo(0f)
        assertThat(word.colorOf(1, 0.9f)).isEqualTo(SkinColor(0xFFFF0000))
        assertThat(word.colorOf(-1, 0f)).isEqualTo(SkinColor(0xFF0000FF))
    }

    @Test fun nothingUsableGivesNoWordLook() {
        assertThat(look(""""word": { "past": { "bogus": 1 }, "animation": { "keyframes": [] } }""").word).isNull()
        assertThat(look(""""textShader": "glow.png", "shader": "../x.agsl"""").textShader).isNull()
        assertThat(look(""""textSize": 20""")).isEqualTo(SkinLyricsLook(textSize = 20f))
    }

    @Test fun coloursBlendChannelByChannel() {
        assertThat(lerpArgb(0xFF000000, 0xFFFFFFFF, 0.5f)).isEqualTo(0xFF808080)
        assertThat(lerpArgb(0x00FF0000, 0xFF0000FF, 1f)).isEqualTo(0xFF0000FF)
        assertThat(lerpArgb(0x00FF0000, 0xFF0000FF, 0f)).isEqualTo(0x00FF0000L)
    }
}

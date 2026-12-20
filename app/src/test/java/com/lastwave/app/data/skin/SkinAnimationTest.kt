package com.lastwave.app.data.skin

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.io.File

class SkinAnimationTest {
    private fun player(json: String) = SkinParser.parse("""{ "name": "x", "player": $json }""", File("skin"), "x").player!!

    private fun animation(json: String) = player("""{ "animations": { "a": $json } }""").animations.getValue("a")

    @Test fun easingsStartAndLandAndFollowTheirCurve() {
        for (name in listOf("linear", "ease", "ease-in", "ease-out", "ease-in-out", "back-in", "back-out", "cubic-bezier(0.2, 0, 0, 1)")) {
            val easing = SkinEasing.parse(name)!!
            assertThat(easing.transform(0f)).isEqualTo(0f)
            assertThat(easing.transform(1f)).isEqualTo(1f)
        }
        assertThat(SkinEasing.parse("ease-in-out")!!.transform(0.5f)).isWithin(0.001f).of(0.5f)
        assertThat(SkinEasing.parse("ease")!!.transform(0.5f)).isWithin(0.005f).of(0.802f)
        assertThat(SkinEasing.parse("back-out")!!.transform(0.6f)).isGreaterThan(1f)
        assertThat(SkinEasing.parse("cubic-bezier(9, -99, 1, 1)")).isEqualTo(SkinEasing(1f, -3f, 1f, 1f))
        for (bad in listOf(null, "", "bouncy", "cubic-bezier(1,2,3)", "cubic-bezier(a,0,0,1)", "cubic-bezier(NaN,0,0,1)")) {
            assertThat(SkinEasing.parse(bad)).isNull()
        }
    }

    @Test fun tracksSkipKeyframesWithoutTheirPropertyAndHoldTheEnds() {
        val animation = animation(
            """{ "easing": "linear", "keyframes": [
              { "at": 1, "x": 100 }, { "at": 0, "x": 0 }, { "at": 0.2, "opacity": 0 }, { "at": 0.6, "opacity": 1 } ] }""",
        )
        val (x, opacity) = animation.tracks
        assertThat(x.valueAt(0.25f)).isWithin(0.01f).of(25f)
        assertThat(opacity.valueAt(0f)).isEqualTo(0f)
        assertThat(opacity.valueAt(0.4f)).isWithin(0.001f).of(0.5f)
        assertThat(opacity.valueAt(1f)).isEqualTo(1f)
    }

    @Test fun twoKeyframesAtOnePlaceJump() {
        val track = animation("""{ "keyframes": [ { "at": 0.5, "y": 1 }, { "at": 0.5, "y": 9 }, { "at": 1, "y": 9 } ] }""").tracks.single()
        assertThat(track.valueAt(0.49f)).isEqualTo(1f)
        assertThat(track.valueAt(0.5f)).isEqualTo(9f)
    }

    @Test fun positionsFollowDelayAndRepeat() {
        val tracks = emptyList<SkinTrack>()
        val once = SkinAnimation(tracks, durationMs = 1000, delayMs = 500)
        assertThat(listOf(0L, 500L, 1000L, 9000L, Long.MAX_VALUE).map { once.positionAt(it) }).containsExactly(0f, 0f, 0.5f, 1f, 1f).inOrder()

        val loop = once.copy(repeat = SkinRepeat.LOOP)
        assertThat(loop.positionAt(1750)).isEqualTo(0.25f)
        // One round of it ends on the last keyframe, not back on the first.
        assertThat(loop.positionAt(loop.roundMs, once = true)).isEqualTo(1f)

        val pingpong = once.copy(repeat = SkinRepeat.PINGPONG)
        assertThat(pingpong.positionAt(2250)).isEqualTo(0.25f)
        assertThat(pingpong.positionAt(3000)).isEqualTo(0.5f)
        assertThat(pingpong.positionAt(99_999, once = true)).isEqualTo(0f)
    }

    @Test fun posesAddMovesAndMultiplyScales() {
        val pose = SkinPose()
        val grow = SkinPoseState(SkinCondition("liked"), mapOf(SkinMotionProperty.SCALE to 2f, SkinMotionProperty.X to 10f))
        grow.addTo(pose, 0.5f)
        grow.addTo(pose, 1f)
        assertThat(pose[SkinMotionProperty.SCALE]).isEqualTo(3f)
        assertThat(pose[SkinMotionProperty.X]).isEqualTo(15f)
        assertThat(pose[SkinMotionProperty.OPACITY]).isEqualTo(1f)
        pose.reset()
        assertThat(pose[SkinMotionProperty.SCALE]).isEqualTo(1f)
    }

    @Test fun readsAnElementsMotionAndDropsWhatIsBad() {
        val element = player(
            """{ "elements": [ { "type": "box", "animate": "a", "enter": { "animation": "b", "eachSong": true },
              "on": { "like": "c", "nope": "d", "beat": 5.5, "play": {} },
              "states": [
                { "when": "!playing", "opacity": 7, "transition": "spring" },
                { "when": "liked", "scale": 1.5, "transition": { "seconds": 99, "easing": "linear" } },
                { "when": "liked" }, { "scale": 2 }, 3 ] } ] }""",
        ).pages.single().single()
        assertThat(element.motion).isEqualTo(
            SkinElementMotion(
                animate = listOf("a"),
                enter = SkinEnter("b", eachSong = true),
                on = mapOf(SkinEvent.LIKE to "c", SkinEvent.BEAT to "5.5"),
                states = listOf(
                    SkinPoseState(
                        SkinCondition("playing", negate = true), mapOf(SkinMotionProperty.OPACITY to 1f), SkinPoseTransition(spring = SkinSpring()),
                    ),
                    SkinPoseState(
                        SkinCondition("liked"), mapOf(SkinMotionProperty.SCALE to 1.5f), SkinPoseTransition(10_000, SkinEasing.Linear),
                    ),
                ),
            ),
        )
        assertThat(player("""{ "elements": [ { "type": "box", "animation": "spin" } ] }""").pages.single().single().motion).isNull()
    }

    @Test fun animationsAreClampedAndEmptyOnesSkipped() {
        val animations = player(
            """{ "animations": { "ok": { "clock": "Bass", "seconds": 0, "repeat": "loop", "keyframes": [ { "x": 1 }, { "x": 99999 }, { "x": 3 } ] },
              "none": { "keyframes": [] }, "bad": 3, "empty": { "keyframes": [ { "at": 1 } ] } } }""",
        ).animations
        assertThat(animations.keys).containsExactly("ok")
        val ok = animations.getValue("ok")
        assertThat(ok.clock).isEqualTo(SkinClock.BASS)
        assertThat(ok.durationMs).isEqualTo(50)
        assertThat(ok.tracks.single().keys.map { it.at to it.value }).containsExactly(0f to 1f, 0.5f to 2000f, 1f to 3f).inOrder()
    }

    @Test fun backgroundLayersAreCappedAndFlat() {
        val layer = """{ "type": "color", "opacity": 3, "animation": "breathe", "layers": [ { "type": "color" } ] }"""
        val layers = player("""{ "background": { "layers": [ {}, ${List(9) { layer }.joinToString()} ] } }""").background.layers
        assertThat(layers).hasSize(3)
        assertThat(layers.first()).isEqualTo(
            SkinBackground(SkinBackgroundType.COLOR, loop = SkinBackgroundLoop(SkinBackgroundLoopType.BREATHE)),
        )
        assertThat(player("{}").background).isEqualTo(SkinBackground())
    }

    @Test fun driftNeverShowsTheLayersEdge() {
        val drift = SkinBackgroundLoop(SkinBackgroundLoopType.DRIFT, amount = 1f)
        val pose = SkinPose()
        for (step in 0..100) {
            pose.reset()
            drift.addTo(pose, step / 100f)
            val spare = (pose[SkinMotionProperty.SCALE] - 1f) / 2
            assertThat(maxOf(pose[SkinMotionProperty.X], -pose[SkinMotionProperty.X])).isAtMost(spare + 1e-4f)
            assertThat(maxOf(pose[SkinMotionProperty.Y], -pose[SkinMotionProperty.Y])).isAtMost(spare + 1e-4f)
        }
    }
}

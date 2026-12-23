package com.lastwave.app.data.sound

import com.lastwave.app.playback.CrossfadeCurve
import com.lastwave.app.playback.CrossfadeShape
import com.lastwave.app.playback.automix.api.AutoMixSettings
import com.lastwave.app.playback.automix.api.TransitionDurationMode
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class SoundParserTest {

    private fun module(blocks: String, movers: String = "", controls: String = "") =
        SoundParser.parse("""{ "id": "test", "name": "Test", "controls": [$controls], "movers": [$movers], "blocks": [$blocks] }""")

    private fun problem(blocks: String, movers: String = "", controls: String = ""): String =
        assertThrows(InvalidSound::class.java) { module(blocks, movers, controls) }.message.orEmpty()

    /** The exact numbers, because the native side reads them by position. */
    @Test
    fun `an 8D module becomes the program the engine reads`() {
        val spec = module(
            blocks = """
                { "id": "far", "type": "reverb", "space": "plate", "amount": "${'$'}room" },
                { "type": "space", "in": "song", "around": { "from": 0, "to": 360, "by": "orbit" } },
                { "type": "mix", "with": "far", "mix": 0.5 }
            """,
            movers = """{ "id": "orbit", "type": "wave", "shape": "circle", "rate": 0.1 }""",
            controls = """{ "id": "room", "label": "Room", "min": 0, "max": 0.8, "default": 0.4 }""",
        )
        val zero = listOf(0f, -1f, 0f)
        fun fixed(value: Float) = listOf(value, -1f, 0f)
        val expected = listOf(3f, 2f, 1f) +
            listOf(10f, 0f, -1f) + fixed(2f) + listOf(0f, 0f, 0.8f) + zero + zero + zero + zero + zero + fixed(1f) + 0f +
            listOf(14f, 0f, -1f) + listOf(0f, 1f, 360f) + zero + fixed(1f) + fixed(60f) + zero + zero + zero + fixed(1f) + 0f +
            listOf(0f, 2f, 1f) + fixed(1f) + fixed(1f) + zero + zero + zero + zero + zero + fixed(0.5f) + 0f +
            listOf(0f, 0f) + zero + zero + zero + zero + zero + zero + 0f + 0f +
            listOf(1f, 0f) + fixed(2f) + fixed(0.1f) + zero + zero + zero + zero + 0f + 0f +
            0.5f
        assertArrayEquals(expected.toFloatArray(), spec.program, 1e-6f)
        assertEquals("Room", spec.controls.single().label)
    }

    @Test
    fun `a module can change how songs meet, but not switch it on`() {
        val spec = SoundParser.parse(
            """{ "id": "club", "name": "Club", "controls": [{ "id": "len", "min": 2, "max": 40, "default": 6 }],
                "crossfade": { "seconds": "${'$'}len", "curve": "dip" }, "automix": { "seconds": 20, "bassSwap": false } }""",
        )
        val sound = ActiveSound(spec, mapOf("len" to 30f, "old" to 1f))
        assertEquals(12_000L, spec.transitions.crossfadeMs(sound.values))
        assertEquals(CrossfadeShape.DIP, spec.transitions.crossfadeShape(sound.values))
        val chosen = AutoMixSettings(autoMixEnabled = false, targetDurationSeconds = 14)
        val mixed = spec.transitions.applyTo(chosen, sound.values)
        assertEquals(chosen.copy(durationMode = TransitionDurationMode.MANUAL, targetDurationSeconds = 20, spectralFilterSweepsEnabled = false), mixed)
        assertEquals(chosen, module("""{ "type": "gain" }""").transitions.applyTo(chosen, emptyMap()))
        assertEquals(null, module("""{ "type": "gain" }""").transitions.crossfadeMs(emptyMap()))
        assertThrows(InvalidSound::class.java) { SoundParser.parse("""{ "id": "x", "name": "X", "crossfade": { "curve": "steep" } }""") }
        assertThrows(InvalidSound::class.java) { SoundParser.parse("""{ "id": "x", "name": "X", "automix": { "enabled": true } }""") }
    }

    @Test
    fun `controls keep the listener's values within range`() {
        val spec = module("""{ "type": "gain", "level": "${'$'}x" }""", controls = """{ "id": "x", "min": 0, "max": 2, "default": 1 }""")
        assertEquals(0.5f, spec.program.last(), 0f)
        assertEquals(1f, ActiveSound(spec, SoundModules.decodeValues("x=9;y;z=NaN")).program().last(), 0f)
        assertEquals(0.25f, ActiveSound(spec).with(mapOf("x" to 0.5f)).program().last(), 0f)
        assertEquals(mapOf("x" to 0.5f), SoundModules.decodeValues(SoundModules.encodeValues(mapOf("x" to 0.5f))))
        assertEquals(0.5f, spec.program.last(), 0f)
    }

    @Test
    fun `one choice can set many things`() {
        val spec = SoundParser.parse(
            """{ "id": "pick", "name": "Pick",
                "controls": [
                    { "id": "style", "type": "choice", "options": [{ "label": "Soft" }, { "label": "Hard", "value": "clip" }, { "label": "Folded", "value": "fold" }], "default": "Hard" },
                    { "id": "wide", "type": "switch", "default": true },
                    { "id": "freq", "min": 100, "max": 10000, "scale": "log", "default": 1000 }
                ],
                "presets": [{ "name": "Bent", "values": { "style": "Folded", "wide": false } }],
                "automix": { "bassSwap": "${'$'}wide" },
                "blocks": [{ "type": "gain" }] }""",
        )
        val (style, wide, freq) = spec.controls
        assertEquals(1f, style.default, 0f)
        assertEquals(1f, wide.default, 0f)
        assertEquals(0.5f, freq.along(freq.default), 1e-5f)
        assertEquals(1000f, freq.valueAt(0.5f), 0.1f)
        assertEquals(mapOf("style" to 2f, "wide" to 0f, "freq" to 1000f), spec.presets.single().values)
        assertEquals(false, spec.transitions.applyTo(AutoMixSettings(), spec.presets.single().values).spectralFilterSweepsEnabled)
    }

    @Test
    fun `a pick is looked up between the controls and the movers`() {
        val spec = module(
            blocks = """{ "type": "drive", "shape": "${'$'}style", "amount": { "pick": "${'$'}style", "values": [2, 10, 6] }, "bias": { "from": 0, "to": 1, "by": "slow" } }""",
            movers = """{ "id": "slow", "type": "map", "x": { "from": 0, "to": 1, "by": "${'$'}style" }, "points": [0, 1], "smooth": false }""",
            controls = """{ "id": "style", "type": "choice", "options": [{ "label": "A", "value": "tape" }, { "label": "B", "value": "soft" }, { "label": "C", "value": "fold" }] }""",
        )
        val zero = listOf(0f, -1f, 0f)
        fun look(vararg points: Float) = listOf(7f, 0f) + listOf(0f, 0f, 1f) + zero + zero + zero + zero + zero + 0f + points.size.toFloat() + points.toList()
        val expected = listOf(1f, 4f, 1f) +
            // amount from 2 to 10 by the first look-up, shape from 0 to 4 by the second, bias by the maker's own mover behind both
            listOf(3f, 0f, -1f) + listOf(2f, 1f, 8f) + listOf(0f, 2f, 4f) + listOf(0f, 3f, 1f) + zero + zero + zero + zero + listOf(1f, -1f, 0f) + 0f +
            listOf(0f, 0f) + zero + zero + zero + zero + zero + zero + 0f + 0f +
            look(0f, 1f, 0.5f) + look(0.5f, 0f, 1f) +
            listOf(7f, 0f) + listOf(0f, 0f, 1f) + zero + zero + zero + zero + zero + 0f + 2f + 0f + 1f +
            0f
        assertArrayEquals(expected.toFloatArray(), spec.program, 1e-6f)
    }

    @Test
    fun `a logo is drawn from shapes`() {
        fun logo(text: String) = SoundParser.parse("""{ "id": "x", "name": "X", "blocks": [{ "type": "gain" }], "logo": $text }""").logo!!
        val logo = logo("""{ "background": ["#102030", "#80FFFFFF"], "shapes": [{ "path": "M4 4 L20 20 A6 6 0 0 1 8 8 Z", "stroke": "#FFFFFF" }] }""")
        assertEquals(listOf(0xFF102030.toInt(), 0x80FFFFFF.toInt()), logo.background)
        assertEquals(4, logo.shapes.single().path.size)
        for (bad in listOf(
            """{ "shapes": [] }""",
            """{ "background": "blue" }""",
            """{ "background": "#102030", "shapes": [{ "path": "M4 4 L20 20" }] }""",
            """{ "background": "#102030", "shapes": [{ "path": "hello", "fill": "#FFFFFF" }] }""",
        )) assertThrows(bad, InvalidSound::class.java) { logo(bad) }
    }

    @Test
    fun `crossfade shapes start and end where they should`() {
        for (shape in CrossfadeShape.entries) {
            assertEquals(1f, CrossfadeCurve.outgoingGain(0f, shape), 1e-6f)
            assertEquals(0f, CrossfadeCurve.incomingGain(0f, shape), 1e-6f)
            assertEquals(0f, CrossfadeCurve.outgoingGain(1f, shape), 1e-6f)
            assertEquals(1f, CrossfadeCurve.incomingGain(1f, shape), 1e-6f)
        }
        assertEquals(0f, CrossfadeCurve.outgoingGain(0.5f, CrossfadeShape.DIP), 1e-6f)
        assertEquals(1f, CrossfadeCurve.incomingGain(0.5f, CrossfadeShape.OVERLAP), 1e-6f)
    }

    @Test
    fun `a formula becomes steps`() {
        // low + (in - low) * a, stored, then in - low
        assertEquals(
            listOf(1f, 10f, 1f, 0f, 1f, 10f, 4f, 0f, 1f, 4f, 5f, 0f, 3f, 0f, 2f, 10f, 1f, 0f, 1f, 10f, 4f, 0f),
            SoundFormula.compile("low = low + (in - low) * a; in - low"),
        )
        assertEquals(listOf(0f, 2f, 0f, 3f, 0f, 2f, 19f, 0f, 19f, 0f, 7f, 0f), SoundFormula.compile("-2^3^2"))
        assertEquals(listOf(1f, 2f, 0f, 0f, 22f, 0f, 0f, 0.5f, 24f, 0f, 23f, 0f), SoundFormula.compile("if(side > 0, .5, random())"))
    }

    @Test
    fun `a bad formula says why`() {
        fun reason(text: String) = assertThrows(InvalidSound::class.java) { SoundFormula.compile(text) }.message.orEmpty()
        assertTrue(reason("").contains("must end"))
        assertTrue(reason("x = in;").contains("must end"))
        assertTrue(reason("in * drive").contains("drive"))
        assertTrue(reason("in = 1; in").contains("cannot give in"))
        assertTrue(reason("tanh(in").contains("needs )"))
        assertTrue(reason("in in").contains("extra"))
        assertTrue(reason("in & 1").contains("&"))
        assertTrue(reason("min(in)").contains("needs ,"))
        assertTrue(reason("(".repeat(400) + "in").contains("nested"))
        assertTrue(reason("in" + "+in".repeat(200)).contains("too long"))
    }

    @Test
    fun `a mistake is refused and named`() {
        assertTrue(problem("").contains("no blocks"))
        assertTrue(problem("""{ "type": "echo" }""").contains("echo"))
        assertTrue(problem("""{ "type": "delay", "tiem": 3 }""").contains("tiem"))
        assertTrue(problem("""{ "type": "delay", "time": "long" }""").contains("long is not a number"))
        assertTrue(problem("""{ "type": "reverb", "space": "cave" }""").contains("room, hall, plate"))
        assertTrue(problem("""{ "id": "a", "type": "gain", "in": "a" }""").contains("must come before"))
        assertTrue(problem("""{ "type": "gain", "in": "b" }""").contains("no block b"))
        assertTrue(problem("""{ "type": "gain", "level": "${'$'}x" }""").contains("no control x"))
        assertTrue(problem("""{ "type": "gain", "level": { "from": 0, "to": 1, "by": "x" } }""").contains("no mover x"))
        assertTrue(problem("""{ "type": "gain" }""", movers = """{ "type": "knob" }""").contains("no type knob"))
        assertTrue(problem("""{ "type": "gain", "formula": "in" }""").contains("formula"))
        assertTrue(problem("""{ "type": "gain" }""", controls = """{ "id": "x", "min": 1, "max": 1 }""").contains("above min"))
        val choice = """{ "id": "x", "type": "choice", "options": ["A", "B"] }"""
        assertTrue(problem("""{ "type": "gain", "level": { "pick": "${'$'}x", "values": [1] } }""", controls = choice).contains("2 values"))
        assertTrue(problem("""{ "type": "gain" }""", controls = """{ "id": "x", "type": "choice", "options": ["A"] }""").contains("2 to"))
        assertTrue(problem("""{ "type": "gain" }""", controls = """{ "id": "x", "scale": "log" }""").contains("above 0"))
        assertTrue(problem("""{ "type": "gain" }""", movers = """{ "type": "map" }""").contains("points"))
    }
}

package com.lastwave.app.data.sound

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
            listOf(0f, 0f) + zero + zero + zero +
            listOf(1f, 0f) + fixed(2f) + fixed(0.1f) + zero +
            0.5f
        assertArrayEquals(expected.toFloatArray(), spec.program, 1e-6f)
        assertEquals("Room", spec.controls.single().label)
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
        assertTrue(reason("in" + "+in".repeat(80)).contains("too long"))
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
    }
}

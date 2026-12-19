package com.lastwave.app.ui.player

import org.junit.Assert.assertEquals
import org.junit.Test

class LetterboxBarTest {

    private val w = 32
    private val h = 90
    private val black = 0xFF000000.toInt()
    private val picture = 0xFF8A6040.toInt()

    /** A frame with [top] and [bottom] black rows around a coloured picture. */
    private fun frame(top: Int, bottom: Int) = IntArray(w * h) { i ->
        val y = i / w
        if (y < top || y >= h - bottom) black else picture
    }

    @Test
    fun cinematicBarsAreMeasured() {
        assertEquals(11f / h, letterboxBarFraction(frame(11, 11), w, h), 1e-4f)
    }

    @Test
    fun smallerSideWinsSoCropStaysEven() {
        assertEquals(9f / h, letterboxBarFraction(frame(14, 9), w, h), 1e-4f)
    }

    @Test
    fun noBarsOrOneSidedDarkEdgeIsLeftAlone() {
        assertEquals(0f, letterboxBarFraction(frame(0, 0), w, h))
        assertEquals(0f, letterboxBarFraction(frame(20, 0), w, h))
        assertEquals(0f, letterboxBarFraction(frame(1, 1), w, h))
    }

    @Test
    fun allBlackSceneIsNotALetterbox() {
        assertEquals(0f, letterboxBarFraction(IntArray(w * h) { black }, w, h))
    }
}

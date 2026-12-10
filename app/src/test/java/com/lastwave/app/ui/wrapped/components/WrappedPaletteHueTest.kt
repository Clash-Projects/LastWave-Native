package com.lastwave.app.ui.wrapped.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class WrappedPaletteHueTest {
    @Test
    fun warmCoversNeverTurnGreen() {
        for (hue in listOf(20f, 35f, 55f, 70f, 90f)) {
            val safe = containerSafe(hue)
            assertFalse("hue $hue became $safe", safe in 97f..160f)
        }
    }

    @Test
    fun coolHuesAreKept() {
        assertEquals(220f, containerSafe(220f))
        assertEquals(130f, containerSafe(130f))
    }
}

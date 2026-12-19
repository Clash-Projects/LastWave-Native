package com.lastwave.app.data.music

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

/**
 * Runs the reflective ContentHints adapter against the real InnerTubeX on the
 * test runtime classpath. A changed withStreamCapabilities arity returns null,
 * which silently turns InnerTubeX off for playback; this fails instead.
 */
class InnerTubeXContentHintsTest {
    private fun flag(hints: Any, name: String): Boolean =
        hints.javaClass.getMethod("get$name").invoke(hints) as Boolean

    @Test
    fun `audio hints reach the real InnerTubeX with SABR off and bounded ranges on`() {
        val hints = InnerTubeXStreamExtractor.innerTubeXContentHints(premium = false)
        assertNotNull("withStreamCapabilities arity changed; InnerTubeX would be disabled", hints)
        assertEquals("com.metrolist.innertubex.extraction.ContentHints", hints!!.javaClass.name)
        assertEquals(true, flag(hints, "AllowHls"))
        assertEquals(false, flag(hints, "AllowSabr"))
        assertEquals(true, flag(hints, "AllowBoundedRange"))
        assertEquals(false, flag(hints, "AllowProgressive"))
        assertEquals(false, flag(hints, "Premium"))
    }

    @Test
    fun `premium hints keep the stream capabilities`() {
        val hints = InnerTubeXStreamExtractor.innerTubeXContentHints(premium = true)!!
        assertEquals(true, flag(hints, "Premium"))
        assertEquals(false, flag(hints, "AllowSabr"))
    }
}

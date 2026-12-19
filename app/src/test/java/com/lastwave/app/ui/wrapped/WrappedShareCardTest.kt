package com.lastwave.app.ui.wrapped

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A blank layer export must fall back to the on-screen copy instead of sharing a black card. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], manifest = Config.NONE, application = Application::class)
class WrappedShareCardTest {
    private fun filled(color: Int) = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }
    /** A dark slide base with one coloured glow, like a real card. */
    private fun slide() = filled(Color.rgb(7, 20, 43)).apply {
        for (x in 0 until 32) for (y in 0 until 32) setPixel(x, y, Color.rgb(103, 232, 249))
    }

    @Test
    fun blackOrClearExportsAreBlank() {
        assertTrue(isBlank(filled(Color.BLACK)))
        assertTrue(isBlank(filled(Color.TRANSPARENT)))
    }

    @Test
    fun onlyTheBaseFillIsBlank() {
        // The near-black slide base alone still reads as a black card.
        assertTrue(isBlank(filled(Color.rgb(7, 20, 43))))
    }

    @Test
    fun aSlideWithGlowsIsNotBlank() {
        assertFalse(isBlank(slide()))
    }

    @Test
    fun aBlankExportUsesTheScreenCopy() = runTest {
        val screen = slide()
        assertSame(screen, chooseCard(exported = { filled(Color.BLACK) }, fromScreen = { screen }))
    }

    @Test
    fun aGoodExportSkipsTheScreenCopy() = runTest {
        val export = slide()
        var screenCopied = false
        val card = chooseCard(exported = { export }, fromScreen = { screenCopied = true; null })
        assertSame(export, card)
        assertFalse(screenCopied)
    }

    @Test
    fun noCardWhenBothFail() = runTest {
        // shareWrappedCard returns false on null, before the chooser opens.
        assertNull(chooseCard(exported = { null }, fromScreen = { null }))
        assertNull(chooseCard(exported = { filled(Color.TRANSPARENT) }, fromScreen = { null }))
        // Never share a blank screen copy either.
        assertNull(chooseCard(exported = { filled(Color.BLACK) }, fromScreen = { filled(Color.BLACK) }))
    }
}

package com.lastwave.app.ui.wrapped

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import org.junit.Assert.assertFalse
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

    @Test
    fun blackOrClearExportsAreBlank() {
        assertTrue(isBlank(filled(Color.BLACK)))
        assertTrue(isBlank(filled(Color.TRANSPARENT)))
    }

    @Test
    fun aColouredSlideIsNotBlank() {
        assertFalse(isBlank(filled(Color.rgb(40, 20, 90))))
    }
}

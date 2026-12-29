package com.lastwave.app.ui.player.lyricsshare

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class SharePhotoTest {
    private val photo = SharePhoto("content://photo")

    @Test fun theFirstPartIsTheLargestInTheMiddle() {
        val wide = photo.window(2_000, 1_000, 0.5f)
        assertThat(listOf(wide.left, wide.top, wide.width, wide.height)).containsExactly(750f, 0f, 500f, 1_000f).inOrder()
        val tall = photo.window(1_000, 2_000, 1f)
        assertThat(listOf(tall.left, tall.top, tall.width, tall.height)).containsExactly(0f, 500f, 1_000f, 1_000f).inOrder()
    }

    @Test fun aDragMovesThePartAndStopsAtTheEdge() {
        // One screen pixel is two of the photo here.
        val dragged = photo.moved(2_000, 1_000, 1f, 500f, panX = 100f, panY = 0f)
        assertThat(dragged.window(2_000, 1_000, 1f).left).isWithin(0.1f).of(300f)
        val far = photo.moved(2_000, 1_000, 1f, 500f, panX = -9_000f, panY = 9_000f)
        assertThat(far.window(2_000, 1_000, 1f).left).isWithin(0.1f).of(1_000f)
        assertThat(far.x).isWithin(0.001f).of(0.75f)
    }

    @Test fun aPinchKeepsThePointUnderTheFingers() {
        val before = photo.window(2_000, 1_000, 1f)
        val pinched = photo.moved(2_000, 1_000, 1f, 500f, 0f, 0f, by = 2f, atX = 125f, atY = -50f)
        val after = pinched.window(2_000, 1_000, 1f)
        assertThat(pinched.zoom).isEqualTo(2f)
        assertThat(after.left + (250f + 125f) * after.width / 500f).isWithin(0.1f).of(before.left + (250f + 125f) * before.width / 500f)
        assertThat(photo.moved(2_000, 1_000, 1f, 500f, 0f, 0f, by = 99f).zoom).isEqualTo(MAX_PHOTO_ZOOM)
        assertThat(photo.moved(2_000, 1_000, 1f, 500f, 0f, 0f, by = 0.1f).zoom).isEqualTo(1f)
    }
}

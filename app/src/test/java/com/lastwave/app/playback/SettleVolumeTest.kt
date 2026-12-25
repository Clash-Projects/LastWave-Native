package com.lastwave.app.playback

import android.app.Application
import androidx.media3.exoplayer.ExoPlayer
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [34], application = Application::class)
class SettleVolumeTest {
    private val deck = mockk<ExoPlayer>(relaxed = true)
    private val player = mockk<MusicPlayer>(relaxed = true) {
        every { player } returns deck
        every { appVolume } returns 0.5f
        every { playerDelegate.isInitialized() } returns true
        every { outgoingPlayer } returns null
        every { hotSwapActive } returns false
        every { pauseFade } returns null
        every { autoMixCoordinator.get().isBlending } returns false
    }

    @Test
    fun interruptedFadeEndsAtTheInAppVolume() {
        player.settleVolume()
        verify { deck.volume = 0.5f }
    }

    @Test
    fun aRunningCrossfadeKeepsItsOwnLevels() {
        every { player.outgoingPlayer } returns mockk(relaxed = true)
        player.settleVolume()
        verify(exactly = 0) { deck.volume = any() }
    }
}

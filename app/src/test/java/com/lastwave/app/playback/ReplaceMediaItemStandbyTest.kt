package com.lastwave.app.playback

import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ShuffleOrder
import com.google.common.truth.Truth.assertThat
import io.mockk.every
import io.mockk.justRun
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.slot
import io.mockk.unmockkObject
import io.mockk.verify
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class ReplaceMediaItemStandbyTest {

    @Before
    fun setUp() {
        mockkObject(PlaybackDiagnostics)
        justRun { PlaybackDiagnostics.event(any(), any()) }
    }

    @After
    fun tearDown() {
        unmockkObject(PlaybackDiagnostics)
    }

    @Test
    fun swappedDeckUpdatesPrimaryStandbyAndPreservesActiveSecondaryShuffleOrder() {
        val originalItem = MediaItem.Builder()
            .setMediaId("track-1")
            .setUri("https://example.com/old.flac")
            .build()
            .withManualQueueId(42L)
        val replacementItem = MediaItem.Builder()
            .setMediaId("track-1")
            .setUri("https://example.com/new.flac")
            .build()
        val secondaryShuffleOrder = listOf(2, 0, 1)

        val primary = fakeDeck(itemCount = 3, shuffleEnabled = false)
        val secondary = fakeDeck(
            itemCount = 3,
            shuffleEnabled = true,
            shuffleOrder = secondaryShuffleOrder,
            itemAt = { originalItem },
        )
        val primaryDelegate = ResettableLazy { primary }.also { it.value }
        val musicPlayer = fakeMusicPlayer(
            active = secondary,
            secondary = secondary,
            primaryDelegate = primaryDelegate,
            standbyArmed = true,
        )

        musicPlayer.replaceMediaItemPreservingShuffle(index = 1, mediaItem = replacementItem)

        val secondaryItemSlot = slot<MediaItem>()
        val secondaryOrderSlot = slot<ShuffleOrder>()
        verify(exactly = 1) { secondary.replaceMediaItem(1, capture(secondaryItemSlot)) }
        verify(exactly = 1) { secondary.setShuffleOrder(capture(secondaryOrderSlot)) }
        assertThat(secondaryItemSlot.captured.localConfiguration?.uri?.toString())
            .isEqualTo("https://example.com/new.flac")
        assertThat(secondaryItemSlot.captured.manualQueueId()).isEqualTo(42L)
        assertThat(readShuffleOrder(secondaryOrderSlot.captured)).isEqualTo(secondaryShuffleOrder)

        val primaryItemSlot = slot<MediaItem>()
        verify(exactly = 1) { primary.replaceMediaItem(1, capture(primaryItemSlot)) }
        verify(exactly = 0) { primary.setShuffleOrder(any()) }
        assertThat(primaryItemSlot.captured.localConfiguration?.uri?.toString())
            .isEqualTo("https://example.com/new.flac")
        assertThat(primaryItemSlot.captured.manualQueueId()).isEqualTo(42L)
    }

    @Test
    fun primaryActiveUpdatesSecondaryStandbyAndPreservesPrimaryShuffleOrder() {
        val originalItem = MediaItem.Builder()
            .setMediaId("track-2")
            .setUri("https://example.com/old2.flac")
            .build()
        val replacementItem = MediaItem.Builder()
            .setMediaId("track-2")
            .setUri("https://example.com/new2.flac")
            .build()
        val primaryShuffleOrder = listOf(1, 2, 0)

        val primary = fakeDeck(
            itemCount = 3,
            shuffleEnabled = true,
            shuffleOrder = primaryShuffleOrder,
            itemAt = { originalItem },
        )
        val secondary = fakeDeck(itemCount = 3, shuffleEnabled = false)
        val primaryDelegate = ResettableLazy { primary }.also { it.value }
        val musicPlayer = fakeMusicPlayer(
            active = primary,
            secondary = secondary,
            primaryDelegate = primaryDelegate,
            standbyArmed = true,
        )

        musicPlayer.replaceMediaItemPreservingShuffle(index = 2, mediaItem = replacementItem)

        val primaryOrderSlot = slot<ShuffleOrder>()
        verify(exactly = 1) { primary.replaceMediaItem(2, replacementItem) }
        verify(exactly = 1) { primary.setShuffleOrder(capture(primaryOrderSlot)) }
        assertThat(readShuffleOrder(primaryOrderSlot.captured)).isEqualTo(primaryShuffleOrder)

        verify(exactly = 1) { secondary.replaceMediaItem(2, replacementItem) }
        verify(exactly = 0) { secondary.setShuffleOrder(any()) }
    }

    @Test
    fun armedStandbyWithShuffleEnabledPreservesBothDecksShuffleOrder() {
        val originalItem = MediaItem.Builder()
            .setMediaId("track-1")
            .setUri("https://example.com/old.flac")
            .build()
        val replacementItem = MediaItem.Builder()
            .setMediaId("track-1")
            .setUri("https://example.com/new.flac")
            .build()
        val activeOrder = listOf(1, 0, 2)
        val standbyOrder = listOf(2, 1, 0)

        val primary = fakeDeck(itemCount = 3, shuffleEnabled = true, shuffleOrder = standbyOrder)
        val secondary = fakeDeck(
            itemCount = 3,
            shuffleEnabled = true,
            shuffleOrder = activeOrder,
            itemAt = { originalItem },
        )
        val primaryDelegate = ResettableLazy { primary }.also { it.value }
        val musicPlayer = fakeMusicPlayer(
            active = secondary,
            secondary = secondary,
            primaryDelegate = primaryDelegate,
            standbyArmed = true,
        )

        musicPlayer.replaceMediaItemPreservingShuffle(index = 1, mediaItem = replacementItem)

        val activeOrderSlot = slot<ShuffleOrder>()
        val standbyOrderSlot = slot<ShuffleOrder>()
        verify(exactly = 1) { secondary.replaceMediaItem(1, replacementItem) }
        verify(exactly = 1) { secondary.setShuffleOrder(capture(activeOrderSlot)) }
        assertThat(readShuffleOrder(activeOrderSlot.captured)).isEqualTo(activeOrder)

        verify(exactly = 1) { primary.replaceMediaItem(1, replacementItem) }
        verify(exactly = 1) { primary.setShuffleOrder(capture(standbyOrderSlot)) }
        assertThat(readShuffleOrder(standbyOrderSlot.captured)).isEqualTo(standbyOrder)
    }

    @Test
    fun disarmedStandbyIsNotUpdated() {
        val originalItem = MediaItem.Builder()
            .setMediaId("track-0")
            .setUri("https://example.com/old0.flac")
            .build()
        val replacementItem = MediaItem.Builder()
            .setMediaId("track-0")
            .setUri("https://example.com/new0.flac")
            .build()

        val primary = fakeDeck(itemCount = 3, shuffleEnabled = false)
        val secondary = fakeDeck(
            itemCount = 3,
            shuffleEnabled = true,
            shuffleOrder = listOf(2, 1, 0),
            itemAt = { originalItem },
        )
        val primaryDelegate = ResettableLazy { primary }.also { it.value }
        val musicPlayer = fakeMusicPlayer(
            active = secondary,
            secondary = secondary,
            primaryDelegate = primaryDelegate,
            standbyArmed = false,
        )

        musicPlayer.replaceMediaItemPreservingShuffle(index = 0, mediaItem = replacementItem)

        verify(exactly = 1) { secondary.replaceMediaItem(0, replacementItem) }
        verify(exactly = 1) { secondary.setShuffleOrder(any()) }
        verify(exactly = 0) { primary.replaceMediaItem(any(), any()) }
    }

    @Test
    fun swappedDeckWithUninitializedPrimaryDoesNotInitializePrimaryOrDoubleReplaceActive() {
        val originalItem = MediaItem.Builder()
            .setMediaId("track-1")
            .setUri("https://example.com/old.flac")
            .build()
        val replacementItem = MediaItem.Builder()
            .setMediaId("track-1")
            .setUri("https://example.com/new.flac")
            .build()
        var primaryCreated = false
        val primaryDelegate = ResettableLazy {
            primaryCreated = true
            fakeDeck(itemCount = 3, shuffleEnabled = false)
        }
        val secondary = fakeDeck(
            itemCount = 3,
            shuffleEnabled = true,
            shuffleOrder = listOf(2, 0, 1),
            itemAt = { originalItem },
        )
        val musicPlayer = fakeMusicPlayer(
            active = secondary,
            secondary = secondary,
            primaryDelegate = primaryDelegate,
            standbyArmed = true,
        )

        musicPlayer.replaceMediaItemPreservingShuffle(index = 1, mediaItem = replacementItem)

        assertThat(primaryCreated).isFalse()
        verify(exactly = 1) { secondary.replaceMediaItem(1, replacementItem) }
        verify(exactly = 1) { secondary.setShuffleOrder(any()) }
    }

    @Test
    fun outOfRangeStandbyIndexSkipsStandbyWithoutDoubleReplacingActive() {
        val originalItem = MediaItem.Builder()
            .setMediaId("track-2")
            .setUri("https://example.com/old.flac")
            .build()
        val replacementItem = MediaItem.Builder()
            .setMediaId("track-2")
            .setUri("https://example.com/new.flac")
            .build()
        val primary = fakeDeck(itemCount = 1, shuffleEnabled = false)
        val secondary = fakeDeck(
            itemCount = 3,
            shuffleEnabled = true,
            shuffleOrder = listOf(1, 2, 0),
            itemAt = { originalItem },
        )
        val primaryDelegate = ResettableLazy { primary }.also { it.value }
        val musicPlayer = fakeMusicPlayer(
            active = secondary,
            secondary = secondary,
            primaryDelegate = primaryDelegate,
            standbyArmed = true,
        )

        musicPlayer.replaceMediaItemPreservingShuffle(index = 2, mediaItem = replacementItem)

        verify(exactly = 1) { secondary.replaceMediaItem(2, replacementItem) }
        verify(exactly = 1) { secondary.setShuffleOrder(any()) }
        verify(exactly = 0) { primary.replaceMediaItem(any(), any()) }
    }

    private fun fakeMusicPlayer(
        active: ExoPlayer,
        secondary: ExoPlayer?,
        primaryDelegate: ResettableLazy<ExoPlayer>,
        standbyArmed: Boolean,
    ): MusicPlayer = mockk(relaxed = true) {
        every { player } returns active
        every { secondaryPlayer } returns secondary
        every { playerDelegate } returns primaryDelegate
        every { crossfadeStandbyArmed } returns standbyArmed
    }

    private fun fakeDeck(
        itemCount: Int,
        shuffleEnabled: Boolean,
        shuffleOrder: List<Int> = (0 until itemCount).toList(),
        itemAt: (Int) -> MediaItem = { idx ->
            MediaItem.Builder().setMediaId("track-$idx").setUri("https://example.com/$idx.flac").build()
        },
    ): ExoPlayer {
        val timeline = fakeTimeline(shuffleOrder)
        return mockk(relaxed = true) {
            every { mediaItemCount } returns itemCount
            every { shuffleModeEnabled } returns shuffleEnabled
            every { currentTimeline } returns timeline
            every { getMediaItemAt(any()) } answers { itemAt(firstArg()) }
        }
    }

    private fun fakeTimeline(shuffleOrder: List<Int>): Timeline = mockk(relaxed = true) {
        every { isEmpty } returns shuffleOrder.isEmpty()
        every { getFirstWindowIndex(true) } returns (shuffleOrder.firstOrNull() ?: C.INDEX_UNSET)
        every { getNextWindowIndex(any(), Player.REPEAT_MODE_OFF, true) } answers {
            val current = firstArg<Int>()
            val pos = shuffleOrder.indexOf(current)
            if (pos == -1 || pos + 1 >= shuffleOrder.size) C.INDEX_UNSET else shuffleOrder[pos + 1]
        }
    }

    private fun readShuffleOrder(order: ShuffleOrder): List<Int> {
        val result = mutableListOf<Int>()
        var cursor = order.firstIndex
        while (cursor != C.INDEX_UNSET && result.size < order.length) {
            result.add(cursor)
            cursor = order.getNextIndex(cursor)
        }
        return result
    }
}

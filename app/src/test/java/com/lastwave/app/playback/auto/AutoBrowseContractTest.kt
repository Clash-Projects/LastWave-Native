package com.lastwave.app.playback.auto

import android.app.Application
import android.os.Bundle
import android.provider.MediaStore
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

class AutoBrowseContractTest {
    @Test fun pageClampsSizeAndNeverThrowsForBadPage() {
        assertThat(AutoBrowseContract.page(listOf(1, 2, 3), 0, 2)).containsExactly(1, 2).inOrder()
        assertThat(AutoBrowseContract.page(listOf(1, 2, 3), 1, 2)).containsExactly(3)
        assertThat(AutoBrowseContract.page(listOf(1, 2, 3), -1, 2)).isEmpty()
        assertThat(AutoBrowseContract.page(listOf(1, 2, 3), 9, 2)).isEmpty()
    }

    @Test fun identityIsStableForTheSameTrack() {
        val track = com.lastwave.app.playback.PlayableTrack("Song", "Artist", videoId = "abc")
        assertThat(AutoBrowseContract.identity(track)).isEqualTo(AutoBrowseContract.identity(track.copy()))
        assertThat(AutoBrowseContract.identity(track)).isNotEqualTo(AutoBrowseContract.identity(track.copy(videoId = "xyz")))
    }

    @Test fun rootContainsOnlyTheFourDriverSafeTabs() {
        assertThat(AutoBrowseContract.ROOT_TABS.map { it.first }).containsExactly(
            AutoBrowseContract.RECENT,
            AutoBrowseContract.LIBRARY,
            AutoBrowseContract.SPEED_DIAL,
            AutoBrowseContract.PODCASTS,
        ).inOrder()
        assertThat(AutoBrowseContract.ROOT_TABS.map { it.first }.distinct()).hasSize(4)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], manifest = Config.NONE, application = Application::class)
class AutoVoiceRequestTest {
    @Test fun structuredArtistRequestUsesArtistFocus() {
        val extras = Bundle().apply {
            putString(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/artist")
            putString(MediaStore.EXTRA_MEDIA_ARTIST, "Björk")
        }
        val request = AutoVoiceRequest.from(null, extras)
        assertThat(request.focus).isEqualTo(AutoVoiceRequest.Focus.ARTIST)
        assertThat(request.query).isEqualTo("Björk")
    }

    @Test fun emptyRequestHasEmptyQueryForResume() {
        assertThat(AutoVoiceRequest.from("  ", null).query).isEmpty()
        assertThat(AutoVoiceRequest.from("", Bundle()).focus).isEqualTo(AutoVoiceRequest.Focus.ANY)
    }

    @Test fun songAndPlaylistRequestsUseStructuredSearchTerms() {
        val song = AutoVoiceRequest.from(null, Bundle().apply {
            putString(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/audio")
            putString(MediaStore.EXTRA_MEDIA_TITLE, "Jóga")
            putString(MediaStore.EXTRA_MEDIA_ARTIST, "Björk")
        })
        assertThat(song.focus).isEqualTo(AutoVoiceRequest.Focus.SONG)
        assertThat(song.query).isEqualTo("Jóga Björk")

        val playlist = AutoVoiceRequest.from(null, Bundle().apply {
            putString(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/playlist")
            putString("android.intent.extra.playlist", "Road Trip")
        })
        assertThat(playlist.focus).isEqualTo(AutoVoiceRequest.Focus.PLAYLIST)
        assertThat(playlist.query).isEqualTo("Road Trip")
    }
}

class AutoBrowseCacheTest {
    @Test fun expiredEntryIsDroppedOnRead() {
        var now = 100L
        val cache = AutoBrowseCache<String>(2, 10L) { now }
        cache.put("x", "value")
        assertThat(cache.get("x")).isEqualTo("value")
        now = 110L
        assertThat(cache.get("x")).isNull()
    }
}

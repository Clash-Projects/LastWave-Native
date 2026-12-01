package com.lastwave.app.playback.auto

import android.os.Bundle
import android.provider.MediaStore
import com.google.common.truth.Truth.assertThat
import org.junit.Test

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
}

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

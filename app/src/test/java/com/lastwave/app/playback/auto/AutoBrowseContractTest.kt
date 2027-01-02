package com.lastwave.app.playback.auto

import android.app.Application
import android.os.Bundle
import android.provider.MediaStore
import com.google.common.truth.Truth.assertThat
import com.lastwave.app.playback.PlayableTrack
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

class AutoBrowseContractTest {
    @Test fun pageClampsSizeAndNeverThrowsForBadPage() {
        assertThat(AutoBrowseContract.pageRange(3, 0, 2)).isEqualTo(0..1)
        assertThat(AutoBrowseContract.pageRange(3, 1, 2)).isEqualTo(2..2)
        assertThat(AutoBrowseContract.pageRange(3, -1, 2)).isEmpty()
        assertThat(AutoBrowseContract.pageRange(3, 9, 2)).isEmpty()
        assertThat(AutoBrowseContract.pageRange(3, Int.MAX_VALUE, 50)).isEmpty()
    }

    @Test fun everyRowOfALongListIsReachedThroughMoreFolders() {
        listOf(0, 1, 199, 200, 220, 221, 260, 1_000).forEach { size ->
            val seen = mutableListOf<Int>()
            var id = "auto:playlist:7"
            while (true) {
                val (list, offset) = AutoBrowseContract.openedList(id)
                assertThat(list).isEqualTo("auto:playlist:7")
                val range = AutoBrowseContract.chunkRange(size, offset)
                seen += range
                if (range.isEmpty() || range.last + 1 >= size) break
                id = AutoBrowseContract.moreId(list, range.last + 1)
            }
            assertThat(seen).isEqualTo((0 until size).toList())
        }
    }

    @Test fun countsReadNaturally() {
        assertThat(listOf(null, 0, 1, 12).map(AutoBrowseContract::songCount)).containsExactly("", "", "1 song", "12 songs").inOrder()
    }

    @Test fun identityIsStableForTheSameTrack() {
        val track = com.lastwave.app.playback.PlayableTrack("Song", "Artist", videoId = "abc")
        assertThat(AutoBrowseContract.identity(track)).isEqualTo(AutoBrowseContract.identity(track.copy()))
        assertThat(AutoBrowseContract.identity(track)).isNotEqualTo(AutoBrowseContract.identity(track.copy(videoId = "xyz")))
    }

    @Test fun downloadsTakeThePlaceOfPodcastsWhenTheseAreOff() {
        assertThat(AutoBrowseContract.rootTabs(podcasts = true)).containsExactly(
            AutoBrowseContract.HOME, AutoBrowseContract.LIBRARY, AutoBrowseContract.HISTORY, AutoBrowseContract.PODCASTS,
        ).inOrder()
        assertThat(AutoBrowseContract.rootTabs(podcasts = false).last()).isEqualTo(AutoBrowseContract.DOWNLOADS)
        assertThat(AutoBrowseContract.rootTabs(podcasts = true, limit = 2)).hasSize(2)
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

    @Test fun rowIdsLeadBackToTheirListAndSong() {
        val track = PlayableTrack("Song", "Artist", videoId = "abc")
        val source = "auto:yt:PL%3Ax"
        val id = AutoBrowseContract.trackId(source, track)
        assertThat(AutoBrowseContract.playRequest(id))
            .isEqualTo(AutoBrowseContract.PlayRequest.Track(source, AutoBrowseContract.identity(track)))
        assertThat(AutoBrowseContract.playRequest(AutoBrowseContract.shuffleId(source)))
            .isEqualTo(AutoBrowseContract.PlayRequest.Shuffled(source))
        assertThat(AutoBrowseContract.playRequest(AutoBrowseContract.playAllId(source)))
            .isEqualTo(AutoBrowseContract.PlayRequest.All(source))
    }

    @Test fun ownCopyWinsOnlyWhenItIsTheSongThatWasNamed() {
        val request = AutoVoiceRequest.from("Halo Beyonce", null)
        val own = PlayableTrack("Halo", "Beyonce", playbackUrl = "file:///halo")
        val other = PlayableTrack("Halo Theme", "Someone", playbackUrl = "file:///other")
        val online = PlayableTrack("Halo", "Beyoncé", videoId = "abc")
        assertThat(AutoVoiceRequest.bestSong(request, listOf(other, own), listOf(online))).isEqualTo(own)
        assertThat(AutoVoiceRequest.bestSong(request, listOf(other), listOf(online))).isEqualTo(online)
        assertThat(AutoVoiceRequest.bestSong(request, listOf(other), emptyList())).isEqualTo(other)
        assertThat(AutoVoiceRequest.bestSong(request, emptyList(), emptyList())).isNull()
    }

    @Test fun downloadsAndGenresAreUnderstood() {
        assertThat(AutoVoiceRequest.from("my downloaded music", null).wantsDownloads).isTrue()
        assertThat(AutoVoiceRequest.from("Downloads", null).wantsDownloads).isTrue()
        assertThat(AutoVoiceRequest.from("Halo", null).wantsDownloads).isFalse()
        val genre = AutoVoiceRequest.from(null, Bundle().apply {
            putString(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/genre")
            putString("android.intent.extra.genre", "Jazz")
        })
        assertThat(genre.focus).isEqualTo(AutoVoiceRequest.Focus.GENRE)
        assertThat(genre.query).isEqualTo("Jazz")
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

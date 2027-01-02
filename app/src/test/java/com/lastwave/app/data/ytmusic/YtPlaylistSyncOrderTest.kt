package com.lastwave.app.data.ytmusic

import android.app.Application
import com.lastwave.app.data.generate.GeneratedTrack
import com.lastwave.app.data.generate.youtubeVideoIdOrNull
import com.lastwave.app.data.music.InnerTubeMusicApi
import com.lastwave.app.data.music.YouTubeMusicTrack
import com.lastwave.app.data.music.YouTubePlaylistResult
import com.lastwave.app.data.music.YtOwnedPlaylist
import com.lastwave.app.data.music.YtOwnedPlaylistItem
import com.lastwave.app.data.playlist.PlaylistRepository
import com.lastwave.app.data.playlist.SavedPlaylist
import com.lastwave.app.ui.playlist.PlaylistTrackSort
import com.lastwave.app.ui.playlist.playlistTrackDisplayIndices
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], manifest = Config.NONE, application = Application::class)
class YtPlaylistSyncOrderTest {
    private val a = track("aaaaaaaaaaa")
    private val b = track("bbbbbbbbbbb")
    private val c = track("ccccccccccc")
    private val d = track("ddddddddddd")
    private val file = GeneratedTrack("Device song", "Artist", url = "content://media/external/audio/media/1")

    @Test
    fun remoteTailStaysBeforeTheNewLocalSongAcrossRepeatedSyncs() = runTest {
        val store = Store(listOf(a, b, d), listOf(a, b, c), listOf(a, b))
        val sync = store.sync(backgroundScope)

        assertTrue(sync.syncNow())

        assertEquals(listOf(a, b, c, d), store.local.tracks)
        assertEquals(listOf(a, b, c, d), store.remote)
        val displayed = playlistTrackDisplayIndices(
            store.local.tracks, store.local.tracks, PlaylistTrackSort.DATE_ADDED,
            ascending = false, query = "",
        ).map { store.local.tracks[it] }
        assertEquals(listOf(d, c, b, a), displayed)
        assertEquals(0, (sync.state.value as YtSyncState.Completed).failedPlaylists)
        assertTrue(sync.syncNow())
        assertEquals(listOf(a, b, c, d), store.local.tracks)
        assertEquals(1, store.localWrites)
    }

    @Test
    fun remotePrefixKeepsItsPosition() = runTest {
        val store = Store(listOf(a, b), listOf(c, a, b), listOf(a, b))

        assertTrue(store.sync(backgroundScope).syncNow())

        assertEquals(listOf(c, a, b), store.local.tracks)
    }

    @Test
    fun remoteMiddleKeepsItsPosition() = runTest {
        val store = Store(listOf(a, b, d), listOf(a, c, b), listOf(a, b))

        assertTrue(store.sync(backgroundScope).syncNow())

        assertEquals(listOf(a, c, b, d), store.local.tracks)
        assertEquals(listOf(a, c, b, d), store.remote)
    }

    @Test
    fun localFilesStayBetweenTheirExistingNeighbors() = runTest {
        val store = Store(listOf(a, file, b, d), listOf(a, b, c), listOf(a, b))

        assertTrue(store.sync(backgroundScope).syncNow())

        assertEquals(listOf(a, file, b, c, d), store.local.tracks)
        assertEquals(listOf(a, b, c, d), store.remote)
    }

    @Test
    fun localCustomOrderIsKeptWhenThereAreNoRemoteAdditions() = runTest {
        val store = Store(listOf(b, file, a, d), listOf(a, b), listOf(a, b))

        assertTrue(store.sync(backgroundScope).syncNow())

        assertEquals(listOf(b, file, a, d), store.local.tracks)
        assertEquals(0, store.localWrites)
        assertEquals(listOf(a, b, d), store.remote)
    }

    @Test
    fun remoteAdditionDoesNotUndoLocalCustomOrder() = runTest {
        val store = Store(listOf(b, file, a, d), listOf(a, c, b), listOf(a, b))

        assertTrue(store.sync(backgroundScope).syncNow())

        assertEquals(listOf(b, file, a, c, d), store.local.tracks)
        assertEquals(listOf(a, c, b, d), store.remote)
    }

    @Test
    fun remoteDuplicateDoesNotReplaceAnExistingLocalSong() = runTest {
        val remoteCopy = d.copy(url = c.url)
        val store = Store(listOf(a, b, d), listOf(remoteCopy, a, b), listOf(a, b))
        val sync = store.sync(backgroundScope)

        assertTrue(sync.syncNow())

        assertEquals(listOf(a, b, d), store.local.tracks)
        assertEquals(0, (sync.state.value as YtSyncState.Completed).failedPlaylists)
    }

    @Test
    fun remoteDuplicateDoesNotReplaceADeviceFile() = runTest {
        val remoteCopy = file.copy(url = c.url)
        val store = Store(listOf(a, file, b, d), listOf(remoteCopy, a, b), listOf(a, b))
        val sync = store.sync(backgroundScope)

        assertTrue(sync.syncNow())

        assertEquals(listOf(a, file, b, d), store.local.tracks)
        assertEquals(0, (sync.state.value as YtSyncState.Completed).failedPlaylists)
    }

    @Test
    fun removalsStillPropagateInBothDirections() = runTest {
        val store = Store(listOf(a, c), listOf(a, b), listOf(a, b, c))

        assertTrue(store.sync(backgroundScope).syncNow())

        assertEquals(listOf(a), store.local.tracks)
        assertEquals(listOf(a), store.remote)
    }

    @Test
    fun incompleteRemoteReadDoesNotChangeLocalOrderOrBaseline() = runTest {
        val store = Store(listOf(a, b, d), listOf(a, c), listOf(a, b))
        store.complete = false
        val sync = store.sync(backgroundScope)

        assertTrue(sync.syncNow())

        assertEquals(listOf(a, b, d), store.local.tracks)
        assertEquals(listOf(a, b).map { it.youtubeVideoIdOrNull() }, store.mapping.lastSyncedVideoIds)
        assertEquals(0, store.localWrites)
        assertEquals(1, (sync.state.value as YtSyncState.Completed).failedPlaylists)
    }

    private fun track(id: String) =
        GeneratedTrack(id, "Artist", url = "https://music.youtube.com/watch?v=$id")

    private class Store(
        localTracks: List<GeneratedTrack>,
        var remote: List<GeneratedTrack>,
        baseline: List<GeneratedTrack>,
    ) {
        var local = SavedPlaylist(1L, "Mix", "", "custom", localTracks, 1L)
        var mapping = YtPlaylistMapping("PL_TEST", "Mix", lastSyncedVideoIds = baseline.map { it.youtubeVideoIdOrNull()!! })
        var complete = true
        var localWrites = 0
        private val repository = mockk<PlaylistRepository>()
        private val api = mockk<InnerTubeMusicApi>()
        private val auth = mockk<YtMusicAuthManager>()
        private val preferences = mockk<YtMusicPreferences>()
        private val library = mockk<YtMusicLibraryManager>()

        init {
            every { auth.connection } returns MutableStateFlow(
                YtConnection(cookies = mapOf("SID" to "test"), accountName = "Test"),
            )
            coEvery { auth.refreshCookiesFromCookieManager() } returns true
            every { preferences.playlistSyncMutex } returns Mutex()
            every { preferences.syncedPlaylistIds } returns flowOf(null)
            coEvery { preferences.isSyncActive() } returns true
            coEvery { preferences.mappings() } answers { mapOf(1L to mapping) }
            coEvery { preferences.setMappings(any()) } answers {
                mapping = firstArg<Map<Long, YtPlaylistMapping>>().getValue(1L)
            }
            coEvery { preferences.setLastSyncAt(any()) } returns Unit
            coEvery { library.refresh() } returns Unit
            coEvery { repository.getAll() } answers { listOf(local) }
            coEvery { repository.replaceTracksForSync(1L, any(), any()) } answers {
                if (thirdArg<List<GeneratedTrack>>() != local.tracks) null else {
                    localWrites++
                    local.copy(tracks = secondArg()).also { local = it }
                }
            }
            coEvery { api.fetchOwnedPlaylist("PL_TEST", any()) } answers {
                YtOwnedPlaylist("PL_TEST", "Mix", remote.map {
                    val id = it.youtubeVideoIdOrNull()!!
                    YtOwnedPlaylistItem(id, "set_$id")
                }, complete)
            }
            coEvery { api.fetchPlaylist("PL_TEST", any(), any(), any()) } answers {
                YouTubePlaylistResult("PL_TEST", "Mix", tracks = remote.map {
                    YouTubeMusicTrack(it.youtubeVideoIdOrNull()!!, it.name, it.artist)
                })
            }
            coEvery { api.addVideosToRemotePlaylist("PL_TEST", any()) } answers {
                remote = remote + secondArg<List<String>>().map { id ->
                    local.tracks.first { it.youtubeVideoIdOrNull() == id }
                }
                true
            }
            coEvery { api.removeVideosFromRemotePlaylist("PL_TEST", any()) } answers {
                val removed = secondArg<List<Pair<String, String>>>().map { it.second }.toSet()
                remote = remote.filterNot { it.youtubeVideoIdOrNull() in removed }
                true
            }
        }

        fun sync(scope: CoroutineScope) =
            YtMusicSyncManager(repository, api, auth, preferences, library, scope)
    }
}

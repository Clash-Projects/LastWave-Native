package com.lastwave.app.data.playlist

import android.app.Application
import android.content.Context
import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.generate.GeneratedTrack
import com.lastwave.app.data.ytmusic.YtLikedSongsSync
import com.lastwave.app.data.local.SettingsPreferences
import io.mockk.coEvery
import io.mockk.mockk
import io.mockk.every
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], manifest = Config.NONE, application = Application::class)
class LikedSongsManagerTest {
    private val song = GeneratedTrack("Song", "Artist", url = "https://music.youtube.com/watch?v=abcdefghijk")
    private val alias = song.copy(name = "Song (Official Video)")

    @Test
    fun firstTapUsesSavedLikeEvenBeforeTheHeartFlowLoads() = runTest {
        val store = Store(listOf(song))
        val manager = store.manager(backgroundScope)
        assertThat(manager.likedTrackKeys.value).isEmpty()
        assertThat(manager.toggle(alias)).isFalse()
        assertThat(store.saved.tracks).isEmpty()
        assertThat(manager.likedTrackKeys.value).isEmpty()
    }

    @Test
    fun concurrentTapsDoNotReuseAStaleDesiredState() = runTest {
        val store = Store(emptyList())
        val manager = store.manager(backgroundScope)
        val results = List(10) { async { manager.toggle(song) } }.awaitAll()
        assertThat(results.count { it }).isEqualTo(5)
        assertThat(store.saved.tracks).isEmpty()
    }

    @Test
    fun repeatedMediaRatingsAreIdempotent() = runTest {
        val store = Store(emptyList())
        val manager = store.manager(backgroundScope)
        manager.setLiked(song, true)
        manager.setLiked(alias, true)
        assertThat(store.saved.tracks).containsExactly(song)
        manager.setLiked(alias, false)
        manager.setLiked(song, false)
        assertThat(store.saved.tracks).isEmpty()
    }

    @Test
    fun compareAndSwapConflictRetriesWithoutLosingAnotherSong() = runTest {
        val store = Store(emptyList())
        val other = GeneratedTrack("Other", "Artist", url = "https://music.youtube.com/watch?v=lmnopqrstuv")
        store.conflictOnce = other
        val manager = store.manager(backgroundScope)
        manager.like(song)
        assertThat(store.saved.tracks).containsExactly(other, song)
    }

    @Test
    fun hydrateLoadsPersistedLikedTrackKeysWithoutStartingSync() = runTest {
        val store = Store(listOf(song))
        val sync = mockk<YtLikedSongsSync>(relaxed = true).also {
            every { it.mutationMutex } returns Mutex()
        }
        val manager = store.manager(backgroundScope, likeSync = sync)

        assertThat(manager.likedTrackKeys.value).isEmpty()
        manager.hydrate()
        // Wait for the IO coroutine started by hydrate().
        val deadline = System.currentTimeMillis() + 5_000L
        while (manager.likedTrackKeys.value.isEmpty() && System.currentTimeMillis() < deadline) {
            Thread.sleep(10)
        }

        assertThat(song.isLikedIn(manager.likedTrackKeys.value)).isTrue()
        assertThat(alias.isLikedIn(manager.likedTrackKeys.value)).isTrue()
        verify(exactly = 0) { sync.start() }
    }

    @Test
    fun hydrateDoesNotOverwriteNewerOptimisticToggle() = runTest {
        val readGate = CompletableDeferred<Unit>()
        val readStarted = CompletableDeferred<Unit>()
        val readFinished = CompletableDeferred<Unit>()
        val store = Store(listOf(song))
        coEvery { store.repository.getLikedSongs() } coAnswers {
            if (!readStarted.isCompleted) {
                val staleSnapshot = store.saved
                readStarted.complete(Unit)
                readGate.await()
                readFinished.complete(Unit)
                staleSnapshot
            } else {
                store.saved
            }
        }
        val manager = store.manager(backgroundScope)

        manager.hydrate()
        readStarted.await()
        // While the initial hydrate read is still in flight, toggle unlikes the song.
        assertThat(manager.toggle(song)).isFalse()
        assertThat(store.saved.tracks).isEmpty()
        assertThat(song.isLikedIn(manager.likedTrackKeys.value)).isFalse()

        // Releasing the stale snapshot read (which still contains `song`) must not re-light the heart.
        readGate.complete(Unit)
        readFinished.await()
        advanceUntilIdle()
        // Allow the Dispatchers.IO refresh() continuation after getLikedSongs() to run.
        Thread.sleep(50)
        assertThat(song.isLikedIn(manager.likedTrackKeys.value)).isFalse()
    }

    @Test
    fun startHydratesLikedTrackKeysBeforeMigrationsFinish() = runTest {
        val store = Store(listOf(song))
        val migrationGate = CompletableDeferred<String>()
        val settings = mockk<SettingsPreferences> {
            every { localOnlyLikedTracks } returns flow { emit(migrationGate.await()) }
        }
        val manager = store.manager(backgroundScope, settingsPreferences = settings)

        try {
            manager.start()
            val deadline = System.currentTimeMillis() + 5_000L
            while (manager.likedTrackKeys.value.isEmpty() && System.currentTimeMillis() < deadline) {
                Thread.sleep(10)
            }

            assertThat(song.isLikedIn(manager.likedTrackKeys.value)).isTrue()
        } finally {
            migrationGate.complete("")
        }
    }

    private class Store(tracks: List<GeneratedTrack>) {
        var saved = SavedPlaylist(1L, "Liked Songs", "", LIKED_SONGS_MODE, tracks, 0L)
        var conflictOnce: GeneratedTrack? = null
        val repository = mockk<PlaylistRepository>()

        init {
            coEvery { repository.getLikedSongs() } answers { saved }
            coEvery { repository.ensureLikedSongs() } answers { saved }
            coEvery { repository.replaceTracksForSync(any(), any(), any()) } answers {
                val conflict = conflictOnce
                if (conflict != null) {
                    conflictOnce = null
                    saved = saved.copy(tracks = saved.tracks + conflict)
                    null
                } else if (thirdArg<List<GeneratedTrack>>() != saved.tracks) {
                    null
                } else {
                    saved = saved.copy(tracks = secondArg())
                    saved
                }
            }
        }

        fun manager(
            scope: kotlinx.coroutines.CoroutineScope,
            settingsPreferences: SettingsPreferences = mockk(relaxed = true),
            likeSync: YtLikedSongsSync = mockk(relaxed = true) { every { mutationMutex } returns Mutex() },
        ) = LikedSongsManager(
            mockk<Context>(relaxed = true), repository, scope, settingsPreferences, likeSync,
        )
    }
}

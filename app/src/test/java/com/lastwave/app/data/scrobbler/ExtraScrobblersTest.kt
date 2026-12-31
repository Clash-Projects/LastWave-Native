package com.lastwave.app.data.scrobbler

import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.local.db.ListeningHistoryDao
import com.lastwave.app.data.local.db.PendingScrobbleEntity
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ExtraScrobblersTest {
    private class FakeService(override val service: ExtraService) : ExtraScrobbler {
        val submitted = mutableListOf<Pair<Listen, ScrobblerAccount>>()
        val playing = mutableListOf<Pair<Listen, ScrobblerAccount>>()
        override val batchSize = 4
        override val defaultServer = "https://default.example"
        val requests = mutableListOf<List<Listen>>()
        var rejects: (Listen) -> Boolean = { false }
        var accepts = true
        var gate: CompletableDeferred<Unit>? = null

        override suspend fun submit(listens: List<Listen>, account: ScrobblerAccount): SubmitResult {
            requests += listens
            submitted += listens.map { it to account }
            gate?.await()
            return when {
                !accepts -> SubmitResult.RETRY
                listens.any(rejects) -> SubmitResult.REJECTED
                else -> SubmitResult.ACCEPTED
            }
        }

        override suspend fun nowPlaying(listen: Listen, account: ScrobblerAccount): Boolean {
            playing += listen to account
            return accepts
        }
    }

    /** Stands in for the database: a second [Fixture] on the same rows is the app after a restart. */
    private class Fixture(scope: TestScope, val pending: MutableList<PendingScrobbleEntity> = mutableListOf()) {
        var retries = 0
        var databaseFails = false
        val history = mockk<ListeningHistoryDao>(relaxed = true) {
            coEvery { addPendingScrobble(any()) } answers {
                if (databaseFails) throw java.io.IOException("disk full")
                val row = firstArg<PendingScrobbleEntity>()
                if (pending.none { it.id == row.id }) pending += row
            }
            coEvery { oldestPendingScrobbles(any(), any(), any()) } answers {
                pending.filter { it.service == firstArg<String>() && it.account == secondArg<String>() }
                    .sortedBy { it.startedAtSec }.take(thirdArg())
            }
            coEvery { removePendingScrobbles(any()) } answers {
                val ids = firstArg<List<String>>()
                pending.removeAll { it.id in ids }
            }
        }
        val accounts = ExtraService.entries.associateWith { MutableStateFlow(ScrobblerAccount("token", "user")) }
        val listenBrainz = FakeService(ExtraService.LISTENBRAINZ)
        val libreFm = FakeService(ExtraService.LIBREFM)
        val prefs = mockk<ExtraScrobblerPreferences> {
            accounts.forEach { (service, flow) ->
                every { account(service) } returns flow
                coEvery { current(service) } answers { flow.value }
            }
        }
        val manager = ExtraScrobblers(prefs, listOf(listenBrainz, libreFm), history, scope.backgroundScope) { retries++ }

        // The upload every start begins with runs before the test does anything.
        init { scope.runCurrent() }
    }

    @Test fun successfulSubmissionsEmitOnlyTheirProviderOnce() = runTest {
        val fixture = Fixture(this)
        val events = mutableListOf<ExtraService>()
        backgroundScope.launch(kotlinx.coroutines.test.UnconfinedTestDispatcher(testScheduler)) {
            fixture.manager.scrobbleEvents.collect { events += it }
        }
        fixture.listenBrainz.accepts = false
        val listen = Listen("Artist", "Song", startedAtSec = 1_800_000_000)
        fixture.manager.submit(listen)
        runCurrent()
        assertThat(events).containsExactly(ExtraService.LIBREFM)
        fixture.listenBrainz.accepts = true
        fixture.manager.submit(listen)
        runCurrent()
        fixture.manager.submit(listen)
        runCurrent()
        assertThat(events).containsExactly(ExtraService.LIBREFM, ExtraService.LISTENBRAINZ).inOrder()
    }

    @Test fun stalledServiceDoesNotDelayOtherProvider() = runTest {
        val fixture = Fixture(this)
        fixture.listenBrainz.gate = CompletableDeferred()
        val listen = Listen("Artist", "Song", startedAtSec = 1_800_000_000)
        fixture.manager.submit(listen)
        runCurrent()
        assertThat(fixture.libreFm.submitted.map { it.first }).containsExactly(listen)
        fixture.listenBrainz.gate?.complete(Unit)
    }

    @Test fun failedListenRetriesWithoutDuplicatingSuccessfulProvider() = runTest {
        val fixture = Fixture(this)
        fixture.listenBrainz.accepts = false
        val listen = Listen("Artist", "Song", startedAtSec = 1_800_000_000)
        fixture.manager.submit(listen)
        runCurrent()
        fixture.listenBrainz.accepts = true
        fixture.manager.submit(listen)
        runCurrent()
        assertThat(fixture.listenBrainz.submitted.map { it.first }).containsExactly(listen, listen).inOrder()
        assertThat(fixture.libreFm.submitted.map { it.first }).containsExactly(listen)
    }

    @Test fun nowPlayingFlushesOfflineQueueAndOnlyDeduplicatesSuccess() = runTest {
        val fixture = Fixture(this)
        val listen = Listen("Artist", "Song", startedAtSec = 1_800_000_000)
        fixture.listenBrainz.accepts = false
        fixture.manager.submit(listen)
        fixture.manager.nowPlaying(listen)
        runCurrent()
        fixture.listenBrainz.accepts = true
        fixture.manager.nowPlaying(listen)
        runCurrent()
        fixture.manager.nowPlaying(listen)
        runCurrent()
        assertThat(fixture.listenBrainz.submitted.map { it.first }).containsExactly(listen, listen, listen).inOrder()
        assertThat(fixture.listenBrainz.playing).hasSize(2)
        assertThat(fixture.libreFm.submitted).hasSize(1)
        assertThat(fixture.libreFm.playing).hasSize(1)
    }

    @Test fun accountReplacementCannotReceiveOldPendingListens() = runTest {
        val fixture = Fixture(this)
        fixture.listenBrainz.accepts = false
        val oldListen = Listen("Artist", "Old", startedAtSec = 1_800_000_000)
        fixture.manager.submit(oldListen)
        runCurrent()
        val replacement = ScrobblerAccount("new-token", "new-user")
        fixture.accounts.getValue(ExtraService.LISTENBRAINZ).value = replacement
        fixture.listenBrainz.accepts = true
        val newListen = Listen("Artist", "New", startedAtSec = 1_800_000_300)
        fixture.manager.submit(newListen)
        runCurrent()
        assertThat(fixture.listenBrainz.submitted.last()).isEqualTo(newListen to replacement)
        assertThat(fixture.listenBrainz.submitted).hasSize(2)
    }

    @Test fun replayAndNewConnectionReannounceSameTrack() = runTest {
        val fixture = Fixture(this)
        fixture.accounts.getValue(ExtraService.LISTENBRAINZ).value = ScrobblerAccount()
        val listen = Listen("Artist", "Song")
        fixture.manager.nowPlaying(listen)
        runCurrent()
        fixture.accounts.getValue(ExtraService.LISTENBRAINZ).value = ScrobblerAccount("token", "user")
        fixture.manager.nowPlaying(listen)
        runCurrent()
        fixture.manager.resetNowPlaying()
        fixture.manager.nowPlaying(listen)
        runCurrent()
        assertThat(fixture.listenBrainz.playing).hasSize(2)
        assertThat(fixture.libreFm.playing).hasSize(2)
    }

    @Test fun listenIsStoredBeforeAnyRequest() = runTest {
        val fixture = Fixture(this)
        fixture.manager.submit(listen(0))
        assertThat(fixture.listenBrainz.requests).isEmpty()
        assertThat(fixture.pending.map { it.service }).containsExactly("LISTENBRAINZ", "LIBREFM")
        // Background retry must already be booked in case the app dies before the request.
        assertThat(fixture.retries).isEqualTo(2)
        runCurrent()
        assertThat(fixture.pending).isEmpty()
    }

    @Test fun longOutageLosesNothingAndUploadsInOrderAfterRestart() = runTest {
        val before = Fixture(this)
        before.listenBrainz.accepts = false
        val listens = (0 until 250).map(::listen)
        listens.shuffled(kotlin.random.Random(1)).forEach { before.manager.submit(it) }
        runCurrent()
        assertThat(before.retries).isGreaterThan(0)
        assertThat(before.pending).hasSize(250)

        val after = Fixture(this, before.pending)
        runCurrent()
        assertThat(after.listenBrainz.submitted.map { it.first }).containsExactlyElementsIn(listens).inOrder()
        assertThat(after.listenBrainz.requests.size).isLessThan(100)
        assertThat(after.pending).isEmpty()
    }

    @Test fun fiveRepeatsOfOneSongAreFiveListens() = runTest {
        val fixture = Fixture(this)
        val repeats = (0L until 5L).map { Listen("Artist", "Song", startedAtSec = 1_800_000_000 + it * 200) }
        repeats.forEach { fixture.manager.submit(it) }
        runCurrent()
        assertThat(fixture.listenBrainz.submitted.map { it.first }).containsExactlyElementsIn(repeats).inOrder()
    }

    @Test fun rejectedListenIsDroppedAndTheRestStillUpload() = runTest {
        val fixture = Fixture(this)
        val bad = listen(2)
        fixture.listenBrainz.rejects = { it == bad }
        (0 until 6).forEach { fixture.manager.submit(listen(it)) }
        runCurrent()
        val accepted = fixture.listenBrainz.requests.filter { bad !in it }.flatten()
        assertThat(accepted).containsExactlyElementsIn((0 until 6).filter { it != 2 }.map(::listen)).inOrder()
        assertThat(fixture.pending).isEmpty()
    }

    @Test fun listenSurvivesATemporaryDatabaseFailure() = runTest {
        val fixture = Fixture(this)
        fixture.databaseFails = true
        fixture.manager.submit(listen(0))
        runCurrent()
        assertThat(fixture.listenBrainz.submitted).isEmpty()
        assertThat(fixture.manager.flushAll()).isFalse()
        fixture.databaseFails = false
        assertThat(fixture.manager.flushAll()).isTrue()
        assertThat(fixture.listenBrainz.submitted.map { it.first }).containsExactly(listen(0))
        assertThat(fixture.libreFm.submitted.map { it.first }).containsExactly(listen(0))
    }

    @Test fun reconnectingWithTheServerTypedOutKeepsWaitingListens() = runTest {
        val fixture = Fixture(this)
        fixture.listenBrainz.accepts = false
        fixture.manager.submit(listen(0))
        runCurrent()
        fixture.listenBrainz.accepts = true
        val typedOut = ScrobblerAccount("new-token", "User", "https://default.example/")
        fixture.accounts.getValue(ExtraService.LISTENBRAINZ).value = typedOut
        runCurrent()
        assertThat(fixture.listenBrainz.submitted.last()).isEqualTo(listen(0) to typedOut)
        assertThat(fixture.pending).isEmpty()
    }

    @Test fun workerReportsWhetherAnythingIsLeft() = runTest {
        val fixture = Fixture(this)
        fixture.listenBrainz.accepts = false
        fixture.manager.submit(listen(0))
        runCurrent()
        assertThat(fixture.manager.flushAll()).isFalse()
        fixture.listenBrainz.accepts = true
        assertThat(fixture.manager.flushAll()).isTrue()
        assertThat(fixture.pending).isEmpty()
    }

    private fun listen(i: Int) = Listen("Artist", "Song $i", startedAtSec = 1_800_000_000L + i * 200)
}

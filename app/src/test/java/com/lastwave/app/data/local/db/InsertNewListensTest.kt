package com.lastwave.app.data.local.db

import android.app.Application
import androidx.room.Room
import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.repository.HomeTrack
import com.lastwave.app.data.scrobbler.ListenBrainzHistoryImport
import com.lastwave.app.data.scrobbler.ScrobblerAccount
import com.lastwave.app.data.scrobbler.listenBrainzHistoryRows
import com.lastwave.app.data.scrobbler.readListenBrainzExport
import io.mockk.mockk
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], manifest = Config.NONE, application = Application::class)
class InsertNewListensTest {
    private val base = 1_780_000_000_000L
    private lateinit var database: AppDatabase
    private lateinit var dao: ListeningHistoryDao

    @Before fun open() {
        database = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), AppDatabase::class.java)
            .allowMainThreadQueries().build()
        dao = database.listeningHistoryDao()
    }

    @After fun close() = database.close()

    private fun listen(source: String = "local", at: Long = base) =
        scrobbleListen(source, "me", "Short", "Band", "Album", at, durationMs = 120_000L)

    private fun matchedCanonical(eventId: String): String? = database.openHelper.readableDatabase.query(
        "SELECT canonicalEventId FROM listening_history_import_matches WHERE eventId = ?", arrayOf<Any>(eventId),
    ).use { if (it.moveToFirst()) it.getString(0) else null }

    @Test fun listenBrainzRecentAndExportWritersStoreEachPlayOnceInEitherOrder() = runBlocking<Unit> {
        val account = ScrobblerAccount("token", "Listener", "https://brainz.example/")
        val equivalentAccount = account.copy(user = "listener", server = "brainz.example")
        val importer = ListenBrainzHistoryImport(
            RuntimeEnvironment.getApplication(), mockk(), dao, mockk(), this,
        )
        val tracks = listOf(base, base + 120_000L).map { at ->
            HomeTrack("Short", "Band", null, at, 0, album = "Album", durationMs = 120_000L)
        }
        val archive = ByteArrayOutputStream().also { output ->
            ZipOutputStream(output).use { zip ->
                zip.putNextEntry(ZipEntry("listens/2026/1.jsonl"))
                tracks.forEach { track ->
                    zip.write(("""{"listened_at":${track.timestampMillis!! / 1000L},"track_metadata":{"track_name":"Short","artist_name":"Band","release_name":"Album","additional_info":{"duration_ms":120000}}}""" + "\n").toByteArray())
                }
                zip.closeEntry()
            }
        }.toByteArray()
        suspend fun importExport(): Int = readListenBrainzExport(ByteArrayInputStream(archive), equivalentAccount) { rows, _ ->
            dao.insertNewListens(rows)
        }.inserted

        for (exportFirst in listOf(false, true)) {
            dao.clearAll()
            assertThat(if (exportFirst) importExport() else importer.syncRecentTracks(account, tracks)).isEqualTo(2)
            assertThat(if (exportFirst) importer.syncRecentTracks(account, tracks) else importExport()).isEqualTo(0)
            assertThat(importer.syncRecentTracks(equivalentAccount, tracks)).isEqualTo(0)
            assertThat(importExport()).isEqualTo(0)
            assertThat(dao.getAll()).hasSize(2)
            assertThat(dao.getAll().map { it.sourceAccount }.toSet()).containsExactly("https://brainz.example|listener")
            assertThat(dao.getTrackSummaries().single().playCount).isEqualTo(2L)
            assertThat(dao.getTimelineEvents()).hasSize(2)

            assertThat(importer.syncRecentTracks(account.copy(server = "https://other.example"), tracks.take(1))).isEqualTo(1)
            assertThat(importer.syncRecentTracks(account.copy(user = "other"), tracks.take(1))).isEqualTo(1)
            assertThat(dao.getAll()).hasSize(4)
        }
    }

    @Test fun listenBrainzStatsSyncMatchesTheExactPlayWithoutHidingALastFmRepeat() = runBlocking<Unit> {
        val newer = listen("lastfm", base + 30_000L)
        val original = listen("lastfm")
        val account = ScrobblerAccount("token", "Listener")
        val remote = listenBrainzHistoryRows(account, listOf(HomeTrack("Short", "Band", null, base, 0))).single()

        assertThat(dao.insertNewListens(listOf(newer, original, remote))).isEqualTo(2)
        assertThat(matchedCanonical(remote.eventId)).isEqualTo(original.eventId)
        assertThat(dao.getAll()).containsExactly(newer, original)
        assertThat(dao.getTimelineEvents()).hasSize(2)
    }

    @Test fun keepsCloseRepeatPlaysFromOneSourceAcrossBatches() = runBlocking<Unit> {
        val first = listen("lastfm")
        val second = listen("lastfm", base + 120_000L)
        val third = listen("lastfm", base + 150_000L)
        assertThat(dao.insertNewListens(listOf(first, second))).isEqualTo(2)
        assertThat(dao.insertNewListens(listOf(third))).isEqualTo(1)
        assertThat(dao.insertNewListens(listOf(third, second, first))).isEqualTo(0)
        assertThat(dao.getAll()).containsExactly(first, second, third)
        assertThat(dao.getTrackSummaries().single().playCount).isEqualTo(3L)
        assertThat(dao.getListeningTimeMs()).isEqualTo(360_000L)
    }

    @Test fun aScrobbleOfALocalPlayIsSkippedButOnlyOnceAcrossBatchesAndReimports() = runBlocking<Unit> {
        val local = listen()
        val copy = listen("lastfm", base + 30_000L)
        val repeat = listen("lastfm", base + 150_000L)
        assertThat(dao.insertNewListens(listOf(local))).isEqualTo(1)
        assertThat(dao.insertNewListens(listOf(copy))).isEqualTo(0)
        assertThat(dao.insertNewListens(listOf(copy))).isEqualTo(0)
        assertThat(dao.insertNewListens(listOf(repeat))).isEqualTo(1)
        assertThat(dao.insertNewListens(listOf(copy, repeat, local))).isEqualTo(0)
        assertThat(dao.getAll()).containsExactly(local, repeat)
        assertThat(matchedCanonical(copy.eventId)).isEqualTo(local.eventId)
        assertThat(matchedCanonical(repeat.eventId)).isNull()
    }

    @Test fun reimportedAliasesCannotConsumeTheNextCanonicalRepeat() = runBlocking<Unit> {
        val first = listen()
        val second = listen(at = base + 120_000L)
        val firstCopy = listen("lastfm", base + 10_000L)
        val secondCopy = listen("lastfm", base + 130_000L)
        dao.insertNewListens(listOf(first, second))
        assertThat(dao.insertNewListens(listOf(firstCopy))).isEqualTo(0)
        assertThat(dao.insertNewListens(listOf(firstCopy))).isEqualTo(0)
        assertThat(dao.insertNewListens(listOf(secondCopy))).isEqualTo(0)
        assertThat(matchedCanonical(firstCopy.eventId)).isEqualTo(first.eventId)
        assertThat(matchedCanonical(secondCopy.eventId)).isEqualTo(second.eventId)
        assertThat(dao.getAll()).containsExactly(first, second)
    }

    @Test fun aCanonicalPlayCanAbsorbOneIdentityFromEachOtherSource() = runBlocking<Unit> {
        val local = listen()
        val lastfm = listen("lastfm", base + 10_000L)
        val listenbrainz = listen("listenbrainz", base + 20_000L)
        val takeout = listen("google_takeout", base + 30_000L)
        assertThat(dao.insertNewListens(listOf(local, lastfm, listenbrainz, takeout))).isEqualTo(1)
        assertThat(dao.insertNewListens(listOf(takeout, listenbrainz, lastfm, local))).isEqualTo(0)
        for (row in listOf(lastfm, listenbrainz, takeout)) {
            assertThat(matchedCanonical(row.eventId)).isEqualTo(local.eventId)
        }
        assertThat(dao.getAll()).containsExactly(local)
    }

    @Test fun unorderedTimestampsMatchNearestUnclaimedPlayDeterministically() = runBlocking<Unit> {
        val first = listen()
        val second = listen(at = base + 120_000L)
        val secondCopy = listen("lastfm", base + 110_000L)
        val firstCopy = listen("lastfm", base + 10_000L)
        dao.insertNewListens(listOf(second, first))
        assertThat(dao.insertNewListens(listOf(secondCopy, firstCopy))).isEqualTo(0)
        assertThat(matchedCanonical(secondCopy.eventId)).isEqualTo(second.eventId)
        assertThat(matchedCanonical(firstCopy.eventId)).isEqualTo(first.eventId)
        assertThat(dao.insertNewListens(listOf(firstCopy, secondCopy))).isEqualTo(0)
        assertThat(dao.getAll()).containsExactly(first, second)
    }

    @Test fun equallyNearCandidatesPreferEarlierTimestampThenEventId() = runBlocking<Unit> {
        val earlierZ = listen().copy(eventId = "z")
        val earlierA = earlierZ.copy(eventId = "a")
        val later = listen(at = base + 120_000L)
        dao.insert(listOf(later, earlierZ, earlierA))
        val copy = listen("lastfm", base + 60_000L)
        assertThat(dao.insertNewListens(listOf(copy))).isEqualTo(0)
        assertThat(matchedCanonical(copy.eventId)).isEqualTo("a")
    }

    @Test fun matchingUsesNormalizedTitleArtistNotVideoId() = runBlocking<Unit> {
        val local = listen().copy(videoId = "local-video")
        val copy = scrobbleListen("google_takeout", "me", " SHORT (Official Video) ", "Band - Topic", "", base + 10_000L)
            .copy(videoId = "other-video")
        assertThat(copy.trackKey).isEqualTo(local.trackKey)
        assertThat(dao.insertNewListens(listOf(local, copy))).isEqualTo(1)
        assertThat(dao.getAll()).containsExactly(local)
        assertThat(matchedCanonical(copy.eventId)).isEqualTo(local.eventId)
    }

    @Test fun takeoutMatchFillsMissingCanonicalVideoIdAndDuration() = runBlocking<Unit> {
        val local = listen().copy(durationMs = 0L)
        val takeout = listen("google_takeout", base + 10_000L).copy(videoId = "abcdefghijk", durationMs = 180_000L)
        assertThat(dao.insertNewListens(listOf(local, takeout))).isEqualTo(1)
        assertThat(dao.getAll()).containsExactly(local.copy(videoId = takeout.videoId, durationMs = takeout.durationMs))
        assertThat(dao.getTimelineEvents().single().videoId).isEqualTo(takeout.videoId)
        assertThat(dao.getListeningTimeMs()).isEqualTo(180_000L)
        assertThat(dao.insertNewListens(listOf(takeout))).isEqualTo(0)
    }

    @Test fun laterLocalMatchFillsDurationOfPreviouslyImportedTakeout() = runBlocking<Unit> {
        val takeout = listen("google_takeout").copy(videoId = "abcdefghijk", durationMs = 0L)
        val local = listen(at = base + 10_000L)
        assertThat(dao.insertNewListens(listOf(takeout))).isEqualTo(1)
        assertThat(dao.insertNewListens(listOf(local))).isEqualTo(0)
        assertThat(dao.getAll()).containsExactly(takeout.copy(durationMs = local.durationMs))
        assertThat(matchedCanonical(local.eventId)).isEqualTo(takeout.eventId)
    }

    @Test fun localAndListenBrainzMatchesFillMissingTakeoutAlbum() = runBlocking<Unit> {
        for ((index, source) in listOf("local", "listenbrainz").withIndex()) {
            val takeout = listen("google_takeout", base + index * 600_000L).copy(album = if (index == 0) "" else "   ")
            val matched = listen(source, takeout.listenedAtMillis + 10_000L)
            assertThat(dao.insertNewListens(listOf(takeout, matched))).isEqualTo(1)
            assertThat(dao.getAll().first { it.eventId == takeout.eventId }.album).isEqualTo(matched.album)
            assertThat(dao.getAlbumSummariesForSource(source).single().playCount).isEqualTo(1L)
        }
        assertThat(dao.getAlbumSummaries().single().playCount).isEqualTo(2L)
    }

    @Test fun albumEnrichmentPreservesKnownAlbumsAndIgnoresBlankIncomingAlbums() = runBlocking<Unit> {
        val known = listen().copy(album = "Original album")
        val different = listen("listenbrainz", base + 10_000L).copy(album = "Other album")
        val takeout = listen("google_takeout", base + 20_000L).copy(album = "")
        assertThat(dao.insertNewListens(listOf(known, different, takeout))).isEqualTo(1)
        assertThat(dao.getAll()).containsExactly(known)

        val blank = listen("google_takeout", base + 600_000L).copy(album = "")
        val whitespace = listen("listenbrainz", blank.listenedAtMillis + 10_000L).copy(album = "   ")
        assertThat(dao.insertNewListens(listOf(blank, whitespace))).isEqualTo(1)
        assertThat(dao.getAll().first { it.eventId == blank.eventId }).isEqualTo(blank)
    }

    @Test fun matchesNeverReplaceKnownCanonicalVideoIdOrDuration() = runBlocking<Unit> {
        val local = listen().copy(videoId = "original-id")
        val otherKnown = listen("google_takeout", base + 10_000L).copy(videoId = "different-id", durationMs = 240_000L)
        val unknown = listen("lastfm", base + 20_000L).copy(durationMs = 0L)
        assertThat(dao.insertNewListens(listOf(local, otherKnown, unknown))).isEqualTo(1)
        assertThat(dao.getAll()).containsExactly(local)
        assertThat(dao.getListeningTimeMs()).isEqualTo(local.durationMs)
    }

    @Test fun unknownMatchedMetadataDoesNotInventVideoIdOrDuration() = runBlocking<Unit> {
        val local = listen().copy(durationMs = 0L)
        val unknown = listen("google_takeout", base + 10_000L).copy(durationMs = 0L)
        assertThat(dao.insertNewListens(listOf(local, unknown))).isEqualTo(1)
        assertThat(dao.getAll()).containsExactly(local)
        assertThat(dao.getTimelineEvents().single().videoId).isNull()
    }

    @Test fun windowIsInclusiveButDoesNotMatchOtherTracksOrDistantYears() = runBlocking<Unit> {
        val boundary = listen()
        val outside = listen(at = base + 1_000_000L)
        val old = listen(at = 1_000_000L)
        dao.insert(listOf(boundary, outside, old))
        val atBoundary = listen("lastfm", base + SAME_PLAY_WINDOW_MS)
        val beyond = listen("lastfm", outside.listenedAtMillis + SAME_PLAY_WINDOW_MS + 1L)
        val otherTrack = scrobbleListen("lastfm", "me", "Other", "Band", "", old.listenedAtMillis)
        val oldCopy = listen("lastfm", old.listenedAtMillis - SAME_PLAY_WINDOW_MS)
        assertThat(dao.insertNewListens(listOf(beyond, oldCopy, atBoundary, otherTrack))).isEqualTo(2)
        assertThat(matchedCanonical(atBoundary.eventId)).isEqualTo(boundary.eventId)
        assertThat(matchedCanonical(oldCopy.eventId)).isEqualTo(old.eventId)
        assertThat(dao.getAll()).containsExactly(boundary, outside, old, beyond, otherTrack)
    }

    @Test fun invalidRowsAndRepeatedPrimaryIdentitiesAreSkipped() = runBlocking<Unit> {
        val valid = listen().copy(videoId = "abcdefghijk")
        assertThat(dao.insertNewListens(listOf(
            valid.copy(eventId = "blank", title = " "),
            valid.copy(eventId = "zero", listenedAtMillis = 0L),
            valid.copy(eventId = "negative", listenedAtMillis = -1L),
            valid, valid,
        ))).isEqualTo(1)
        assertThat(dao.insertNewListens(emptyList())).isEqualTo(0)
        assertThat(dao.insertNewListens(listOf(valid))).isEqualTo(0)
        assertThat(dao.getAll()).containsExactly(valid)
    }

    @Test fun timeWindowDoesNotOverflowAtLargestTimestamp() = runBlocking<Unit> {
        val local = listen(at = Long.MAX_VALUE - 10_000L)
        val copy = listen("lastfm", Long.MAX_VALUE)
        assertThat(dao.insertNewListens(listOf(local, copy))).isEqualTo(1)
        assertThat(matchedCanonical(copy.eventId)).isEqualTo(local.eventId)
    }

    @Test fun concurrentHelperWritesSerializeIdentityChecksAndClaims() = runBlocking<Unit> {
        val local = listen()
        dao.insert(listOf(local))
        val copies = listOf(listen("lastfm", base + 30_000L), listen("lastfm", base + 150_000L))
        val start = CompletableDeferred<Unit>()
        val writes = List(12) { index ->
            async(Dispatchers.Default) {
                start.await()
                dao.insertNewListens(listOf(copies[index % copies.size]))
            }
        }
        start.complete(Unit)
        assertThat(writes.awaitAll().sum()).isEqualTo(1)
        assertThat(dao.getAll()).hasSize(2)
        assertThat(copies.mapNotNull { matchedCanonical(it.eventId) }).containsExactly(local.eventId)
        assertThat(dao.insertNewListens(copies)).isEqualTo(0)
    }

    @Test fun concurrentCrossSourceImportsCreateOnlyOneCanonicalEvent() = runBlocking<Unit> {
        val rows = listOf(listen(), listen("lastfm", base + 30_000L), listen("listenbrainz", base + 60_000L))
        val start = CompletableDeferred<Unit>()
        val writes = List(12) { index ->
            async(Dispatchers.Default) {
                start.await()
                dao.insertNewListens(listOf(rows[index % rows.size]))
            }
        }
        start.complete(Unit)
        assertThat(writes.awaitAll().sum()).isEqualTo(1)
        assertThat(dao.getAll()).hasSize(1)
        assertThat(dao.insertNewListens(rows.reversed())).isEqualTo(0)
    }

    @Test fun clearAllCascadesAliasesAndAllowsThoseIdentitiesToBeImportedAgain() = runBlocking<Unit> {
        val local = listen()
        val copy = listen("lastfm", base + 30_000L)
        assertThat(dao.insertNewListens(listOf(local, copy))).isEqualTo(1)
        assertThat(matchedCanonical(copy.eventId)).isEqualTo(local.eventId)
        dao.clearAll()
        assertThat(dao.getAll()).isEmpty()
        assertThat(matchedCanonical(copy.eventId)).isNull()
        assertThat(dao.containsEventOrImportMatch(copy.eventId)).isFalse()
        assertThat(dao.insertNewListens(listOf(copy, local))).isEqualTo(1)
        assertThat(dao.getAll()).containsExactly(copy)
        assertThat(matchedCanonical(local.eventId)).isEqualTo(copy.eventId)
    }
}

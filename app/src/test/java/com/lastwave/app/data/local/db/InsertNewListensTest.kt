package com.lastwave.app.data.local.db

import com.google.common.truth.Truth.assertThat
import io.mockk.coEvery
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.test.runTest
import org.junit.Test

class InsertNewListensTest {
    private val base = 1_780_000_000_000L

    private fun daoWith(existing: List<ListeningHistoryEntity>): Pair<ListeningHistoryDao, MutableList<ListeningHistoryEntity>> {
        val inserted = mutableListOf<ListeningHistoryEntity>()
        val dao = mockk<ListeningHistoryDao>()
        coEvery { dao.getInRange(any(), any()) } returns existing
        val rows = slot<List<ListeningHistoryEntity>>()
        coEvery { dao.insert(capture(rows)) } answers { inserted += rows.captured; rows.captured.map { 1L } }
        return dao to inserted
    }

    @Test
    fun keepsRepeatPlaysFromOneSource() = runTest {
        val (dao, inserted) = daoWith(emptyList())
        val first = scrobbleListen("lastfm", "me", "Short", "Band", "", base)
        val second = scrobbleListen("lastfm", "me", "Short", "Band", "", base + 120_000L)
        assertThat(dao.insertNewListens(listOf(first, second))).isEqualTo(2)
        assertThat(inserted).hasSize(2)
    }

    @Test
    fun aScrobbleOfALocalPlayIsSkippedButOnlyOnce() = runTest {
        val local = ListeningHistoryEntity(
            eventId = "local-1", trackKey = listeningTrackKey("Short", "Band"), title = "Short", artist = "Band",
            listenedAtMillis = base,
        )
        val (dao, inserted) = daoWith(listOf(local))
        val copy = scrobbleListen("lastfm", "me", "Short", "Band", "", base + 30_000L)
        val repeat = scrobbleListen("lastfm", "me", "Short", "Band", "", base + 150_000L)
        assertThat(dao.insertNewListens(listOf(copy, repeat))).isEqualTo(1)
        assertThat(inserted.single().listenedAtMillis).isEqualTo(base + 150_000L)
    }
}

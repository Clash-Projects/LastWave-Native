package com.lastwave.app.ui.feed

import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.feed.FeedData
import com.lastwave.app.data.music.HomePlayAllButton
import com.lastwave.app.data.music.HomeShelf
import com.lastwave.app.data.music.HomeShelfItem
import com.lastwave.app.data.music.YouTubeMusicTrack
import org.junit.Test

class FeedSectionOrderTest {
    private fun shelf(title: String, videoId: String) = HomeShelf(
        title = title,
        items = listOf(HomeShelfItem.Track(YouTubeMusicTrack(videoId, "Song", "Artist"))),
    )

    @Test
    fun refreshUpdatesMatchingShelvesWithoutRemovingOrReorderingExistingOnes() {
        val old = listOf(shelf("First", "first"), shelf("Second", "old"))
        val updatedSecond = shelf(" second ", "updated")
        val added = shelf("New", "new")

        assertThat(mergeFeedShelves(old, listOf(updatedSecond, added)))
            .containsExactly(old[0], updatedSecond.copy(title = "Second"), added).inOrder()
        assertThat(mergeFeedShelves(old, listOf(HomeShelf("Second"))))
            .containsExactlyElementsIn(old).inOrder()
    }

    @Test
    fun refreshRetainsMissingSectionsAndUsesFreshContentWhenAvailable() {
        val oldTrack = YouTubeMusicTrack("old", "Old", "Artist")
        val newTrack = YouTubeMusicTrack("new", "New", "Artist")
        val old = FeedData(userName = "user", nativeShelves = listOf(shelf("Old", "old")),
            quickPicks = listOf(oldTrack), charts = listOf(oldTrack), lastUpdatedMillis = 1)
        val fresh = FeedData(userName = "user", quickPicks = listOf(newTrack), lastUpdatedMillis = 2)

        val (visible, _) = retainFeedSections(old, emptyList(), fresh)
        assertThat(visible.nativeShelves).isEqualTo(old.nativeShelves)
        assertThat(visible.charts).containsExactly(oldTrack)
        assertThat(visible.quickPicks).containsExactly(newTrack)
        assertThat(visible.lastUpdatedMillis).isEqualTo(2)
    }

    @Test
    fun shelvesStayWhileARefreshArrivesAndFollowYtmOnceItIsComplete() {
        val first = shelf("First", "first")
        val oldPage = shelf("Paged", "old")
        val updatedPage = shelf("Paged", "updated")
        val newShelf = shelf("New", "new")
        val old = FeedData(userName = "user", nativeShelves = listOf(first))
        val fresh = FeedData(userName = "user", nativeShelves = listOf(updatedPage, newShelf))

        val (arriving, keptPages) = retainFeedSections(old, listOf(oldPage), fresh, complete = false)
        assertThat(arriving.nativeShelves).containsExactly(updatedPage, newShelf, first).inOrder()
        assertThat(keptPages).isEmpty()

        val (visible, pages) = retainFeedSections(arriving, keptPages, fresh)
        assertThat(visible.nativeShelves).containsExactly(updatedPage, newShelf).inOrder()
        assertThat(pages).isEmpty()
    }

    @Test
    fun aScrolledPageTheFeedAlsoLoadedIsShownOnce() {
        val pages = (1..5).map { shelf("Page $it", "video$it") }
        val firstPaint = FeedData(nativeShelves = pages.take(1))
        val loaded = FeedData(nativeShelves = pages.take(4))

        val (arriving, beyond) = retainFeedSections(firstPaint, listOf(pages[1], pages[4]), loaded, complete = false)
        assertThat(arriving.nativeShelves).containsExactlyElementsIn(pages.take(4)).inOrder()
        assertThat(beyond).containsExactly(pages[4])

        val (visible, kept) = retainFeedSections(arriving, beyond, loaded)
        assertThat(visible.nativeShelves).containsExactlyElementsIn(pages.take(4)).inOrder()
        assertThat(kept).containsExactly(pages[4])
    }

    @Test
    fun quickPicksAreYtmsRowWhateverItsTitle() {
        val songs = (1..5).map { HomeShelfItem.Track(YouTubeMusicTrack("id$it", "Song $it", "Artist")) }
        val again = HomeShelf("Listen again", items = songs.reversed())
        val mixes = HomeShelf("Song mixes", items = songs, playAllButton = HomePlayAllButton("Play all", "id1"))
        val feed = FeedData(quickPicks = listOf(YouTubeMusicTrack("own", "Own", "Artist")), nativeShelves = listOf(again, mixes))

        assertThat(feedQuickPicks(feed).map { it.videoId }).containsExactly("id1", "id2", "id3", "id4", "id5").inOrder()
        assertThat(feedQuickPicks(feed.copy(nativeShelves = listOf(again))).map { it.videoId }).containsExactly("own")
    }

    @Test
    fun ytmShelvesFollowYtmOrderBetweenFixedAndPinnedSections() {
        val ytm = listOf("yt:New today", "yt:Listen again", "yt:Pinned", "yt:Covers")
        val sections = listOf("yt:Pinned", "quick_dial", "yt:Listen again", "quick_picks", "yt:Covers", "yt:New today")

        assertThat(inYtmOrder(sections, setOf("yt:Pinned"), ytm::indexOf)).containsExactly(
            "yt:Pinned", "quick_dial", "yt:New today", "quick_picks", "yt:Listen again", "yt:Covers",
        ).inOrder()
    }

    @Test
    fun accountChangeDoesNotRetainPreviousSectionsOrPages() {
        val old = FeedData(userName = "first", nativeShelves = listOf(shelf("Old", "old")))
        val fresh = FeedData(userName = "second", nativeShelves = listOf(shelf("New", "new")))

        val (visible, pages) = retainFeedSections(old, listOf(shelf("Page", "page")), fresh)
        assertThat(visible).isEqualTo(fresh)
        assertThat(pages).isEmpty()
    }

    @Test
    fun freshCombinedSectionsDoNotIncludeRetainedNativeItems() {
        val old = FeedData(nativeShelves = listOf(shelf("Quick picks", "old"), shelf("New releases", "old-release")))
        val freshTrack = YouTubeMusicTrack("fresh", "Fresh", "Artist")
        val freshRelease = com.lastwave.app.data.music.YouTubePlaylistSummary("fresh-release", "Fresh release")
        val fresh = FeedData(quickPicks = listOf(freshTrack), newReleases = listOf(freshRelease))
        val (layout, _) = retainFeedSections(old, emptyList(), fresh)

        assertThat(feedQuickPicks(layout).map { it.videoId }).contains("old")
        assertThat(feedQuickPicks(fresh)).containsExactly(freshTrack)
        assertThat(feedNewReleases(fresh)).containsExactly(freshRelease)
    }
}

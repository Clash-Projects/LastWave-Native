package com.lastwave.app.data.newreleases

import com.google.common.truth.Truth.assertThat
import com.lastwave.app.data.local.db.SongPlayStatsEntity
import com.lastwave.app.data.model.ArtistAlbumItem
import com.lastwave.app.data.model.ArtistPageData
import com.lastwave.app.playback.PlayableTrack
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Test

class ArtistReleasePolicyTest {
    private val day = 86_400_000L
    private fun album(id: String) = ArtistAlbumItem(id, "MPRE$id", "2026")
    private val page = ArtistPageData("Name", "UCone", albums = listOf(album("old")), singles = listOf(album("early")))
    private val other = page.copy(browseId = "UCtwo")
    private val followed = setOf(page.browseId, other.browseId)
    private val baseline = checkReleases(ReleaseLedger(), followed, listOf(page, other), day, 2026)
    private val fresh = page.copy(albums = listOf(album("new"), album("new")) + page.albums)

    @Test fun newFollowRestartCollaborationAndUnfollow() {
        assertThat(baseline.alerts).isEmpty()
        val update = checkReleases(baseline.next, followed, listOf(fresh, other.copy(albums = fresh.albums)), day * 2, 2026)
        assertThat(update.alerts.map { it.id }).containsExactly("MPREnew")
        val restored = Json.decodeFromString<ReleaseLedger>(Json.encodeToString(update.next))
        assertThat(checkReleases(restored, followed, listOf(fresh), day * 3, 2026).alerts).isEmpty()
        val unfollow = checkReleases(baseline.next, setOf("UCtwo"), listOf(fresh), day * 2, 2026)
        assertThat(unfollow.alerts).isEmpty()
        assertThat(checkReleases(unfollow.next, followed, listOf(fresh), day * 3, 2026).alerts).isEmpty()
    }

    @Test fun newSinglesAreIndividualButOldOrUnanchoredCataloguesAreSilent() {
        val singles = page.copy(singles = listOf(album("hit")) + page.singles)
        assertThat(checkReleases(baseline.next, followed, listOf(singles), day * 2, 2026).alerts.single().id)
            .isEqualTo("MPREhit")
        for (candidate in listOf(
            page.copy(albums = listOf(album("archive").copy(year = "2014")) + page.albums),
            page.copy(albums = listOf(album("replacement"))),
            page.copy(albums = page.albums + album("backfill")),
            fresh.copy(browseId = "UCsameName"),
        )) {
            assertThat(checkReleases(baseline.next, followed, listOf(candidate), day * 2, 2026).alerts).isEmpty()
        }
        assertThat(checkReleases(baseline.next, followed, listOf(fresh), day * 10, 2026).alerts).isEmpty()
    }

    @Test fun capAndCooldownNeverBuildABacklog() {
        val burst = page.copy(albums = List(6) { album("album$it") } + page.albums)
        val first = checkReleases(baseline.next, followed, listOf(burst), day * 2, 2026)
        assertThat(first.alerts).hasSize(2)
        val next = burst.copy(singles = listOf(album("hit")) + page.singles)
        val retry = checkReleases(first.next, followed, listOf(next), day * 2 + 1, 2026)
        assertThat(retry.alerts).isEmpty()
        assertThat(checkReleases(retry.next, followed, listOf(next), day * 3, 2026).alerts).isEmpty()
    }

    @Test fun favouritesRequireQualifiedPlaysAndTwoDistinctMatchingIds() {
        fun track(id: String, count: Int) = SongPlayStatsEntity(id, artist = "Name", videoId = id, playCount = count)
        assertThat(favourites(listOf(track("a", 40)))).isEmpty()
        assertThat(favourites(listOf(track("a", 3), track("b", 2)))).isEmpty()
        val favourite = favourites(listOf(track("a", 6), track("b", 5))).single()
        fun artist(vararg ids: String) = page.copy(topSongs = ids.map { PlayableTrack(it, "Name", videoId = it) })
        assertThat(favourite.matches(artist("a", "a", "c"))).isFalse()
        assertThat(favourite.matches(artist("a", "b"))).isTrue()
    }
}

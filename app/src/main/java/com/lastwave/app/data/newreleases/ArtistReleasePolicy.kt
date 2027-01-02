package com.lastwave.app.data.newreleases

import com.lastwave.app.data.local.db.SongPlayStatsEntity
import com.lastwave.app.data.model.ArtistAlbumItem
import com.lastwave.app.data.model.ArtistPageData
import com.lastwave.app.data.music.YouTubePlaylistSummary
import kotlinx.serialization.Serializable
import java.util.concurrent.TimeUnit

internal val releaseId = Regex("MPRE[A-Za-z0-9_-]{1,180}")
internal val channelId = Regex("UC[A-Za-z0-9_-]{1,100}")

internal data class Favourite(val name: String, val videos: Set<String>, val plays: Int) {
    fun matches(page: ArtistPageData): Boolean =
        name.equals(page.name.trim(), ignoreCase = true) &&
            page.topSongs.mapNotNull { it.videoId }.intersect(videos).size >= 2
}

// Counts are qualified, completed listens from this installation, never chart positions.
internal fun favourites(stats: List<SongPlayStatsEntity>): List<Favourite> =
    stats.filter { it.playCount > 0 && !it.videoId.isNullOrBlank() && it.artist.isNotBlank() }
        .groupBy { it.artist.trim().lowercase() }.values.map { tracks ->
            Favourite(tracks.first().artist.trim(), tracks.mapNotNull { it.videoId }.toSet(), tracks.sumOf { it.playCount })
        }.filter { it.plays >= 10 && it.videos.size >= 2 }
        .sortedByDescending { it.plays }.take(3)

@Serializable
internal data class ArtistBaseline(
    val checkedAt: Long,
    val albums: List<String>,
    val singles: List<String>,
)

@Serializable
internal data class ReleaseLedger(
    val artists: Map<String, ArtistBaseline> = emptyMap(),
    val seen: List<String> = emptyList(),
    val lastAlert: Long = 0,
)

internal data class ReleaseCheck(val next: ReleaseLedger, val alerts: List<YouTubePlaylistSummary>)

/**
 * A single/EP also has a release browse ID. Never expand albums into songs.
 * Only accept a new prefix ahead of a known release on the same shelf. No
 * anchor (new follow, missing shelf or a catalogue replacement) seeds silently.
 */
internal fun checkReleases(
    previous: ReleaseLedger,
    eligible: Set<String>,
    pages: List<ArtistPageData>,
    now: Long,
    year: Int,
): ReleaseCheck {
    val baselines = previous.artists.filterKeys { it in eligible }.toMutableMap()
    val scanned = mutableListOf<YouTubePlaylistSummary>()
    val candidates = linkedMapOf<String, YouTubePlaylistSummary>()
    for (page in pages.distinctBy { it.browseId }) {
        if (page.browseId !in eligible || !channelId.matches(page.browseId) || page.name.isBlank()) continue
        val old = baselines[page.browseId]
        val recent = old != null && now - old.checkedAt in 0..TimeUnit.DAYS.toMillis(7)
        fun shelf(items: List<ArtistAlbumItem>, known: List<String>?): List<String> {
            val entries = items.filter { releaseId.matches(it.browseId) && it.title.isNotBlank() }
                .distinctBy { it.browseId }.take(24)
            val anchor = entries.indexOfFirst { it.browseId in known.orEmpty() }
            entries.forEachIndexed { index, item ->
                val summary = YouTubePlaylistSummary(
                    id = item.browseId, title = item.title, author = page.name, artworkUrl = item.artworkUrl,
                )
                scanned += summary
                val dated = item.year?.trim()?.toIntOrNull()
                if (recent && index < anchor && (dated == null || dated == year)) {
                    candidates.putIfAbsent(item.browseId, summary)
                }
            }
            return entries.map { it.browseId }
        }
        baselines[page.browseId] = ArtistBaseline(
            now, shelf(page.albums, old?.albums), shelf(page.singles, old?.singles),
        )
    }
    val snapshot = releaseNotificationSnapshot(scanned, previous.seen)
    val alerts = if (previous.lastAlert != 0L && now - previous.lastAlert < TimeUnit.HOURS.toMillis(10)) {
        emptyList()
    } else {
        snapshot.unseen.mapNotNull { candidates[it.id] }.take(2)
    }
    // Seen includes suppressed releases, so throttling never creates a backlog.
    return ReleaseCheck(
        ReleaseLedger(baselines, snapshot.seenIds, if (alerts.isEmpty()) previous.lastAlert else now),
        alerts,
    )
}
